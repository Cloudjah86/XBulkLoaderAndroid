package de.cloudjah86.xbulkloader.api.syndication;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.cloudjah86.xbulkloader.api.MediaUrls;
import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;

/**
 * Parser fuer den experimentellen No-Key-Zugang ueber die inoffizielle
 * Syndication-Schnittstelle (cdn.syndication.twimg.com).
 *
 * Die Antwort ist offiziell nicht dokumentiert; deshalb wird hier *tolerant*
 * gesucht: zuerst "tweets", sonst rekursiv das groesste Array von Objekten,
 * die wie Tweets aussehen.
 */
public final class SynParser {

    private SynParser() {
    }

    public static List<MediaItem> parseTimeline(String json, Quality quality) throws JSONException {
        List<MediaItem> result = new ArrayList<MediaItem>();
        Set<String> seen = new HashSet<String>();

        JSONObject root = new JSONObject(json);
        JSONArray tweets = findTweetArray(root);
        if (tweets == null) {
            return result;
        }

        for (int i = 0; i < tweets.length(); i++) {
            JSONObject tweet = tweets.optJSONObject(i);
            if (!looksLikeTweet(tweet)) {
                continue;
            }
            JSONObject effective = tweet;
            JSONObject retweeted = tweet.optJSONObject("retweeted_status");
            if (retweeted != null && looksLikeTweet(retweeted)) {
                effective = retweeted;
            }

            String screenName = findString(effective, "screen_name");
            if (screenName.isEmpty()) {
                screenName = findString(tweet, "screen_name");
            }
            JSONObject user = effective.optJSONObject("user");
            if (screenName.isEmpty() && user != null) {
                screenName = user.optString("screen_name", "");
            }

            String tweetId = firstNonEmpty(
                    stringOf(effective, "id_str"),
                    stringOf(tweet, "id_str"),
                    stringOf(effective, "id"),
                    stringOf(tweet, "id"));
            String createdAt = firstNonEmpty(
                    stringOf(effective, "created_at"),
                    stringOf(tweet, "created_at"));

            JSONArray media = findMediaArray(effective);
            if (media == null) {
                media = findMediaArray(tweet);
            }
            if (media == null) {
                continue;
            }
            for (int j = 0; j < media.length(); j++) {
                JSONObject m = media.optJSONObject(j);
                if (m == null) {
                    continue;
                }
                String key = firstNonEmpty(
                        stringOf(m, "id_str"),
                        stringOf(m, "media_url_https"),
                        stringOf(m, "media_url"));
                if (key.isEmpty() || seen.contains(key)) {
                    continue;
                }
                seen.add(key);
                MediaItem item = toItem(m, key, tweetId, screenName, createdAt, quality);
                if (item != null) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    /** Cursor fuer die naechste Seite, oder null. */
    public static String nextCursor(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        String[] keys = {"next_cursor", "cursor", "min_position", "show_more_cursor", "nextCursor"};
        for (String key : keys) {
            String v = findString(root, key);
            if (!v.isEmpty() && !"0".equals(v) && !"false".equals(v)) {
                return v;
            }
        }
        return null;
    }

    /** Account-Objekt aus einem Syndication-Tweet (Profilbild/Name). */
    public static XUser parseUser(String json, String fallbackScreenName) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONArray tweets = findTweetArray(root);
        String id = "";
        String screenName = fallbackScreenName;
        String name = "";
        String image = "";
        if (tweets != null) {
            for (int i = 0; i < tweets.length(); i++) {
                JSONObject t = tweets.optJSONObject(i);
                if (!looksLikeTweet(t)) {
                    continue;
                }
                JSONObject u = t.optJSONObject("user");
                if (u == null) {
                    continue;
                }
                if (screenName.isEmpty()) {
                    screenName = u.optString("screen_name", "");
                }
                if (name.isEmpty()) {
                    name = u.optString("name", "");
                }
                if (image.isEmpty()) {
                    image = firstNonEmpty(u.optString("profile_image_url_https", ""),
                            u.optString("profile_image_url", ""));
                }
                if (id.isEmpty()) {
                    id = firstNonEmpty(t.optString("id_str", ""), t.optString("id", ""));
                }
                break;
            }
        }
        return new XUser(id, screenName, name, image, 0L);
    }

    // -------------------------------------------------------------------

    private static MediaItem toItem(JSONObject m, String key, String tweetId,
                                    String screenName, String createdAt, Quality quality) {
        String type = m.optString("type", "photo");
        String mediaUrl = firstNonEmpty(
                m.optString("media_url_https", ""),
                m.optString("media_url", ""));
        if (mediaUrl.isEmpty()) {
            return null;
        }
        int[] size = sizeOf(m);

        MediaItem.Builder b = MediaItem.builder()
                .mediaKey(key)
                .tweetId(tweetId)
                .tweetUrl(tweetId.isEmpty() ? "" : "https://x.com/" + screenName + "/status/" + tweetId)
                .createdAtText(createdAt)
                .width(size[0])
                .height(size[1]);

        if ("photo".equals(type)) {
            b.type(MediaItem.Type.PHOTO)
             .url(MediaUrls.v1Image(mediaUrl, quality))
             .thumbUrl(MediaUrls.v1Image(mediaUrl, Quality.SMALL));
            return b.build();
        }

        JSONObject videoInfo = m.optJSONObject("video_info");
        JSONArray variants = videoInfo != null ? videoInfo.optJSONArray("variants") : null;
        List<MediaItem.Variant> list = new ArrayList<MediaItem.Variant>();
        String best = MediaUrls.bestVideoUrl(variants, quality, list);
        if (best == null) {
            b.type(MediaItem.Type.PHOTO)
             .url(MediaUrls.v1Image(mediaUrl, quality))
             .thumbUrl(MediaUrls.v1Image(mediaUrl, Quality.SMALL));
            return b.build();
        }
        b.type("animated_gif".equals(type) ? MediaItem.Type.GIF : MediaItem.Type.VIDEO)
         .url(best)
         .thumbUrl(MediaUrls.v1Image(mediaUrl, Quality.SMALL))
         .durationMs(videoInfo != null ? videoInfo.optLong("duration_millis", 0L) : 0L);
        for (MediaItem.Variant v : list) {
            b.addVariant(v);
        }
        return b.build();
    }

    private static int[] sizeOf(JSONObject m) {
        JSONObject sizes = m.optJSONObject("sizes");
        if (sizes != null) {
            JSONObject large = sizes.optJSONObject("large");
            if (large != null) {
                return new int[]{large.optInt("w", 0), large.optInt("h", 0)};
            }
        }
        JSONObject videoInfo = m.optJSONObject("video_info");
        if (videoInfo != null) {
            JSONArray variants = videoInfo.optJSONArray("variants");
            if (variants != null && variants.length() > 0) {
                JSONObject v = variants.optJSONObject(0);
                if (v != null) {
                    String url = v.optString("url", "");
                    java.util.regex.Matcher mm =
                            java.util.regex.Pattern.compile("(\\d{2,5})x(\\d{2,5})").matcher(url);
                    if (mm.find()) {
                        return new int[]{Integer.parseInt(mm.group(1)), Integer.parseInt(mm.group(2))};
                    }
                }
            }
        }
        return new int[]{0, 0};
    }

    /** Rekursiv das groesste Array von tweet-aehnlichen Objekten finden. */
    private static JSONArray findTweetArray(Object node) {
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            // bevorzugte Namen
            for (String key : new String[]{"tweets", "timeline", "data", "statuses", "items"}) {
                JSONArray arr = obj.optJSONArray(key);
                if (arr != null && looksLikeTweetArray(arr)) {
                    return arr;
                }
            }
            JSONArray best = null;
            java.util.Iterator<?> it = obj.keys();
            while (it.hasNext()) {
                Object value = obj.opt((String) it.next());
                JSONArray candidate = findTweetArray(value);
                if (candidate != null && (best == null || candidate.length() > best.length())) {
                    best = candidate;
                }
            }
            return best;
        }
        if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            if (looksLikeTweetArray(arr)) {
                return arr;
            }
            JSONArray best = null;
            for (int i = 0; i < arr.length(); i++) {
                JSONArray candidate = findTweetArray(arr.opt(i));
                if (candidate != null && (best == null || candidate.length() > best.length())) {
                    best = candidate;
                }
            }
            return best;
        }
        return null;
    }

