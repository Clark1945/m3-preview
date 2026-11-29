package dev.m3collector.discovery;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;

/** 取得頻道訂閱數。每個頻道 1 單位;7 天內抓過的跳過,中斷後可直接重跑。 */
@Component
@ConditionalOnProperty(name = "m3.stats", havingValue = "true")
public class StatsRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StatsRunner.class);

    private final JdbcTemplate jdbc;
    private final YouTubeClient youtube;
    private final List<String> seasons;

    public StatsRunner(JdbcTemplate jdbc, YouTubeClient youtube,
                       @Value("${m3.stats-seasons:2022f,2023s,2023f,2024s,2024f,2025s,2025f,2026s,2026f}") List<String> seasons) {
        this.jdbc = jdbc;
        this.youtube = youtube;
        this.seasons = seasons;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbc.update("DELETE FROM youtube_channel_stats WHERE fetched_at < now() - interval '30 days'");
        List<String> references = jdbc.queryForList("""
                SELECT DISTINCT l.external_id FROM circle_link l
                 WHERE l.season = ANY (string_to_array(?, ',')) AND l.platform = 'youtube' AND l.kind = 'channel'
                   AND NOT EXISTS (SELECT 1 FROM youtube_channel_stats s WHERE s.reference = l.external_id
                                    AND s.fetched_at > now() - interval '7 days')
                   AND EXISTS (SELECT 1 FROM music_circle c WHERE c.season = l.season AND c.circle_id = l.circle_id)
                 ORDER BY 1""", String.class, String.join(",", seasons));
        log.info("待取得 {} 個頻道", references.size());

        int done = 0;
        for (String reference : references) {
            try {
                var channel = youtube.resolve(reference);
                jdbc.update("""
                        INSERT INTO youtube_channel_stats (reference, channel_id, subscribers, fetched_at)
                        VALUES (?, ?, ?, now())
                        ON CONFLICT (reference) DO UPDATE SET channel_id = excluded.channel_id,
                            subscribers = excluded.subscribers, fetched_at = excluded.fetched_at""",
                        reference,
                        channel.map(YouTubeClient.Channel::channelId).orElse(null),
                        channel.map(YouTubeClient.Channel::subscribers).orElse(null));
            } catch (HttpClientErrorException e) {
                if (e.getStatusCode().value() == 403 || e.getStatusCode().value() == 429
                        || e.getResponseBodyAsString().contains("API_KEY")) {
                    throw e; // 金鑰或配額問題
                }
                log.warn("{}: API {}", reference, e.getStatusCode().value());
            }
            if (++done % 200 == 0) {
                log.info("已處理 {} / {}", done, references.size());
            }
        }
        log.info("完成。處理 {},API 呼叫 {} 次", done, youtube.calls());
    }
}
