package de.cloudjah86.xbulkloader.download;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.net.HttpFetcher;

/**
 * Laedt eine Liste von Medien in ein {@link MediaSink}.
 *
 * - bereits vorhandene Dateien werden uebersprungen (Dedup ueber FileNamer)
 * - Fehler werden mit Wartezeit mehrfach wiederholt
 * - Abbruch ueber AtomicBoolean moeglich
 */
public final class MediaDownloader {

    public interface Listener {
        /** Wird vor jedem Element aufgerufen. index beginnt bei 1. */
        void onStart(int index, int total, String fileName);

        /** Wird nach jedem Element aufgerufen (Ergebnis: "ok", "skip" oder Fehlertext). */
        void onDone(int index, int total, String fileName, String outcome);
    }

    public static final class Summary {
        public int downloaded;
        public int skipped;
        public int failed;
        public boolean cancelled;

        @Override
        public String toString() {
            return downloaded + " geladen, " + skipped + " uebersprungen, " + failed
                    + " fehlgeschlagen" + (cancelled ? " (abgebrochen)" : "");
        }
    }

    private final HttpFetcher http;
    private final int maxAttempts;
    private final long backoffMs;

    public MediaDownloader(HttpFetcher http) {
        this(http, 3, 2_000L);
    }

    public MediaDownloader(HttpFetcher http, int maxAttempts, long backoffMs) {
        this.http = http;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.backoffMs = backoffMs;
    }

    public Summary run(String username, List<MediaItem> items, MediaSink sink,
                       Listener listener, AtomicBoolean cancel) {
        Summary s = new Summary();
        int total = items.size();
        int index = 0;
        for (MediaItem item : items) {
            index++;
            if (cancel != null && cancel.get()) {
                s.cancelled = true;
                break;
            }
            String name = FileNamer.name(username, item);
            if (listener != null) {
                listener.onStart(index, total, name);
            }
            String outcome;
            try {
                if (sink.exists(name)) {
                    s.skipped++;
                    outcome = "skip";
                } else {
                    fetchWithRetry(item.url, name, sink, cancel);
                    s.downloaded++;
                    outcome = "ok";
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                s.cancelled = true;
                break;
            } catch (IOException e) {
                s.failed++;
                outcome = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            if (listener != null) {
                listener.onDone(index, total, name, outcome);
            }
        }
        return s;
    }

    private void fetchWithRetry(String url, String name, MediaSink sink, AtomicBoolean cancel)
            throws IOException, InterruptedException {
        IOException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (cancel != null && cancel.get()) {
                throw new InterruptedException("abgebrochen");
            }
            OutputStream out = null;
            try {
                out = sink.create(name, FileNamer.mimeTypeOf(name));
                http.download(url, out);
                out.close();
                out = null;
                return;
            } catch (IOException e) {
                last = e;
                if (out != null) {
                    try {
                        out.close();
                    } catch (IOException ignored) {
                        // Datei wird ohnehin verworfen
                    }
                }
                sink.delete(name);
                if (attempt < maxAttempts && backoffMs > 0) {
                    Thread.sleep(backoffMs * attempt);
                }
            }
        }
        throw last != null ? last : new IOException("Download fehlgeschlagen");
    }
}