    private static boolean looksLikeTweetArray(JSONArray arr) {
        if (arr.length() == 0) {
            return false;
        }
        int score = 0;
        for (int i = 0; i < Math.min(arr.length(), 5); i++) {
            if (looksLikeTweet(arr.optJSONObject(i))) {
                score++;
            }
        }
        return score > 0;
    }

    private static boolean looksLikeTweet(Object o) {
        if (!(o instanceof JSONObject)) {
            return false;
        }
        JSONObject obj = (JSONObject) o;
        boolean hasId = obj.has("id") || obj.has("id_str");
        boolean hasText = obj.has("text") || obj.has("full_text");
        return hasId && hasText;
    }

    /** Rekursiv ein Array mit key "media" (entities/extended_entities) finden. */
    private static JSONArray findMediaArray(Object node) {
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            JSONObject extended = obj.optJSONObject("extended_entities");
            if (extended != null) {
                JSONArray media = extended.optJSONArray("media");
                if (media != null) {
                    return media;
                }
            }
            JSONObject entities = obj.optJSONObject("entities");
            if (entities != null) {
                JSONArray media = entities.optJSONArray("media");
                if (media != null) {
                    return media;
                }
            }
            java.util.Iterator<?> it = obj.keys();
            while (it.hasNext()) {
                JSONArray found = findMediaArray(obj.opt((String) it.next()));
                if (found != null) {
                    return found;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                JSONArray found = findMediaArray(arr.opt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Rekursiv den ersten nicht-leeren String zu key liefern. */
    private static String findString(Object node, String key) {
        Object value = findValue(node, key);
        return value instanceof String ? (String) value : "";
    }

    private static Object findValue(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            if (obj.has(key)) {
                return obj.opt(key);
            }
            java.util.Iterator<?> it = obj.keys();
            while (it.hasNext()) {
                Object found = findValue(obj.opt((String) it.next()), key);
                if (found != null) {
                    return found;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                Object found = findValue(arr.opt(i), key);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String stringOf(JSONObject obj, String key) {
        if (obj == null) {
            return "";
        }
        Object v = obj.opt(key);
        return v instanceof String ? (String) v : "";
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.isEmpty()) {
                return v;
            }
        }
        return "";
    }
}
