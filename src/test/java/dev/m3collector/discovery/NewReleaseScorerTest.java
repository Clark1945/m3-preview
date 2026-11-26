package dev.m3collector.discovery;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NewReleaseScorerTest {

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            【#M3秋2026】まわるせかい XFD            ; ''                          ; AUTO
            Album Crossfade                         ; M3-2026秋 シ-23a             ; AUTO
            Album Crossfade                         ; ２０２６年秋のＭ３にて頒布      ; AUTO
            new song                                ; 第一展示場 シ23a              ; REVIEW
            Album Preview                           ; 第一展示場 シ23a              ; AUTO
            【M3-2024秋】old album【XFD】              ; M3-2026秋 シ-23a             ; NONE
            【雑談】M3秋2026 XFD公開                   ; シ-23a                       ; REVIEW
            【同時視聴】映画                            ; ''                          ; NONE
            Album [XFD] M3-58                       ; ''                          ; AUTO
            Album Crossfade                         ; ''                          ; REVIEW
            M3秋の新譜について                        ; ''                          ; REVIEW
            【M3-2026春】Album XFD                   ; ''                          ; NONE
            雑談配信                                  ; 試聴はこちら                   ; NONE
            new song                                ; https://example.com/xシ-23abc ; NONE
            new song                                ; M3-2026春 か-38b              ; NONE
            """)
    void scores(String title, String description, NewReleaseScorer.Tier expected) {
        var result = NewReleaseScorer.score(SeasonInfo.of("2026f"), "シ", "23a", title, description);
        assertEquals(expected, result.tier(), result.signals().toString());
    }
}
