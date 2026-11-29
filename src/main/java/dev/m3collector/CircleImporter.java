package dev.m3collector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 把一季的 circles.json 匯入資料庫;重跑會整季覆蓋。只收連結欄有 YouTube 網址的社團,圖片與簡介不匯入。 */
@Service
public class CircleImporter {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public CircleImporter(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Transactional
    public int importSeason(String season, Path file) throws IOException {
        JsonNode items = mapper.readTree(Files.readAllBytes(file)).path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw new IllegalStateException(file + ": 找不到 items 陣列,不覆蓋既有資料");
        }
        jdbc.update("DELETE FROM circle WHERE season = ?", season);
        int imported = 0;
        for (JsonNode c : items) {
            if (!hasYoutubeLink(c.path("links"))) {
                continue;
            }
            imported++;
            long id = c.required("id").asLong();
            String updated = text(c, "updatedAt");
            jdbc.update("""
                    INSERT INTO circle (season, circle_id, name, phonetic, genre, area, number, adult, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    season, id, c.required("name").asText(), text(c, "phonetic"), text(c, "genre"),
                    text(c, "area"), text(c, "number"), c.path("adult").asBoolean(false),
                    updated == null ? null : OffsetDateTime.parse(updated));
            importLinks(season, id, c.path("links"));
            importEmbeds(season, id, c.path("embeds"));
        }
        return imported;
    }

    static boolean hasYoutubeLink(JsonNode links) {
        for (JsonNode link : links) {
            String url = text(link, "url");
            if (url != null && LinkClassifier.classify(url).platform().equals("youtube")) {
                return true;
            }
        }
        return false;
    }

    private void importLinks(String season, long id, JsonNode links) {
        links.properties().forEach(entry -> {
            String url = text(entry.getValue(), "url");
            if (url == null) {
                return;
            }
            var link = LinkClassifier.classify(url);
            jdbc.update("""
                    INSERT INTO circle_link (season, circle_id, field, url, platform, kind, external_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    season, id, entry.getKey(), link.url(), link.platform(), link.kind(), link.externalId());
        });
    }

    private void importEmbeds(String season, long id, JsonNode embeds) {
        int position = 0;
        for (JsonNode e : embeds) {
            String type = text(e, "type");
            String embedId = text(e, "id");
            if (type != null && embedId != null) {
                jdbc.update("INSERT INTO circle_embed (season, circle_id, position, type, embed_id) VALUES (?, ?, ?, ?, ?)",
                        season, id, position++, type, embedId);
            }
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isNull()) {
            return null;
        }
        String s = value.asText("").strip();
        return s.isEmpty() ? null : s;
    }
}
