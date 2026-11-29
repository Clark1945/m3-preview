package dev.m3collector.discovery;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** YouTube Data API v3。只用每次 1 單位的方法,不用 search.list。 */
@Component
public class YouTubeClient {

    /** subscribers 是 null 代表頻道主隱藏訂閱數。API 回傳的值只有三位有效數字。 */
    public record Channel(String channelId, String uploadsPlaylist, String resolvedBy, Long subscribers) {}

    public record Video(String id, String title, String description, Instant publishedAt) {

        public LocalDate date() {
            return publishedAt.atZone(ZoneId.of("Asia/Tokyo")).toLocalDate();
        }
    }

    /** 一頁 50 支。越舊的季度要翻越多頁;翻到期間之前就會停。 */
    private static final int MAX_PAGES = 40;

    private final RestClient http;
    private final String apiKey;
    private int calls;
    private int truncated;

    public YouTubeClient(RestClient.Builder builder, @Value("${YOUTUBE_API_KEY:}") String apiKey) {
        this.apiKey = apiKey.strip();
        this.http = builder.baseUrl("https://www.googleapis.com/youtube/v3").build();
    }

    public int calls() {
        return calls;
    }

    /** 翻到頁數上限還沒翻到期間開頭的次數,這些頻道可能漏抓。 */
    public int truncated() {
        return truncated;
    }

    public record VideoInfo(String channelId, Instant publishedAt) {}

    /** 一次最多 50 支。回傳裡沒有的 ID 代表已刪除或設為私人。 */
    public Map<String, VideoInfo> videos(List<String> ids) {
        Map<String, VideoInfo> result = new HashMap<>();
        for (JsonNode item : get("/videos?part=snippet&id={ids}", String.join(",", ids)).path("items")) {
            JsonNode snippet = item.path("snippet");
            result.put(item.path("id").asText(), new VideoInfo(snippet.path("channelId").asText(),
                    Instant.parse(snippet.path("publishedAt").asText())));
        }
        return result;
    }

    /** reference 是 LinkClassifier 的 externalId:@handle、channel/UC…、user/名稱、c/名稱。 */
    public Optional<Channel> resolve(String reference) {
        if (reference.startsWith("@")) {
            return channel("forHandle", reference, "handle");
        }
        String value = reference.substring(reference.indexOf('/') + 1);
        if (reference.startsWith("channel/")) {
            return channel("id", value, "id");
        }
        if (reference.startsWith("user/")) {
            return channel("forUsername", value, "username");
        }
        // c/名稱 沒有對應的查詢參數,只能猜同名的 handle 或舊帳號
        return channel("forHandle", "@" + value, "guess-handle")
                .or(() -> channel("forUsername", value, "guess-username"));
    }

    private Optional<Channel> channel(String param, String value, String resolvedBy) {
        // 多要 statistics 不多花配額
        JsonNode body = get("/channels?part=contentDetails,statistics&" + param + "={v}", value);
        JsonNode item = body.path("items").path(0);
        String uploads = item.path("contentDetails").path("relatedPlaylists").path("uploads").asText("");
        if (uploads.isEmpty()) {
            return Optional.empty();
        }
        JsonNode statistics = item.path("statistics");
        Long subscribers = statistics.path("hiddenSubscriberCount").asBoolean(false)
                || !statistics.hasNonNull("subscriberCount") ? null : statistics.path("subscriberCount").asLong();
        return Optional.of(new Channel(item.path("id").asText(), uploads, resolvedBy, subscribers));
    }

    /** 上傳清單的第一頁(最多 50 支),由新到舊。沒有公開影片時回空清單。 */
    public List<Video> recentUploads(String playlistId) {
        JsonNode body;
        try {
            body = get("/playlistItems?part=snippet,contentDetails&maxResults=50&playlistId={p}", playlistId);
        } catch (HttpClientErrorException.NotFound e) {
            return List.of();
        }
        List<Video> videos = new ArrayList<>();
        for (JsonNode item : body.path("items")) {
            String published = item.path("contentDetails").path("videoPublishedAt").asText("");
            if (!published.isEmpty()) {
                videos.add(new Video(item.path("contentDetails").path("videoId").asText(),
                        item.path("snippet").path("title").asText(), "", Instant.parse(published)));
            }
        }
        videos.sort((a, b) -> b.publishedAt().compareTo(a.publishedAt()));
        return videos;
    }

    /** 由新到舊列出上傳影片,翻到比 since 舊為止。 */
    public List<Video> uploadsSince(String playlistId, LocalDate since) {
        List<Video> videos = new ArrayList<>();
        String token = "";
        for (int page = 0; page < MAX_PAGES; page++) {
            JsonNode body;
            try {
                body = get("/playlistItems?part=snippet,contentDetails&maxResults=50&playlistId={p}&pageToken={t}",
                        playlistId, token);
            } catch (HttpClientErrorException.NotFound e) {
                return videos; // 頻道沒有任何公開影片
            }
            boolean reachedOlder = false;
            for (JsonNode item : body.path("items")) {
                String published = item.path("contentDetails").path("videoPublishedAt").asText("");
                if (published.isEmpty()) {
                    continue; // 私人或已刪除
                }
                var video = new Video(item.path("contentDetails").path("videoId").asText(),
                        item.path("snippet").path("title").asText(),
                        item.path("snippet").path("description").asText(),
                        Instant.parse(published));
                if (video.date().isBefore(since)) {
                    reachedOlder = true;
                } else {
                    videos.add(video);
                }
            }
            token = body.path("nextPageToken").asText("");
            if (token.isEmpty() || reachedOlder) {
                return videos;
            }
        }
        truncated++;
        return videos;
    }

    private JsonNode get(String uri, Object... variables) {
        if (apiKey.isEmpty()) {
            throw new IllegalStateException(".env 沒有設定 YOUTUBE_API_KEY");
        }
        calls++;
        // 金鑰放標頭,不放網址,避免出現在記錄與例外訊息裡
        return http.get().uri(uri, variables).header("X-goog-api-key", apiKey).retrieve().body(JsonNode.class);
    }
}
