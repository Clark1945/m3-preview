package dev.m3collector;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.m3collector.discovery.YouTubeClient;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class LatestRunnerTest {

    private static YouTubeClient.Video video(String id, String title) {
        return new YouTubeClient.Video(id, title, "", Instant.EPOCH);
    }

    @Test
    void skipsStreamsButFallsBackWhenNothingElse() {
        var stream = video("a", "【雑談】おはよう");
        var song = video("b", "オリジナル曲 MV");
        assertEquals("b", LatestRunner.pick(List.of(stream, song)).orElseThrow().id());
        assertEquals("a", LatestRunner.pick(List.of(stream)).orElseThrow().id());
        assertEquals(true, LatestRunner.pick(List.of()).isEmpty());
    }
}
