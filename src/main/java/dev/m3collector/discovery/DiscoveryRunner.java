package dev.m3collector.discovery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/**
 * 命中率抽樣:random 組看能補上多少社團;truth 組是本來就有登錄試聽的社團,拿登錄的影片當標準答案。
 * 抽樣以固定種子排序,重跑會抽到同一批。
 */
@Component
@ConditionalOnProperty(name = "m3.discover", havingValue = "true")
public class DiscoveryRunner implements ApplicationRunner {

    private record Target(String group, long id, String name, String area, String number) {}

    private record Found(YouTubeClient.Video video, NewReleaseScorer.Result result) {}

    private record Outcome(Target target, String problem, List<String> resolvedBy, int inWindow, List<Found> found,
                           Set<String> registered) {

        NewReleaseScorer.Tier best() {
            return found.stream().map(f -> f.result().tier()).min(Enum::compareTo).orElse(NewReleaseScorer.Tier.NONE);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(DiscoveryRunner.class);

    private final JdbcTemplate jdbc;
    private final YouTubeClient youtube;
    private final String seasonCode;
    private final List<Long> extra;

    /** 換一個值就抽到另一批社團,用來驗證沒看過的資料。 */
    @Value("${m3.seed:}")
    private String seed;

    /** true:掃整季,而不是抽樣。 */
    @Value("${m3.full:false}")
    private boolean full;

    public DiscoveryRunner(JdbcTemplate jdbc, YouTubeClient youtube,
                           @Value("${m3.season:2026f}") String seasonCode,
                           @Value("${m3.extra-circles:581345}") List<Long> extra) {
        this.jdbc = jdbc;
        this.youtube = youtube;
        this.seasonCode = seasonCode;
        this.extra = extra;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        SeasonInfo season = SeasonInfo.of(seasonCode);
        // 影片標題屬於 YouTube API 資料,最多保存 30 天
        jdbc.update("DELETE FROM video_candidate WHERE fetched_at < now() - interval '30 days'");
        if (full) {
            scanSeason(season);
            return;
        }
        List<Target> targets = new ArrayList<>();
        targets.addAll(sample("random", season, 100, false));
        targets.addAll(sample("truth", season, 50, true));
        for (long id : extra) {
            targets.addAll(jdbc.query(
                    "SELECT circle_id, name, area, number FROM circle WHERE season = ? AND circle_id = ?",
                    (rs, i) -> new Target("extra", rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)),
                    season.season(), id));
        }

        List<Outcome> outcomes = new ArrayList<>();
        for (Target target : targets) {
            outcomes.add(inspect(season, target));
            if (outcomes.size() % 25 == 0) {
                log.info("已處理 {} / {},API 呼叫 {} 次", outcomes.size(), targets.size(), youtube.calls());
            }
        }
        outcomes.forEach(o -> save(season, o));
        Path report = writeReport(season, outcomes);
        log.info("完成。API 呼叫 {} 次,報告: {}", youtube.calls(), report.toAbsolutePath());
    }

    /** 掃整季有頻道連結(或能從單支影片連結反查到頻道)的社團。每個社團掃完就存;7 天內掃過的跳過,所以中斷後可以直接重跑。 */
    private void scanSeason(SeasonInfo season) {
        List<Target> targets = jdbc.query("""
                SELECT c.circle_id, c.name, c.area, c.number FROM music_circle c
                 WHERE c.season = ?
                   AND EXISTS (SELECT 1 FROM circle_link l
                                 LEFT JOIN video_info i ON i.video_id = l.external_id AND l.kind = 'video'
                                WHERE l.season = c.season AND l.circle_id = c.circle_id AND l.platform = 'youtube'
                                  AND (l.kind = 'channel' OR i.channel_id IS NOT NULL))
                   AND NOT EXISTS (SELECT 1 FROM discovery_scan s WHERE s.season = c.season
                                  AND s.circle_id = c.circle_id AND s.scanned_at > now() - interval '7 days')
                 ORDER BY c.circle_id""",
                (rs, i) -> new Target("full", rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)),
                season.season());
        log.info("整季掃描:待處理 {} 個社團", targets.size());

        int done = 0;
        int failed = 0;
        int unresolved = 0;
        for (Target target : targets) {
            try {
                Outcome outcome = inspect(season, target);
                save(season, outcome);
                if (outcome.resolvedBy().isEmpty()) {
                    unresolved++;
                }
            } catch (HttpClientErrorException e) {
                throw e; // 金鑰或配額問題,inspect 已經過濾過
            } catch (RestClientException e) {
                failed++; // 暫時性錯誤不標記為已掃,下次重跑會再試
                log.warn("社團 {} 掃描失敗: {}", target.id(), e.getClass().getSimpleName());
            }
            if (++done % 100 == 0) {
                log.info("已處理 {} / {},API 呼叫 {} 次", done, targets.size(), youtube.calls());
            }
        }
        log.info("完成。處理 {},頻道無法解析 {},暫時性失敗 {},翻頁達上限 {},API 呼叫 {} 次",
                done, unresolved, failed, youtube.truncated(), youtube.calls());
    }

