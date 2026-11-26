package dev.m3collector;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seasons")
public class CircleController {

    public record Season(String season, int circles, int playable, boolean hasAdultFlag) {}

    public record Link(String platform, String url) {}

    /** auto 是自動找到的影片,只有社團沒登錄任何 YouTube 試聽時才會有。 */
    public record Circle(long id, String name, String phonetic, String genre, String space, boolean adult,
                         List<String> youtube, List<String> auto, List<String> soundcloud, List<String> nicovideo,
                         List<Link> links, Long subscribers) {}

    /**
     * 可播的自動搜尋影片:人工決定優先,沒審過的只收 AUTO。
     * YouTube API 資料最多保存 30 天,過期的不使用。
     */
    private static final String USABLE_FOUND = """
            video_candidate v LEFT JOIN video_review r USING (season, circle_id, video_id)
             WHERE v.fetched_at > now() - interval '30 days'
               AND coalesce(r.decision, CASE WHEN v.tier = 'AUTO' THEN 'ACCEPT' END) = 'ACCEPT'""";

    private final JdbcTemplate jdbc;

    public CircleController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 新到舊;同年的秋 (f) 排在春 (s) 前面。 */
    @GetMapping
    public List<Season> seasons() {
        return jdbc.query("""
                WITH found AS (SELECT DISTINCT season, circle_id FROM %s)
                SELECT c.season, count(*) AS circles,
                       count(*) FILTER (WHERE EXISTS (
                           SELECT 1 FROM circle_embed e
                            WHERE e.season = c.season AND e.circle_id = c.circle_id AND e.type = 'youtube')
                         OR EXISTS (
                           SELECT 1 FROM circle_link l
                            WHERE l.season = c.season AND l.circle_id = c.circle_id
                              AND l.platform = 'youtube' AND l.kind = 'video')
                         OR EXISTS (
                           SELECT 1 FROM found f
                            WHERE f.season = c.season AND f.circle_id = c.circle_id)) AS playable,
                       bool_or(c.adult) AS has_adult
                  FROM music_circle c
                 GROUP BY c.season
                 ORDER BY left(c.season, 4) DESC, right(c.season, 1)""".formatted(USABLE_FOUND),
                (rs, i) -> new Season(rs.getString("season"), rs.getInt("circles"),
                        rs.getInt("playable"), rs.getBoolean("has_adult")));
    }

    @GetMapping("/{season}/circles")
    public List<Circle> circles(@PathVariable String season) {
        Map<Long, Circle> circles = new LinkedHashMap<>();
        // 有多個頻道時取訂閱數最多的那個
        jdbc.query("""
                SELECT c.circle_id, c.name, c.phonetic, c.genre, c.area, c.number, c.adult,
                       (SELECT max(s.subscribers) FROM circle_link l
                          JOIN youtube_channel_stats s ON s.reference = l.external_id
                         WHERE l.season = c.season AND l.circle_id = c.circle_id
                           AND l.platform = 'youtube' AND l.kind = 'channel'
                           AND s.fetched_at > now() - interval '30 days') AS subscribers
                  FROM music_circle c WHERE c.season = ? ORDER BY c.area, c.number, c.circle_id""",
                rs -> {
                    long id = rs.getLong("circle_id");
                    String area = rs.getString("area");
                    String number = rs.getString("number");
                    String space = area == null || number == null ? "" : area + "-" + number;
                    circles.put(id, new Circle(id, rs.getString("name"), rs.getString("phonetic"),
                            rs.getString("genre"), space, rs.getBoolean("adult"),
                            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                            new ArrayList<>(), rs.getObject("subscribers", Long.class)));
                }, season);

        jdbc.query("SELECT circle_id, type, embed_id FROM circle_embed WHERE season = ? ORDER BY circle_id, position",
                rs -> {
                    Circle c = circles.get(rs.getLong("circle_id"));
                    String id = rs.getString("embed_id");
                    if (c == null) {
                        return; // 非音樂類社團不在清單裡
                    }
                    switch (rs.getString("type")) {
                        case "youtube" -> addYoutube(c, id);
                        case "soundcloud" -> {
                            if (id.matches("\\d+")) {
                                c.soundcloud().add(id);
                            }
                        }
                        case "nicovideo" -> {
                            if (id.matches("[a-z]{2}\\d+")) {
                                c.nicovideo().add(id);
                            }
                        }
                        default -> { }
                    }
                }, season);

        jdbc.query("""
                SELECT circle_id, platform, kind, url, external_id FROM circle_link
                 WHERE season = ? AND kind <> 'invalid' ORDER BY circle_id, field""",
                rs -> {
                    Circle c = circles.get(rs.getLong("circle_id"));
                    String platform = rs.getString("platform");
                    if (c == null) {
                        return;
                    }
                    if (platform.equals("youtube") && rs.getString("kind").equals("video")) {
                        addYoutube(c, rs.getString("external_id"));
                    }
                    String url = rs.getString("url");
                    if (!url.contains("://")) {
                        url = "https://" + url;
                    }
                    // 網址是社團自填的,只放行 http(s)
                    if (url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8)) {
                        c.links().add(new Link(platform, url));
                    }
                }, season);

        addDiscovered(season, circles);
        return List.copyOf(circles.values());
    }

    private void addDiscovered(String season, Map<Long, Circle> circles) {
        Map<Long, List<AutoPick.Candidate>> found = new LinkedHashMap<>();
        jdbc.query("SELECT v.circle_id, v.video_id, v.title, v.published_at FROM " + USABLE_FOUND
                        + " AND v.season = ?",
                rs -> {
                    found.computeIfAbsent(rs.getLong("circle_id"), id -> new ArrayList<>())
                            .add(new AutoPick.Candidate(rs.getString("video_id"), rs.getString("title"),
                                    rs.getTimestamp("published_at").toInstant()));
                }, season);
        found.forEach((id, candidates) -> {
            Circle c = circles.get(id);
            if (c != null && c.youtube().isEmpty()) {
                c.auto().addAll(AutoPick.pick(candidates));
            }
        });
    }

    private static void addYoutube(Circle c, String id) {
        if (id != null && id.matches("[A-Za-z0-9_-]{11}") && !c.youtube().contains(id)) {
            c.youtube().add(id);
        }
    }
}
