package dev.m3collector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /**
     * youtube:社團登錄、而且可當本季試聽的影片;unchecked 表示其中有還沒查過上傳日期的。
     * offSeason:目錄試聽欄位裡不屬於本季(或已下架)的影片,只提供連結。
     * auto:自動找到的影片,只有 youtube 是空的時候才會用到。
     * latest:上面兩者都沒有時,頻道最新的一支(不保證和 M3 有關),最多一個。
     */
    public record Circle(long id, String name, String phonetic, String genre, String space, boolean adult,
                         List<String> youtube, List<String> auto, List<String> soundcloud, List<String> nicovideo,
                         List<Link> links, Long subscribers, boolean unchecked, List<String> offSeason, List<String> latest) {}

    /**
     * 可播的自動搜尋影片:人工決定優先,沒審過的只收 AUTO。
     * YouTube API 資料最多保存 30 天,過期的不使用。
     */
    static final String USABLE_FOUND = """
            video_candidate v LEFT JOIN video_review r USING (season, circle_id, video_id)
             WHERE v.fetched_at > now() - interval '30 days'
               AND coalesce(r.decision, CASE WHEN v.tier = 'AUTO' THEN 'ACCEPT' END) = 'ACCEPT'""";

    /** 社團和 YouTube 頻道的對應:頻道連結,或單支影片連結反查到的頻道。 */
    static final String CIRCLE_CHANNELS = """
            SELECT l.season, l.circle_id, s.channel_id
              FROM circle_link l
              JOIN music_circle m USING (season, circle_id)
              JOIN youtube_channel_stats s ON s.reference = l.external_id
             WHERE l.platform = 'youtube' AND l.kind = 'channel' AND s.channel_id IS NOT NULL
               AND s.fetched_at > now() - interval '30 days'
             UNION
            SELECT l.season, l.circle_id, i.channel_id
              FROM circle_link l
              JOIN music_circle m USING (season, circle_id)
              JOIN video_info i ON i.video_id = l.external_id
             WHERE l.platform = 'youtube' AND l.kind = 'video' AND i.channel_id IS NOT NULL
               AND i.fetched_at > now() - interval '30 days'""";

    private static final String LATEST = "SELECT x.season, x.circle_id, t.video_id FROM (" + CIRCLE_CHANNELS
            + ") x JOIN channel_latest t USING (channel_id)"
            + " WHERE t.video_id IS NOT NULL AND t.fetched_at > now() - interval '30 days'";

    private final JdbcTemplate jdbc;

    private final RegisteredVideos registeredVideos;

    public CircleController(JdbcTemplate jdbc, RegisteredVideos registeredVideos) {
        this.jdbc = jdbc;
        this.registeredVideos = registeredVideos;
    }

    /** 新到舊;同年的秋 (f) 排在春 (s) 前面。 */
    @GetMapping
    public List<Season> seasons() {
        Map<String, Set<Long>> found = new HashMap<>();
        jdbc.query("SELECT DISTINCT v.season, v.circle_id FROM " + USABLE_FOUND
                        + " AND EXISTS (SELECT 1 FROM music_circle m WHERE m.season = v.season"
                        + " AND m.circle_id = v.circle_id)",
                rs -> {
                    found.computeIfAbsent(rs.getString("season"), k -> new HashSet<>()).add(rs.getLong("circle_id"));
                });
        jdbc.query(LATEST, rs -> {
            found.computeIfAbsent(rs.getString("season"), k -> new HashSet<>()).add(rs.getLong("circle_id"));
        });
        return jdbc.query("""
                SELECT season, count(*) AS circles, bool_or(adult) AS has_adult
                  FROM music_circle
                 GROUP BY season
                 ORDER BY left(season, 4) DESC, right(season, 1)""",
                (rs, i) -> {
                    String season = rs.getString("season");
                    Set<Long> playable = new HashSet<>(found.getOrDefault(season, Set.of()));
                    registeredVideos.forSeason(season).forEach((id, entries) -> {
                        if (entries.stream().anyMatch(RegisteredVideos.Entry::eligible)) {
                            playable.add(id);
                        }
                    });
                    return new Season(season, rs.getInt("circles"), playable.size(), rs.getBoolean("has_adult"));
                });
    }

    @GetMapping("/{season}/circles")
    public List<Circle> circles(@PathVariable String season) {
        Map<Long, Circle> circles = new LinkedHashMap<>();
        var registered = registeredVideos.forSeason(season);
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
                    var entries = registered.getOrDefault(id, List.of());
                    List<String> youtube = entries.stream().filter(RegisteredVideos.Entry::eligible)
                            .map(RegisteredVideos.Entry::videoId).distinct().toList();
                    boolean unchecked = entries.stream().anyMatch(e -> e.eligible() && !e.checked());
                    // 直接連結本來就在 links 裡,這裡只補目錄試聽欄位
                    List<String> offSeason = entries.stream()
                            .filter(e -> !e.eligible() && e.source().equals("embed"))
                            .map(RegisteredVideos.Entry::videoId).distinct().toList();
                    circles.put(id, new Circle(id, rs.getString("name"), rs.getString("phonetic"),
                            rs.getString("genre"), space, rs.getBoolean("adult"),
                            youtube, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                            new ArrayList<>(), rs.getObject("subscribers", Long.class), unchecked, offSeason, new ArrayList<>()));
                }, season);

        jdbc.query("SELECT circle_id, type, embed_id FROM circle_embed WHERE season = ? ORDER BY circle_id, position",
                rs -> {
                    Circle c = circles.get(rs.getLong("circle_id"));
                    String id = rs.getString("embed_id");
                    if (c == null) {
                        return; // 非音樂類社團不在清單裡
                    }
                    switch (rs.getString("type")) {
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
                SELECT circle_id, platform, url FROM circle_link
                 WHERE season = ? AND kind <> 'invalid' ORDER BY circle_id, field""",
                rs -> {
                    Circle c = circles.get(rs.getLong("circle_id"));
                    String platform = rs.getString("platform");
                    if (c == null) {
                        return;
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
        // 沒有本季影片的社團:取它各頻道裡最新的一支
        jdbc.query(LATEST + " AND x.season = ? ORDER BY t.published_at DESC", rs -> {
            Circle c = circles.get(rs.getLong("circle_id"));
            if (c != null && c.youtube().isEmpty() && c.auto().isEmpty() && c.latest().isEmpty()) {
                c.latest().add(rs.getString("video_id"));
            }
        }, season);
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
}
