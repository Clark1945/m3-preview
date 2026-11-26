package dev.m3collector;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AutoPickTest {

    private static AutoPick.Candidate video(String id, String title, int day) {
        return new AutoPick.Candidate(id, title, Instant.parse("2026-10-%02dT00:00:00Z".formatted(day)));
    }

    @Test
    void prefersFullCrossfadeAndDropsDuplicates() {
        var picked = AutoPick.pick(List.of(
                video("short", "Album XFD #shorts", 20),
                video("other", "【秋季例大祭13 XFD】別作品", 19),
                video("track", "01 公式試聴映像", 18),
                video("full", "Album 全曲クロスフェード", 10),
                video("dup", "Album  全曲クロスフェード", 9)));
        assertEquals(List.of("full", "track", "other"), picked);
    }
}
