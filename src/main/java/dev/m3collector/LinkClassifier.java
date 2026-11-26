package dev.m3collector;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/** 依網域與路徑判斷連結的平台與種類。 */
public final class LinkClassifier {

    public record Link(String url, String platform, String kind, String externalId) {}

    private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern URL_IN_TEXT = Pattern.compile("https?://[\\x21-\\x7e]+");

    private LinkClassifier() {}

    public static Link classify(String raw) {
        // 欄位偶爾混有說明文字,取第一個網址
        var matcher = URL_IN_TEXT.matcher(raw.strip());
        String url = matcher.find() ? matcher.group() : raw.strip();
        URI uri;
        try {
            uri = URI.create(url.contains("://") ? url : "https://" + url);
        } catch (IllegalArgumentException e) {
            return new Link(url, "other", "invalid", null);
        }
        if (uri.getHost() == null) {
            return new Link(url, "other", "invalid", null);
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT).replaceFirst("^(www|m|mobile)\\.", "");
        String[] path = Arrays.stream(uri.getPath() == null ? new String[0] : uri.getPath().split("/"))
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);

        if (host.equals("youtube.com") || host.equals("music.youtube.com") || host.equals("youtu.be")) {
            return youtube(url, host, path, uri.getRawQuery());
        }
        if (is(host, "soundcloud.com")) {
            return soundcloud(url, host, path);
        }
        if (host.equals("twitter.com") || host.equals("x.com")) {
            return new Link(url, "x", "profile", path.length > 0 ? path[0] : null);
        }
        if (is(host, "bandcamp.com")) {
            return page(url, "bandcamp");
        }
        if (is(host, "spotify.com")) {
            return page(url, "spotify");
        }
        if (is(host, "booth.pm")) {
            return page(url, "booth");
        }
        if (is(host, "nicovideo.jp") || host.equals("nico.ms")) {
            return page(url, "nicovideo");
        }
        return page(url, "other");
    }

    private static Link youtube(String url, String host, String[] path, String query) {
        String first = path.length > 0 ? path[0] : "";
        if (host.equals("youtu.be")) {
            return video(url, first);
        }
        if (first.equals("watch")) {
            return video(url, param(query, "v"));
        }
        if (path.length > 1 && first.matches("shorts|live|embed")) {
            return video(url, path[1]);
        }
        if (first.equals("playlist")) {
            return new Link(url, "youtube", "playlist", param(query, "list"));
        }
        if (first.startsWith("@")) {
            return new Link(url, "youtube", "channel", first);
        }
        if (path.length > 1 && first.matches("channel|c|user")) {
            return new Link(url, "youtube", "channel", first + "/" + path[1]);
        }
        // 舊式自訂網址 youtube.com/名稱
        if (!first.isEmpty() && !first.matches("results|feed|hashtag|post|clip|redirect|channel|c|user")) {
            return new Link(url, "youtube", "channel", "c/" + first);
        }
        return new Link(url, "youtube", "other", null);
    }

    private static Link video(String url, String id) {
        return id != null && VIDEO_ID.matcher(id).matches()
                ? new Link(url, "youtube", "video", id)
                : new Link(url, "youtube", "other", null);
    }

    private static Link soundcloud(String url, String host, String[] path) {
        if (host.equals("on.soundcloud.com")) {
            return new Link(url, "soundcloud", "short", null);
        }
        if (!host.equals("soundcloud.com") || path.length == 0) {
            return new Link(url, "soundcloud", "other", null);
        }
        String kind;
        if (path.length == 1 || path[1].matches("tracks|sets|albums|popular-tracks|reposts") && path.length == 2) {
            kind = "profile";
        } else {
            kind = path[1].equals("sets") ? "playlist" : "track";
        }
        return new Link(url, "soundcloud", kind, path[0].toLowerCase(Locale.ROOT));
    }

    private static String param(String query, String name) {
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            if (pair.startsWith(name + "=")) {
                return pair.substring(name.length() + 1);
            }
        }
        return null;
    }

    private static boolean is(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }

    private static Link page(String url, String platform) {
        return new Link(url, platform, "page", null);
    }
}
