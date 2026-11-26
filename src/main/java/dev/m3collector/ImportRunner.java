package dev.m3collector;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "m3.import", havingValue = "true")
public class ImportRunner implements ApplicationRunner {

    static final List<String> SEASONS = List.of(
            "2022f", "2023s", "2023f", "2024s", "2024f", "2025s", "2025f", "2026s", "2026f");

    private static final Logger log = LoggerFactory.getLogger(ImportRunner.class);

    private final CircleImporter importer;
    private final Path dataDir;

    public ImportRunner(CircleImporter importer, @Value("${m3.data-dir}") Path dataDir) {
        this.importer = importer;
        this.dataDir = dataDir;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        for (String season : SEASONS) {
            Path file = dataDir.resolve(season + ".json");
            if (!Files.exists(file)) {
                log.warn("{}: 找不到 {},略過", season, file);
                continue;
            }
            log.info("{}: 匯入 {} 個社團", season, importer.importSeason(season, file));
        }
    }
}
