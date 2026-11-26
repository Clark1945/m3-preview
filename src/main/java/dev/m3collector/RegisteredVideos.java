package dev.m3collector;

import dev.m3collector.discovery.SeasonInfo;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 社團登錄的影片不一定是該季作品(常見代表作、舊曲),用上傳日期把關。 */
@Component
public class RegisteredVideos {

    /**
     * checked:查過上傳日期了。eligible:可以當該季試聽播放。
     * 還沒查的先放行(否則查證前清單會大幅縮水),畫面上會標示。
     */
    public record Entry(String videoId, String source, boolean checked, boolean eligible) {}

    private final JdbcTemplate jdbc;

    public RegisteredVideos(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<Long, List<Entry>> forSeason(String season) {
        SeasonInfo info = SeasonInfo.of(season);
        Map<Long, List<Entry>> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT r.circle_id, r.video_id, r.source, i.video_id IS NOT NULL AS checked, i.published_at
                  FROM registered_video r
                  LEFT JOIN video_info i ON i.video_id = r.video_id AND i.fetched_at > now() - interval '30 days'
                 WHERE r.season = ? ORDER BY r.circle_id, r.position""",
                rs -> {
                    boolean checked = rs.getBoolean("checked");
                    var published = rs.getTimestamp("published_at");
                    result.computeIfAbsent(rs.getLong("circle_id"), id -> new ArrayList<>())
                            .add(new Entry(rs.getString("video_id"), rs.getString("source"), checked,
                                    eligible(info, checked, published == null ? null : published.toInstant())));
                }, season);
        return result;
    }

    /** 查過但沒有日期代表影片已刪除或私人,不播。 */
    static boolean eligible(SeasonInfo season, boolean checked, Instant publishedAt) {
        if (!checked) {
            return true;
        }
        return publishedAt != null && season.inWindow(publishedAt.atZone(ZoneId.of("Asia/Tokyo")).toLocalDate());
    }
}
