package dev.m3collector;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.m3collector.discovery.SeasonInfo;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RegisteredVideosTest {

    private final SeasonInfo season = SeasonInfo.of("2026f");

    @Test
    void rejectsOldAndUnavailableVideos() {
        assertTrue(RegisteredVideos.eligible(season, true, Instant.parse("2026-10-10T00:00:00Z")));
        assertFalse(RegisteredVideos.eligible(season, true, Instant.parse("2023-11-10T00:00:00Z")));
        assertFalse(RegisteredVideos.eligible(season, true, null));
        assertTrue(RegisteredVideos.eligible(season, false, null));
    }
}
