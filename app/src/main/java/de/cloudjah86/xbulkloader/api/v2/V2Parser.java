package de.cloudjah86.xbulkloader.api.v2;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.cloudjah86.xbulkloader.api.MediaUrls;
import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;

/**
 * Parser fuer Antworten der X API v2.
 *
 * Nur org.json + java.util – laeuft auch auf dem Desktop (Tests).
 */
public final class V2Parser {

    private V2Parser() {
    }

    /** GET /2/users/by/username/:name */
    public static XUser parseUser(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            return null;
        }
        long followers = 0;
        JSONObject metrics = data.optJSONObject("public_metrics");
        if (metrics != null) {
            followers = metrics.optLong("followers_count", 0L);
        }
        return new XUser(
                data.optString("id", ""),
                data.optString("username", ""),
                data.optString("name", ""),
                data.optString("profile_image_url", ""),
                followers);
    }

    /**
     * GET /2/users/:id/tweets mit expansions=attachments.media_keys,referenced_tweets.id
     * und includes.media / includes.tweets.
     */
    public static List<MediaItem> parseTimeline(String json, String username, Quality quality) throws JSONException {
        List<MediaItem> result = new ArrayList<MediaItem>();
        Set<String> seen = new HashSet<String>();

        JSONObject root = new JSONObject(json);
        JSONArray data = root.optJSONArray("data");
        if (data == null) {
            return result;
        }
        JSONObject includes = root.optJSONObject("includes");

        Map<String, JSONObject> mediaByKey = new HashMap<String, JSONObject>();
        if (includes != null) {
            JSONArray media = includes.optJSONArray("media");
            if (media != null) {
                for (int i = 0; i < media.length(); i++) {
                    JSONObject m = media.optJSONObject(i);
                    if (m != null) {
                        mediaByKey.put(m.optString("media_key", ""), m);
                    }
                }
            }
        }

        Map<String, JSONObject> tweetById = new HashMap<String, JSONObject>();
        if (includes != null) {
            JSONArray tweets = includes.optJSONArray("tweets");
            if (tweets != null) {
                for (int i = 0; i < tweets.length(); i++) {
                    JSONObject t = tweets.optJSONObject(i);
                    if (t != null) {
                        tweetById.put(t.optString("id", ""), t);
                    }
                }
            }
        }

        for (int i = 0; i < data.length(); i++) {
            JSONObject tweet = data.optJSONObject(i);
            if (tweet == null) {
                continue;
            }
            JSONObject owner = tweet;
            List<String> keys = mediaKeysOf(tweet);

            // Retweet: Medien stehen im referenzierten (Original-)Tweet
            if (keys.isEmpty()) {
                JSONArray refs = tweet.optJSONArray("referenced_tweets");
                if (refs != null) {
                    for (int r = 0; r < refs.length(); r++) {
                        JSONObject ref = refs.optJSONObject(r);
                        if (ref == null || !"retweeted".equals(ref.optString("type", ""))) {
                            continue;
                        }
                        JSONObject original = tweetById.get(ref.optString("id", ""));
                        if (original != null) {
                            keys = mediaKeysOf(original);
                            owner = original;
                            break;
                        }
                    }
                }
            }

            String tweetId = owner.optString("id", tweet.optString("id", ""));
            String createdAt = owner.optString("created_at", tweet.optString("created_at", ""));

            for (String key : keys) {
                JSONObject m = mediaByKey.get(key);
                if (m == null || seen.contains(key)) {
                    continue;
                }
                seen.add(key);
                MediaItem item = toItem(m, key, tweetId, username, createdAt, quality);
                if (item != null) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    public static String nextToken(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONObject meta = root.optJSONObject("meta");
        if (meta == null) {
            return null;
        }
        String token = meta.optString("next_token", "");
        return token.isEmpty() ? null : token;
    }

    /** Erste Fehlermeldung aus "errors", oder null. */
    public static String errorMessage(String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray errors = root.optJSONArray("errors");
            if (errors != null && errors.length() > 0) {
                JSONObject e = errors.optJSONObject(0);
                if (e != null) {
                    String detail = e.optString("detail", "");
                    if (!detail.isEmpty()) {
                        return detail;
                    }
                    return e.optString("title", "Unbekannter API-Fehler");
                }
            }
        } catch (Exception ignored) {
            // kein JSON -> kein API-Fehlertext
        }
        return null;
    }

    // -------------------------------------------------------------------

    private static List<String> mediaKeysOf(JSONObject tweet) {
        List<String> keys = new ArrayList<String>();
        JSONObject attachments = tweet.optJSONObject("attachments");
        if (attachments == null) {
            return keys;
        }
        JSONArray mediaKeys = attachments.optJSONArray("media_keys");
        if (mediaKeys == null) {
            return keys;
        }
        for (int i = 0; i < mediaKeys.length(); i++) {
            String key = mediaKeys.optString(i, "");
            if (!key.isEmpty()) {
                keys.add(key);
            }
        }
        return keys;
    }

    private static MediaItem toItem(JSONObject m, String mediaKey, String tweetId,
                                    String username, String createdAt, Quality quality) {
        String type = m.optString("type", "");
        MediaItem.Builder b = MediaItem.builder()
                .mediaKey(mediaKey)
                .tweetId(tweetId)
                .tweetUrl("https://x.com/" + username + "/status/" + tweetId)
                .createdAtText(createdAt)
                .createdAtMs(parseIso(createdAt))
                .width(m.optInt("width", 0))
                .height(m.optInt("height", 0));

        if ("photo".equals(type)) {
            String url = m.optString("url", "");
            if (url.isEmpty()) {
                return null;
            }
            b.type(MediaItem.Type.PHOTO)
             .url(MediaUrls.v2Image(url, quality))
             .thumbUrl(MediaUrls.v2Image(url, Quality.SMALL));
            return b.build();
        }

        if ("video".equals(type) || "animated_gif".equals(type)) {
            List<MediaItem.Variant> variants = new ArrayList<MediaItem.Variant>();
            String best = MediaUrls.bestVideoUrl(m.optJSONArray("variants"), quality, variants);
            String preview = m.optString("preview_image_url", "");
            if (best == null) {
                // ohne mp4-Variante nur das Vorschaubild
                if (preview.isEmpty()) {
                    return null;
                }
                b.type(MediaItem.Type.PHOTO)
                 .url(MediaUrls.v2Image(preview, quality))
                 .thumbUrl(MediaUrls.v2Image(preview, Quality.SMALL));
                return b.build();
            }
            b.type("animated_gif".equals(type) ? MediaItem.Type.GIF : MediaItem.Type.VIDEO)
             .url(best)
             .thumbUrl(preview.isEmpty() ? null : MediaUrls.v2Thumb(preview, Quality.SMALL))
             .durationMs(m.optLong("duration_ms", 0L));
            for (MediaItem.Variant v : variants) {
                b.addVariant(v);
            }
            return b.build();
        }
        return null;
    }

    /** "2024-01-01T12:00:00.000Z" -> Millisekunden (0 bei Fehler). */
    static long parseIso(String iso) {
        if (iso == null || iso.isEmpty()) {
            return 0L;
        }
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'"};
        for (String p : patterns) {
            try {
                SimpleDateFormat fmt = new SimpleDateFormat(p, Locale.US);
                fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                Date d = fmt.parse(iso);
                if (d != null) {
                    return d.getTime();
                }
            } catch (Exception ignored) {
                // naechster Versuch
            }
        }
        return 0L;
    }
}
