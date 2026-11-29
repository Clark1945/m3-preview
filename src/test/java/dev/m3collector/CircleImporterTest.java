package dev.m3collector;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class CircleImporterTest {

    private static boolean has(String json) throws Exception {
        return CircleImporter.hasYoutubeLink(new ObjectMapper().readTree(json));
    }

    @Test
    void detectsYoutubeInAnyField() throws Exception {
        assertTrue(has("{\"site\":{\"url\":\"https://youtu.be/apzUMrZ520I\"}}"));
        assertFalse(has("{\"youtube\":{\"url\":\"https://shop.booth.pm/\"},\"sns\":{\"url\":\"\"}}"));
        assertFalse(has("{}"));
    }
}
