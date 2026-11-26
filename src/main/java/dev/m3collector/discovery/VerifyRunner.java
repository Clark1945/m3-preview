package dev.m3collector.discovery;

import java.sql.Timestamp;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 查社團登錄影片的上傳日期。每 50 支 1 配額單位;7 天內查過的跳過。 */
@Component
@ConditionalOnProperty(name = "m3.verify", havingValue = "true")
public class VerifyRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(VerifyRunner.class);

    private final JdbcTemplate jdbc;
    private final YouTubeClient youtube;

    public VerifyRunner(JdbcTemplate jdbc, YouTubeClient youtube) {
        this.jdbc = jdbc;
        this.youtube = youtube;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbc.update("DELETE FROM video_info WHERE fetched_at < now() - interval '30 days'");
        List<String> ids = jdbc.queryForList("""
                SELECT DISTINCT r.video_id FROM registered_video r
                 WHERE NOT EXISTS (SELECT 1 FROM video_info i WHERE i.video_id = r.video_id
                                    AND i.fetched_at > now() - interval '7 days')
                 ORDER BY 1""", String.class);
        log.info("待查 {} 支影片", ids.size());

        int missing = 0;
        for (int from = 0; from < ids.size(); from += 50) {
            List<String> batch = ids.subList(from, Math.min(from + 50, ids.size()));
            var found = youtube.videos(batch);
            for (String id : batch) {
                var info = found.get(id);
                if (info == null) {
                    missing++;
                }
                jdbc.update("""
                        INSERT INTO video_info (video_id, channel_id, published_at, fetched_at)
                        VALUES (?, ?, ?, now())
                        ON CONFLICT (video_id) DO UPDATE SET channel_id = excluded.channel_id,
                            published_at = excluded.published_at, fetched_at = excluded.fetched_at""",
                        id, info == null ? null : info.channelId(),
                        info == null ? null : Timestamp.from(info.publishedAt()));
            }
        }
        log.info("完成。查詢 {} 支,其中已刪除或私人 {} 支,API 呼叫 {} 次", ids.size(), missing, youtube.calls());
    }
}
