package dev.m3collector;

import dev.m3collector.discovery.YouTubeClient;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 沒有本季影片可播的社團,抓它頻道最新的一支。每頻道 1 配額單位;7 天內抓過的跳過。
 * 要先跑過 m3.stats(頻道 ID 從那裡來)。
 */
@Component
@ConditionalOnProperty(name = "m3.latest", havingValue = "true")
public class LatestRunner implements ApplicationRunner {

    /** 要的是歌,直播存檔與雜談盡量跳過。 */
    private static final Pattern NOT_A_SONG = Pattern.compile("雑談|歌枠|配信|朝活|生放送|ラジオ|radio|#\\s*shorts?");

    private static final Logger log = LoggerFactory.getLogger(LatestRunner.class);

    private final JdbcTemplate jdbc;
    private final YouTubeClient youtube;
    private final RegisteredVideos registeredVideos;

    public LatestRunner(JdbcTemplate jdbc, YouTubeClient youtube, RegisteredVideos registeredVideos) {
        this.jdbc = jdbc;
        this.youtube = youtube;
        this.registeredVideos = registeredVideos;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbc.update("DELETE FROM channel_latest WHERE fetched_at < now() - interval '30 days'");
        Set<String> channels = channelsNeedingLatest();
        Set<String> fresh = new HashSet<>(jdbc.queryForList(
                "SELECT channel_id FROM channel_latest WHERE fetched_at > now() - interval '7 days'", String.class));
        channels.removeAll(fresh);
        Set<String> rejected = new HashSet<>(jdbc.queryForList(
                "SELECT video_id FROM video_review WHERE decision = 'REJECT'", String.class));
        log.info("待抓 {} 個頻道的最新影片", channels.size());

        int done = 0;
        int empty = 0;
        for (String channelId : channels) {
            // 上傳清單的 ID 是頻道 ID 的 UC 換成 UU,省一次查詢
            var uploads = youtube.recentUploads("UU" + channelId.substring(2));
            var latest = pick(uploads.stream().filter(v -> !rejected.contains(v.id())).toList());
            if (latest.isEmpty()) {
                empty++;
            }
            jdbc.update("""
                    INSERT INTO channel_latest (channel_id, video_id, title, published_at, fetched_at)
                    VALUES (?, ?, ?, ?, now())
                    ON CONFLICT (channel_id) DO UPDATE SET video_id = excluded.video_id, title = excluded.title,
                        published_at = excluded.published_at, fetched_at = excluded.fetched_at""",
                    channelId, latest.map(YouTubeClient.Video::id).orElse(null),
                    latest.map(YouTubeClient.Video::title).orElse(null),
                    latest.map(v -> Timestamp.from(v.publishedAt())).orElse(null));
            if (++done % 200 == 0) {
                log.info("已處理 {} / {}", done, channels.size());
            }
        }
        log.info("完成。處理 {},沒有影片 {},API 呼叫 {} 次", done, empty, youtube.calls());
    }

    /** uploads 由新到舊。優先挑看起來是歌的,全都不像就用最新那支。 */
    static Optional<YouTubeClient.Video> pick(List<YouTubeClient.Video> uploads) {
        return uploads.stream()
                .filter(v -> !NOT_A_SONG.matcher(Normalizer.normalize(v.title(), Normalizer.Form.NFKC)
                        .toLowerCase(Locale.ROOT)).find())
                .findFirst()
                .or(() -> uploads.stream().findFirst());
    }

    private Set<String> channelsNeedingLatest() {
        Set<String> channels = new LinkedHashSet<>();
        List<String> seasons = jdbc.queryForList(
                "SELECT DISTINCT season FROM music_circle ORDER BY season DESC", String.class);
        for (String season : seasons) {
            Set<Long> hasVideo = new HashSet<>(jdbc.queryForList(
                    "SELECT v.circle_id FROM " + CircleController.USABLE_FOUND + " AND v.season = ?",
                    Long.class, season));
            registeredVideos.forSeason(season).forEach((id, entries) -> {
                if (entries.stream().anyMatch(RegisteredVideos.Entry::eligible)) {
                    hasVideo.add(id);
                }
            });
            jdbc.query("SELECT circle_id, channel_id FROM (" + CircleController.CIRCLE_CHANNELS + ") x WHERE season = ?",
                    rs -> {
                        if (!hasVideo.contains(rs.getLong("circle_id"))) {
                            channels.add(rs.getString("channel_id"));
                        }
                    }, season);
        }
        return channels;
    }
}
