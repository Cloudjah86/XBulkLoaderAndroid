package de.cloudjah86.xbulkloader.download;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import de.cloudjah86.xbulkloader.api.TimelinePage;
import de.cloudjah86.xbulkloader.api.XAccess;
import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.model.XUser;

/**
 * Kompletter Ablauf: Benutzer aufloesen, alle Seiten einsammeln,
 * dann alle Medien laden. Ohne Android-Abhaengigkeiten.
 */
public final class DownloadJob {

    /** Obergrenze fuer Seiten, schuetzt vor endlosen Paginierungen. */
    public static final int MAX_PAGES = 500;

    /** Fortschritt der Sammelphase. */
    public interface Phase {
        void onPhase(String text);
    }

    public static final class Result {
        public final String username;
        public final int found;
        public final MediaDownloader.Summary summary;

        Result(String username, int found, MediaDownloader.Summary summary) {
            this.username = username;
            this.found = found;
            this.summary = summary;
        }
    }

    private DownloadJob() {
    }

    public static Result run(XAccess access, String screenName, MediaSink sink,
                             MediaDownloader downloader, Phase phase,
                             MediaDownloader.Listener listener, AtomicBoolean cancel)
            throws IOException {
        XUser user = access.lookupUser(screenName);
        String username = user.username.isEmpty() ? screenName : user.username;

        // Schluessel = Dateiname, damit doppelte Medien nur einmal geladen werden
        Map<String, MediaItem> unique = new LinkedHashMap<String, MediaItem>();
        String cursor = null;
        int pages = 0;
        do {
            if (cancel != null && cancel.get()) {
                break;
            }
            TimelinePage page = access.fetchPage(user, cursor);
            pages++;
            for (MediaItem item : page.items) {
                unique.put(FileNamer.name(username, item), item);
            }
            if (phase != null) {
                phase.onPhase("Seite " + pages + ": " + unique.size() + " Medien gefunden");
            }
            cursor = page.nextCursor;
            if (page.items.isEmpty()) {
                break;
            }
        } while (cursor != null && pages < MAX_PAGES);

        MediaDownloader.Summary summary = downloader.run(username,
                new ArrayList<MediaItem>(unique.values()), sink, listener, cancel);
        return new Result(username, unique.size(), summary);
    }
}
