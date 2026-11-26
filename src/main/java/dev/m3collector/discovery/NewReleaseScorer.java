package dev.m3collector.discovery;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 判斷一支影片是不是某社團在某季的新譜試聽。只看期間內的影片。
 * AUTO:標題有試聽關鍵字,而且有攤位號或本屆展會名稱。
 * REVIEW:只有部分訊號,要人工確認。
 * 攤位號單獨不算數:有些社團把它貼在每支影片(含直播、舊作)的簡介裡。
 */
public final class NewReleaseScorer {

    public enum Tier { AUTO, REVIEW, NONE }

    public record Result(Tier tier, List<String> signals) {}

    private static final Pattern PREVIEW = Pattern.compile(
            "cross\\s*-?\\s*fade|xfd|クロスフェード|クロフェ|試聴|(?<!同時)視聴(?!者)|trailer|トレーラー"
                    + "|teaser|ティザー|ダイジェスト|digest|preview");

    private static final Pattern STREAM = Pattern.compile("雑談|歌枠|同時視聴|朝活");

    /** 標題裡寫明年份與季節的 M3,用來排除舊作。 */
    private static final Pattern DATED_M3 = Pattern.compile(
            "m3(20\\d\\d)年?(春|秋)|m3(春|秋)(20\\d\\d)|(20\\d\\d)年?(春|秋)(?:の)?m3");

    private NewReleaseScorer() {}

    public static Result score(SeasonInfo season, String area, String number, String title, String description) {
        String head = normalize(title);
        String all = head + "\n" + normalize(description);
        String compact = all.replaceAll("[\\s\\-_‐‑–—―−・#【】\\[\\]()「」/|]", "");

        boolean booth = hasBooth(all, area, number);
        boolean event = mentions(compact, season.year(), season.autumn(), season.edition());
        // 試聽關鍵字只看標題,簡介裡常放其他作品的「試聴はこちら」
        boolean preview = PREVIEW.matcher(head).find();
        boolean otherSeason = titledForOtherSeason(season, head.replaceAll("[\\s\\-_#・]", ""));

        List<String> signals = new ArrayList<>();
        if (booth) signals.add("booth");
        if (event) signals.add("event");
        if (preview) signals.add("preview");
        if (otherSeason) signals.add("other-season");

        Tier tier;
        if (otherSeason) {
            tier = Tier.NONE;
        } else if (preview && (booth || event) && !STREAM.matcher(head).find()) {
            tier = Tier.AUTO;
        } else if (booth || event || preview) {
            tier = Tier.REVIEW;
        } else {
            tier = Tier.NONE;
        }
        return new Result(tier, signals);
    }

    /** 標題寫了別屆的 M3(例如 M3-2024秋),而且完全沒提本屆。 */
    private static boolean titledForOtherSeason(SeasonInfo season, String title) {
        var matcher = DATED_M3.matcher(title);
        boolean other = false;
        while (matcher.find()) {
            String year = matcher.group(1) != null ? matcher.group(1)
                    : matcher.group(4) != null ? matcher.group(4) : matcher.group(5);
            String half = matcher.group(2) != null ? matcher.group(2)
                    : matcher.group(3) != null ? matcher.group(3) : matcher.group(6);
            if (Integer.parseInt(year) == season.year() && half.equals(season.autumn() ? "秋" : "春")) {
                return false;
            }
            other = true;
        }
        return other;
    }

    /** text 必須已去掉空白與分隔符號。 */
    private static boolean mentions(String text, int year, boolean autumn, int edition) {
        String ja = autumn ? "秋" : "春";
        String en = autumn ? "(?:autumn|fall)" : "spring";
        String pattern = "m3(?:" + year + "年?)?" + ja
                + "|m3" + ja + year
                + "|" + year + "年?" + ja + "(?:の)?m3"
                + "|" + ja + "(?:の)?m3"
                + "|m3(?:" + year + ")?" + en
                + "|m3(?:第)?" + edition + "(?!\\d)"
                + "|第" + edition + "回(?:m3|即売会)";
        return Pattern.compile(pattern).matcher(text).find();
    }

    private static boolean hasBooth(String text, String area, String number) {
        if (area == null || number == null) {
            return false;
        }
        var parts = Pattern.compile("0*(\\d+)([a-z]*)").matcher(normalize(number));
        if (!parts.matches()) {
            return false;
        }
        // 前後不能接其他英數字,避免從網址或型番裡誤配
        String pattern = "(?<![a-z0-9])" + Pattern.quote(normalize(area))
                + "\\s*[\\-‐‑–—―−ー]?\\s*0*" + parts.group(1) + parts.group(2) + "(?![a-z0-9])";
        return Pattern.compile(pattern).matcher(text).find();
    }

    private static String normalize(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
}
