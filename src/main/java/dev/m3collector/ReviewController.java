package dev.m3collector;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** 訊號不足影片的人工審核。 */
@RestController
@RequestMapping("/api/seasons/{season}/review")
public class ReviewController {

    public record Video(String videoId, String title, String date, List<String> signals, String decision) {}

    public record Circle(long id, String name, String space, boolean adult, List<Video> videos) {}

    public record Decision(String decision) {}

    private final JdbcTemplate jdbc;

    private final RegisteredVideos registeredVideos;

    public ReviewController(JdbcTemplate jdbc, RegisteredVideos registeredVideos) {
        this.jdbc = jdbc;
        this.registeredVideos = registeredVideos;
    }

    /** 列出「沒有可播的登錄試聽、也沒有自動收錄影片」的社團的待確認影片。 */
    @GetMapping
    public List<Circle> list(@PathVariable String season) {
        Map<Long, Circle> circles = new LinkedHashMap<>();
        jdbc.query("""
                SELECT c.circle_id, c.name, c.area, c.number, c.adult,
                       v.video_id, v.title, v.signals, r.decision,
                       to_char(v.published_at AT TIME ZONE 'Asia/Tokyo', 'YYYY-MM-DD') AS date
                  FROM video_candidate v
                  JOIN music_circle c USING (season, circle_id)
                  LEFT JOIN video_review r USING (season, circle_id, video_id)
                 WHERE v.season = ? AND v.tier = 'REVIEW' AND v.fetched_at > now() - interval '30 days'
                   AND NOT EXISTS (SELECT 1 FROM video_candidate a WHERE a.season = v.season
                                    AND a.circle_id = v.circle_id AND a.tier = 'AUTO')
                 ORDER BY c.area, c.number, c.circle_id, v.published_at DESC""",
                rs -> {
                    long id = rs.getLong("circle_id");
                    Circle circle = circles.get(id);
                    if (circle == null) {
                        String area = rs.getString("area");
                        String number = rs.getString("number");
                        circle = new Circle(id, rs.getString("name"),
                                area == null || number == null ? "" : area + "-" + number,
                                rs.getBoolean("adult"), new ArrayList<>());
                        circles.put(id, circle);
                    }
                    circle.videos().add(new Video(rs.getString("video_id"), rs.getString("title"),
                            rs.getString("date"), List.of(rs.getString("signals").split(",")),
                            rs.getString("decision")));
                }, season);
        // 只有查過、確定能播的季度才需要排除;沒有候選時不必查
        if (!circles.isEmpty()) {
            registeredVideos.forSeason(season).forEach((id, entries) -> {
                if (entries.stream().anyMatch(RegisteredVideos.Entry::eligible)) {
                    circles.remove(id);
                }
            });
        }
        return List.copyOf(circles.values());
    }

    // 只收 PUT/DELETE:別的網站要送這兩種請求得先過 CORS 預檢,本站沒有開放
    @PutMapping("/{circleId}/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@PathVariable String season, @PathVariable long circleId, @PathVariable String videoId,
                       @RequestBody Decision body) {
        if (!"ACCEPT".equals(body.decision()) && !"REJECT".equals(body.decision())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "decision 只能是 ACCEPT 或 REJECT");
        }
        int rows = jdbc.update("""
                INSERT INTO video_review (season, circle_id, video_id, decision, decided_at)
                SELECT season, circle_id, video_id, ?, now() FROM video_candidate
                 WHERE season = ? AND circle_id = ? AND video_id = ?
                ON CONFLICT (season, circle_id, video_id)
                DO UPDATE SET decision = excluded.decision, decided_at = excluded.decided_at""",
                body.decision(), season, circleId, videoId);
        if (rows == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "沒有這支候選影片");
        }
    }

    @DeleteMapping("/{circleId}/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable String season, @PathVariable long circleId, @PathVariable String videoId) {
        jdbc.update("DELETE FROM video_review WHERE season = ? AND circle_id = ? AND video_id = ?",
                season, circleId, videoId);
    }
}