    private List<Target> sample(String group, SeasonInfo season, int size, boolean needsEmbed) {
        String embedFilter = needsEmbed
                ? " AND EXISTS (SELECT 1 FROM circle_embed e WHERE e.season = c.season"
                  + " AND e.circle_id = c.circle_id AND e.type = 'youtube')"
                : "";
        return jdbc.query("""
                SELECT c.circle_id, c.name, c.area, c.number FROM music_circle c
                 WHERE c.season = ? AND NOT c.adult
                   AND EXISTS (SELECT 1 FROM circle_link l WHERE l.season = c.season AND l.circle_id = c.circle_id
                                  AND l.platform = 'youtube' AND l.kind = 'channel')"""
                        + embedFilter + " ORDER BY md5(c.circle_id::text || ?) LIMIT ?",
                (rs, i) -> new Target(group, rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)),
                season.season(), group + seed, size);
    }

    private Outcome inspect(SeasonInfo season, Target target) {
        Set<String> registered = new LinkedHashSet<>(jdbc.queryForList(
                "SELECT embed_id FROM circle_embed WHERE season = ? AND circle_id = ? AND type = 'youtube'",
                String.class, season.season(), target.id()));
        List<String> references = jdbc.queryForList("""
                SELECT DISTINCT external_id FROM circle_link
                 WHERE season = ? AND circle_id = ? AND platform = 'youtube' AND kind = 'channel'""",
                String.class, season.season(), target.id());
        if (references.isEmpty()) {
            // 只填了單支影片的社團:用那支影片反查頻道
            references = jdbc.queryForList("""
                    SELECT DISTINCT 'channel/' || i.channel_id FROM circle_link l
                      JOIN video_info i ON i.video_id = l.external_id
                     WHERE l.season = ? AND l.circle_id = ? AND l.platform = 'youtube' AND l.kind = 'video'
                       AND i.channel_id IS NOT NULL""",
                    String.class, season.season(), target.id());
        }

        List<String> resolvedBy = new ArrayList<>();
        Map<String, YouTubeClient.Video> videos = new LinkedHashMap<>();
        String problem = null;
        for (String reference : references) {
            try {
                var channel = youtube.resolve(reference);
                if (channel.isEmpty()) {
                    problem = "找不到頻道 " + reference;
                    continue;
                }
                resolvedBy.add(channel.get().resolvedBy());
                youtube.uploadsSince(channel.get().uploadsPlaylist(), season.windowStart())
                        .forEach(v -> videos.putIfAbsent(v.id(), v));
            } catch (HttpClientErrorException e) {
                // 金鑰或配額問題要整批停下,其他單一頻道的錯誤記下來繼續
                if (e.getStatusCode().value() == 403 || e.getResponseBodyAsString().contains("API_KEY")
                        || e.getStatusCode().value() == 429) {
                    throw e;
                }
                problem = "API " + e.getStatusCode().value() + " " + reference;
            }
        }

        List<Found> found = new ArrayList<>();
        int inWindow = 0;
        for (var video : videos.values()) {
            if (!season.inWindow(video.date())) {
                continue;
            }
            inWindow++;
            var result = NewReleaseScorer.score(season, target.area(), target.number(),
                    video.title(), video.description());
            if (result.tier() != NewReleaseScorer.Tier.NONE || registered.contains(video.id())) {
                found.add(new Found(video, result));
            }
        }
        return new Outcome(target, resolvedBy.isEmpty() ? problem : null, resolvedBy, inWindow, found, registered);
    }

    /** 以社團為單位覆蓋,抽樣不會洗掉整季掃描的結果。 */
    private void save(SeasonInfo season, Outcome o) {
        jdbc.update("DELETE FROM video_candidate WHERE season = ? AND circle_id = ?",
                season.season(), o.target().id());
        for (Found f : o.found()) {
            jdbc.update("""
                    INSERT INTO video_candidate
                           (season, circle_id, video_id, title, published_at, tier, signals, fetched_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, now())
                    ON CONFLICT (season, circle_id, video_id) DO NOTHING""",
                    season.season(), o.target().id(), f.video().id(), f.video().title(),
                    Timestamp.from(f.video().publishedAt()), f.result().tier().name(),
                    String.join(",", f.result().signals()));
        }
        jdbc.update("""
                INSERT INTO discovery_scan (season, circle_id, scanned_at) VALUES (?, ?, now())
                ON CONFLICT (season, circle_id) DO UPDATE SET scanned_at = excluded.scanned_at""",
                season.season(), o.target().id());
    }

    private Path writeReport(SeasonInfo season, List<Outcome> outcomes) throws IOException {
        StringBuilder out = new StringBuilder("# 新曲判定抽樣 " + season.season() + "\n\n");
        for (String group : List.of("random", "truth", "extra")) {
            List<Outcome> list = outcomes.stream().filter(o -> o.target().group().equals(group)).toList();
            out.append("## ").append(group).append(" 組:").append(list.size()).append(" 個社團\n\n");
            out.append("- 頻道無法解析:").append(list.stream().filter(o -> o.resolvedBy().isEmpty()).count()).append('\n');
            out.append("- 期間內沒有任何上傳:")
                    .append(list.stream().filter(o -> !o.resolvedBy().isEmpty() && o.inWindow() == 0).count()).append('\n');
            for (var tier : NewReleaseScorer.Tier.values()) {
                out.append("- 最高等級 ").append(tier).append(":")
                        .append(list.stream().filter(o -> o.best() == tier).count()).append('\n');
            }
            if (group.equals("truth")) {
                appendTruth(out, list);
            }
            out.append('\n');
        }
        out.append("## 明細\n\n");
        for (Outcome o : outcomes) {
            out.append("### [").append(o.target().group()).append("] ").append(o.target().name())
                    .append(" (").append(o.target().area()).append('-').append(o.target().number()).append(") ")
                    .append(o.resolvedBy()).append(" 期間內 ").append(o.inWindow()).append(" 支");
            if (o.problem() != null) {
                out.append(" / ").append(o.problem());
            }
            out.append('\n');
            for (Found f : o.found()) {
                out.append("- ").append(f.result().tier()).append(' ').append(f.result().signals())
                        .append(o.registered().contains(f.video().id()) ? " *登錄影片*" : "")
                        .append(' ').append(f.video().date()).append(" https://youtu.be/").append(f.video().id())
                        .append(' ').append(f.video().title().replace('\n', ' ')).append('\n');
            }
        }
        Path file = Path.of("reports", "discovery-" + season.season() + seed + ".md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, out.toString());
        return file;
    }

    /** 只有「登錄影片出現在該頻道的期間內上傳」的社團能當標準答案。 */
    private void appendTruth(StringBuilder out, List<Outcome> list) {
        Map<NewReleaseScorer.Tier, Integer> byTier = new LinkedHashMap<>();
        int usable = 0;
        for (Outcome o : list) {
            var best = o.found().stream().filter(f -> o.registered().contains(f.video().id()))
                    .map(f -> f.result().tier()).min(Enum::compareTo);
            if (best.isPresent()) {
                usable++;
                byTier.merge(best.get(), 1, Integer::sum);
            }
        }
        out.append("- 登錄影片在自家頻道期間內找得到:").append(usable).append(" 個社團\n");
        out.append("- 這些登錄影片被判定為:").append(byTier).append('\n');
    }
}
