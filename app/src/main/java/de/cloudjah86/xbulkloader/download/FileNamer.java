package de.cloudjah86.xbulkloader.download;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import de.cloudjah86.xbulkloader.model.MediaItem;

/**
 * Erzeugt eindeutige, sortierbare Dateinamen:
 * {@code <user>_<yyyymmdd>_<tweetId>_<mediaKey>.<ext>}
 * Die Kombination aus Tweet-ID und Medien-Key macht Dateien eindeutig,
 * daher dienen die Namen auch als Duplikat-Schluessel.
 */
public final class FileNamer {

    private FileNamer() {
    }

    public static String name(String username, MediaItem item) {
        String date = dateOf(item.createdAtMs);
        String tweet = item.tweetId.isEmpty() ? "x" : item.tweetId;
        String key = item.mediaKey.isEmpty() ? "m" : item.mediaKey;
        return safe(username) + "_" + date + "_" + safe(tweet) + "_" + safe(key) + "." + extensionOf(item);
    }

    /** Dateiendung aus Medientyp bzw. URL ableiten. */
    public static String extensionOf(MediaItem item) {
        if (item.isVideoLike()) {
            return "mp4";
        }
        String url = item.url == null ? "" : item.url;
        int q = url.indexOf('?');
        String path = q >= 0 ? url.substring(0, q) : url;
        String last = path.substring(path.lastIndexOf('/') + 1);
        int colon = last.indexOf(':');
        if (colon >= 0) {
            last = last.substring(0, colon);
        }
        int dot = last.lastIndexOf('.');
        if (dot >= 0) {
            String ext = last.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png")
                    || ext.equals("webp") || ext.equals("gif")) {
                return ext.equals("jpeg") ? "jpg" : ext;
            }
        }
        // Syndication/v2 liefern das Format evtl. als format=-Parameter
        if (url.contains("format=png")) {
            return "png";
        }
        if (url.contains("format=webp")) {
            return "webp";
        }
        return "jpg";
    }

    /** MIME-Typ passend zur Endung. */
    public static String mimeTypeOf(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".mp4")) {
            return "video/mp4";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        return "image/jpeg";
    }

    static String dateOf(long ms) {
        if (ms <= 0) {
            return "00000000";
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date(ms));
    }

    /** Nur Zeichen, die in Dateinamen unproblematisch sind. */
    static String safe(String s) {
        return s.replaceAll("[^A-Za-z0-9_-]", "_");
    }
}
