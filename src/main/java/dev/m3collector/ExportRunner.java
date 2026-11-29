package dev.m3collector;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 匯出靜態網站:網頁檔加上各季資料的 JSON,可直接放到任何靜態主機。
 * 成人向社團不匯出(只在畫面上隱藏的話,資料仍然公開)。
 */
@Component
@ConditionalOnProperty(name = "m3.export", havingValue = "true")
public class ExportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ExportRunner.class);

    private final CircleController circles;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final Path out;

    public ExportRunner(CircleController circles, JdbcTemplate jdbc, ObjectMapper mapper,
                        @Value("${m3.export-dir:dist}") Path out) {
        this.circles = circles;
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.out = out;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        Path data = out.resolve("data");
        Files.createDirectories(data);
        for (var resource : new PathMatchingResourcePatternResolver().getResources("classpath:/static/*")) {
            try (var in = resource.getInputStream()) {
                Files.copy(in, out.resolve(resource.getFilename()), StandardCopyOption.REPLACE_EXISTING);
            }
        }

        // 有些季度的來源沒有成人標記:任何一季被標過成人向的社團名,全部季度都排除
        Set<String> adultNames = new HashSet<>();
        for (String name : jdbc.queryForList("SELECT name FROM circle WHERE adult", String.class)) {
            adultNames.add(key(name));
        }

        List<Map<String, Object>> seasons = new ArrayList<>();
        for (var season : circles.seasons()) {
            var list = circles.circles(season.season()).stream()
                    .filter(c -> !c.adult() && !adultNames.contains(key(c.name())))
                    .toList();
            mapper.writeValue(data.resolve(season.season() + ".json").toFile(), list);
            long playable = list.stream()
                    .filter(c -> !c.youtube().isEmpty() || !c.auto().isEmpty() || !c.latest().isEmpty())
                    .count();
            var entry = new LinkedHashMap<String, Object>();
            entry.put("season", season.season());
            entry.put("circles", list.size());
            entry.put("playable", playable);
            entry.put("hasAdultFlag", season.hasAdultFlag());
            seasons.add(entry);
            log.info("{}: 匯出 {} 個社團,可播 {}", season.season(), list.size(), playable);
        }
        mapper.writeValue(data.resolve("seasons.json").toFile(), seasons);

        // 前端據此改讀 data/,並在資料超過 30 天時停用 YouTube API 取得的內容
        Files.writeString(out.resolve("config.js"),
                "window.M3_CONFIG = { static: true, generatedAt: '" + Instant.now() + "' };\n");
        log.info("完成,輸出在 {}", out.toAbsolutePath());
    }

    private static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
    }
}
