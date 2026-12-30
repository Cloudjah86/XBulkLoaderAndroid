package de.cloudjah86.xbulkloader.api;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.model.Quality;

/**
 * Hilfsfunktionen rund um die Medien-URLs von X.
 *
 * reine Funktionen, keine Android-/Netzwerk-Imports – desktop-testbar.
 */
public final class MediaUrls {

    private static final Pattern RESOLUTION = Pattern.compile("(\\d{2,5})x(\\d{2,5})");

    private MediaUrls() {
    }

    /**
     * Setzt in einer v2-Bild-URL den "name="-Parameter (Kleinstform des Bildes)
     * auf die gewuenschte Qualitaet.
     */
    public static String v2Image(String url, Quality quality) {
        if (url == null || url.isEmpty()) {
            return url;
        }
        String name = quality.v2Name;
        if (url.contains("name=")) {
            return url.replaceFirst("name=[^&]*", "name=" + name);
        }
        return url + (url.contains("?") ? "&" : "?") + "name=" + name;
    }

    /**
     * Setzt in einer v1.1-Bild-URL die Groessen-Suffix-Form ("...jpg:orig").
     */
    public static String v1Image(String url, Quality quality) {
        if (url == null || url.isEmpty()) {
            return url;
        }
        if (url.contains("name=")) {
            return url.replaceFirst("name=[^&]*", "name=" + quality.v2Name);
        }
        int q = url.indexOf('?');
        if (q >= 0) {
            return url + "&name=" + quality.v2Name;
        }
        return url + ":" + quality.v1Suffix;
    }

    /** Liefert die beste mp4-URL aus einer "variants"-Liste. */
    public static String bestVideoUrl(JSONArray variants, Quality quality, List<MediaItem.Variant> out) {
        List<MediaItem.Variant> mp4 = new ArrayList<MediaItem.Variant>();
        if (variants != null) {
            for (int i = 0; i < variants.length(); i++) {
                JSONObject v = variants.optJSONObject(i);
                if (v == null) {
                    continue;
                }
                String url = v.optString("url", "");
                String contentType = v.optString("content_type", "");
                if (url.isEmpty() || !"video/mp4".equals(contentType)) {
                    continue;
                }
                int[] res = resolutionOf(url);
                // v2 nutzt "bit_rate", v1.1 "bitrate"
                int bitRate = v.has("bit_rate") ? v.optInt("bit_rate", 0) : v.optInt("bitrate", 0);
                mp4.add(new MediaItem.Variant(url, bitRate, res[0], res[1]));
            }
        }
        if (mp4.isEmpty()) {
            return null;
        }
        Collections.sort(mp4, new Comparator<MediaItem.Variant>() {
            @Override
            public int compare(MediaItem.Variant a, MediaItem.Variant b) {
                return Integer.compare(b.bitRate, a.bitRate);
            }
        });
        if (out != null) {
            out.addAll(mp4);
        }
        if (quality == Quality.ORIGINAL || quality == Quality.ULTRA) {
            return mp4.get(0).url;
        }
        MediaItem.Variant best = null;
        MediaItem.Variant smallest = null;
        for (MediaItem.Variant v : mp4) {
            if (v.width <= quality.targetWidth && (best == null || v.bitRate > best.bitRate)) {
                best = v;
            }
            if (smallest == null || v.bitRate < smallest.bitRate) {
                smallest = v;
            }
        }
        MediaItem.Variant chosen = best != null ? best : smallest;
        return chosen != null ? chosen.url : mp4.get(0).url;
    }

    /** Benutzerdefinierte Thumbnail-URL fuer Videos (v2: preview_image_url). */
    public static String v2Thumb(String url, Quality quality) {
        return url == null ? null : v2Image(url, quality);
    }

    private static int[] resolutionOf(String url) {
        Matcher m = RESOLUTION.matcher(url);
        if (m.find()) {
            try {
                return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
            } catch (NumberFormatException ignored) {
                // fallen wir auf 0x0 zurueck
            }
        }
        return new int[]{0, 0};
    }
}
