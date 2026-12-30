package de.cloudjah86.xbulkloader.api.v1;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import de.cloudjah86.xbulkloader.api.MediaUrls;
import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;

/**
 * Parser fuer Antworten der X API v1.1 (statuses/user_timeline, users/show).
 *
 * Nur org.json + java.util – desktop-testbar.
 */
public final class V1Parser {

    private V1Parser() {
    }

    /** users/show.json (ein JSONObject) */
    public static XUser parseUser(String json) throws JSONException {
        JSONObject u = new JSONObject(json);
        long followers = u.optInt("followers_count", 0);
        return new XUser(
                u.optString("id_str", String.valueOf(u.optLong("id", 0L))),
                u.optString("screen_name", ""),
                u.optString("name", ""),
                u.optString("profile_image_url_https", ""),
                followers);
    }

    /**
     * statuses/user_timeline.json – Array von Status.
     * Retweets werden ueber retweeted_status aufgeloest, damit ihre Medien
     * mitgeladen werden.
     */
    public static List<MediaItem> parseTimeline(String json, Quality quality) throws JSONException {
        List<MediaItem> result = new ArrayList<MediaItem>();
        Set<String> seen = new HashSet<String>();

        JSONArray statuses = new JSONArray(json);
        for (int i = 0; i < statuses.length(); i++) {
            JSONObject status = statuses.optJSONObject(i);
            if (status == null) {
                continue;
            }
            JSONObject effective = status;
            if (status.optJSONObject("retweeted_status") != null) {
                effective = status.optJSONObject("retweeted_status");
            }
            JSONObject user = effective.optJSONObject("user");
            String screenName = user != null ? user.optString("screen_name", "") : "";
            String tweetId = effective.optString("id_str",
                    String.valueOf(effective.optLong("id", 0L)));
            String createdAt = effective.optString("created_at", "");

            JSONArray media = mediaArray(effective);
            if (media == null) {
                continue;
            }
            for (int j = 0; j < media.length(); j++) {
                JSONObject m = media.optJSONObject(j);
                if (m == null) {
                    continue;
                }
                String key = m.optString("id_str", "");
                if (key.isEmpty()) {
                    key = String.valueOf(m.optLong("id", 0L));
                }
                if (seen.contains(key)) {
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

    /**
     * Kleinste Status-ID einer Timeline-Antwort (Basis fuer max_id-Paging: max_id = minId - 1).
     * Liefert null bei leerer Liste.
     */
    public static String lowestId(String json) throws JSONException {
        JSONArray statuses = new JSONArray(json);
        java.math.BigInteger min = null;
        for (int i = 0; i < statuses.length(); i++) {
            JSONObject status = statuses.optJSONObject(i);
            if (status == null) {
                continue;
            }
            String id = status.optString("id_str", "");
            if (id.isEmpty()) {
                continue;
            }
            java.math.BigInteger v = new java.math.BigInteger(id);
            if (min == null || v.compareTo(min) < 0) {
                min = v;
            }
        }
        return min == null ? null : min.toString();
    }

    /** Erste Fehlermeldung aus einer v1.1-Fehlerantwort. */
    public static String errorMessage(String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray errors = root.optJSONArray("errors");
            if (errors != null && errors.length() > 0) {
                JSONObject e = errors.optJSONObject(0);
                if (e != null) {
                    String msg = e.optString("message", "");
                    if (!msg.isEmpty()) {
                        return msg + " (Code " + e.optInt("code", 0) + ")";
                    }
                }
            }
        } catch (Exception ignored) {
            // kein JSON
        }
        return null;
    }

    // -------------------------------------------------------------------

    private static JSONArray mediaArray(JSONObject status) {
        JSONObject extended = status.optJSONObject("extended_entities");
        if (extended != null) {
            JSONArray media = extended.optJSONArray("media");
            if (media != null) {
                return media;
            }
        }
        JSONObject entities = status.optJSONObject("entities");
        if (entities != null) {
            return entities.optJSONArray("media");
        }
        return null;
    }

    private static MediaItem toItem(JSONObject m, String key, String tweetId,
                                    String screenName, String createdAt, Quality quality) {
        String type = m.optString("type", "");
        String mediaUrl = m.optString("media_url_https", "");
        if (mediaUrl.isEmpty()) {
            mediaUrl = m.optString("media_url", "");
        }
        if (mediaUrl.isEmpty()) {
            return null;
        }

        int[] size = sizeOf(m);
        MediaItem.Builder b = MediaItem.builder()
                .mediaKey(key)
                .tweetId(tweetId)
                .tweetUrl("https://x.com/" + screenName + "/status/" + tweetId)
                .createdAtText(createdAt)
                .createdAtMs(parseV1Date(createdAt))
                .width(size[0])
                .height(size[1]);

        if ("photo".equals(type)) {
            b.type(MediaItem.Type.PHOTO)
             .url(MediaUrls.v1Image(mediaUrl, quality))
             .thumbUrl(MediaUrls.v1Image(mediaUrl, Quality.SMALL));
            return b.build();
        }

        if ("video".equals(type) || "animated_gif".equals(type)) {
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
        return null;
    }

    private static int[] sizeOf(JSONObject m) {
        JSONObject sizes = m.optJSONObject("sizes");
        if (sizes != null) {
            JSONObject large = sizes.optJSONObject("large");
            if (large != null) {
                return new int[]{large.optInt("w", 0), large.optInt("h", 0)};
            }
            JSONObject small = sizes.optJSONObject("small");
            if (small != null) {
                return new int[]{small.optInt("w", 0), small.optInt("h", 0)};
            }
        }
        return new int[]{0, 0};
    }

    /** "Mon Jan 01 12:00:00 +0000 2024" -> Millisekunden (0 bei Fehler). */
    static long parseV1Date(String text) {
        if (text == null || text.isEmpty()) {
            return 0L;
        }
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("EEE MMM dd HH:mm:ss Z yyyy", Locale.US);
            fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = fmt.parse(text);
            return d != null ? d.getTime() : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }
}
