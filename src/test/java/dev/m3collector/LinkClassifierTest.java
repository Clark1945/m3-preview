package dev.m3collector;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LinkClassifierTest {

    @ParameterizedTest
    @CsvSource(nullValues = "null", textBlock = """
            https://www.youtube.com/@abc,                 youtube,    channel,  @abc
            https://youtube.com/channel/UC123?x=1,        youtube,    channel,  channel/UC123
            https://www.youtube.com/ariableyes,           youtube,    channel,  c/ariableyes
            https://youtu.be/apzUMrZ520I?si=zz,           youtube,    video,    apzUMrZ520I
            https://www.youtube.com/watch?v=ulFT097queQ,  youtube,    video,    ulFT097queQ
            https://www.youtube.com/playlist?list=PL9,    youtube,    playlist, PL9
            https://soundcloud.com/Foo,                   soundcloud, profile,  foo
            https://soundcloud.com/foo/sets/bar,          soundcloud, playlist, foo
            https://soundcloud.com/foo/song,              soundcloud, track,    foo
            https://on.soundcloud.com/AbCd,               soundcloud, short,    null
            https://x.com/someone,                        x,          profile,  someone
            https://mobile.twitter.com/someone,           x,          profile,  someone
            https://shop.booth.pm/items/1,                booth,      page,     null
            https://a.bandcamp.com/,                      bandcamp,   page,     null
            https://notyoutube.com/@abc,                  other,      page,     null
            なし,                                          other,      invalid,  null
            """)
    void classifies(String url, String platform, String kind, String externalId) {
        var link = LinkClassifier.classify(url);
        assertEquals(platform, link.platform());
        assertEquals(kind, link.kind());
        assertEquals(externalId, link.externalId());
    }
}
