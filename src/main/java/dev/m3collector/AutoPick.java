package dev.m3collector;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 一個社團常有多支自動收錄的影片(分曲、Shorts、重複上傳),挑最像本屆總試聽的幾支。 */
public final class AutoPick {

    public record Candidate(String videoId, String title, Instant publishedAt) {}

    static final int LIMIT = 3;

    private static final Pattern SHORTS = Pattern.compile("#\\s*shorts?");
    private static final Pattern CROSSFADE = Pattern.compile("cross\\s*-?\\s*fade|xfd|クロスフェード|全曲");
    private static final Pattern OTHER_EVENT = Pattern.compile("例大祭|紅楼夢|コミックマーケット|コミケ|【c\\d{2,3}");

    private AutoPick() {}

    public static List<String> pick(List<Candidate> candidates) {
        Comparator<Candidate> order = Comparator
                .comparing((Candidate c) -> has(SHORTS, c))
                .thenComparing(c -> has(OTHER_EVENT, c) && !normalize(c.title()).contains("m3"))
                .thenComparing(c -> !has(CROSSFADE, c))
                .thenComparing(Candidate::publishedAt, Comparator.reverseOrder());
        var titles = new HashSet<String>();
        return candidates.stream()
                .sorted(order)
                .filter(c -> titles.add(normalize(c.title()).replaceAll("\\s", ""))) // 同名視為重複上傳
                .limit(LIMIT)
                .map(Candidate::videoId)
                .toList();
    }

    private static boolean has(Pattern pattern, Candidate c) {
        return pattern.matcher(normalize(c.title())).find();
    }

    private static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
}
