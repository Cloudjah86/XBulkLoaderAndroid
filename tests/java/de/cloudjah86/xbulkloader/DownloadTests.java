package de.cloudjah86.xbulkloader;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import de.cloudjah86.xbulkloader.api.Credentials;
import de.cloudjah86.xbulkloader.api.Mode;
import de.cloudjah86.xbulkloader.api.TimelinePage;
import de.cloudjah86.xbulkloader.api.XAccess;
import de.cloudjah86.xbulkloader.download.DownloadJob;
import de.cloudjah86.xbulkloader.download.FileNamer;
import de.cloudjah86.xbulkloader.model.XUser;
import de.cloudjah86.xbulkloader.download.MediaDownloader;
import de.cloudjah86.xbulkloader.model.MediaItem;

import static de.cloudjah86.xbulkloader.TestSupport.assertEquals;
import static de.cloudjah86.xbulkloader.TestSupport.assertTrue;

/** Dateinamen und Download-Logik (ohne Android). */
public final class DownloadTests {

    private DownloadTests() {
    }

    private static final long FEB_29_2024_MS = 1709251200000L; // 2024-03-01T00:00:00Z

    private static MediaItem photo(String key, String url) {
        return MediaItem.builder().mediaKey(key).tweetId("1001").url(url).type(MediaItem.Type.PHOTO)
                .createdAtMs(FEB_29_2024_MS + 10 * 3600_000L).build();
    }

    private static MediaItem video(String key, String url) {
        return MediaItem.builder().mediaKey(key).tweetId("1002").url(url).type(MediaItem.Type.VIDEO)
                .createdAtMs(FEB_29_2024_MS).build();
    }

    public static void fileNameContainsUserDateTweetAndKey() {
        MediaItem p = photo("2001", "https://pbs.twimg.com/media/AAA?format=jpg&name=orig");
        assertEquals("testuser_20240301_1001_2001.jpg", FileNamer.name("testuser", p), "Foto-Name");
    }

    public static void fileNameExtensions() {
        assertEquals("png", FileNamer.extensionOf(photo("1", "https://pbs.twimg.com/media/DDD.png:orig")), "png mit Suffix");
        assertEquals("jpg", FileNamer.extensionOf(photo("1", "https://pbs.twimg.com/media/DDD.jpeg:large")), "jpeg -> jpg");
        assertEquals("png", FileNamer.extensionOf(photo("1", "https://pbs.twimg.com/media/DDD?format=png&name=orig")),
                "format=png");
        assertEquals("mp4", FileNamer.extensionOf(video("2", "https://video.twimg.com/x/1280x720/a.mp4")), "Video");
    }

    public static void fileNameWithoutDateOrIds() {
        MediaItem m = MediaItem.builder().url("https://pbs.twimg.com/media/Q.jpg").build();
        assertEquals("u_00000000_x_m.jpg", FileNamer.name("u", m), "Fallbacks");
    }

    public static void mimeTypes() {
        assertEquals("video/mp4", FileNamer.mimeTypeOf("a.mp4"), "mp4");
        assertEquals("image/png", FileNamer.mimeTypeOf("a.png"), "png");
        assertEquals("image/jpeg", FileNamer.mimeTypeOf("a.jpg"), "jpg");
    }

    public static void downloaderSkipsExistingRetriesAndCleansUpFailures() throws Exception {
        String okUrl = "https://pbs.twimg.com/media/OK.jpg:orig";
        String skipUrl = "https://pbs.twimg.com/media/SKIP.jpg:orig";
        String flakyUrl = "https://pbs.twimg.com/media/FLAKY.jpg:orig";
        String brokenUrl = "https://pbs.twimg.com/media/BROKEN.jpg:orig";

        FakeHttp http = new FakeHttp();
        http.binaries.put(okUrl, "ok".getBytes(StandardCharsets.UTF_8));
        http.binaries.put(flakyUrl, "flaky".getBytes(StandardCharsets.UTF_8));
        http.failuresLeft.put(flakyUrl, 2); // zwei Fehler, dritter Versuch klappt
        http.failuresLeft.put(brokenUrl, 99); // immer kaputt

        List<MediaItem> items = new ArrayList<MediaItem>(Arrays.asList(
                photo("1", okUrl),
                photo("2", skipUrl),
                photo("3", flakyUrl),
                photo("4", brokenUrl)));

        FakeHttp.MemorySink sink = new FakeHttp.MemorySink();
        // Datei fuer Element 2 existiert bereits
        sink.files.put(FileNamer.name("testuser", items.get(1)), new java.io.ByteArrayOutputStream());

        MediaDownloader.Summary s = new MediaDownloader(http, 3, 0L)
                .run("testuser", items, sink, null, new AtomicBoolean(false));

        assertEquals(2, s.downloaded, "ok + flaky");
        assertEquals(1, s.skipped, "bereits vorhanden");
        assertEquals(1, s.failed, "broken");
        assertEquals(false, s.cancelled, "kein Abbruch");
        assertTrue(sink.files.containsKey(FileNamer.name("testuser", items.get(0))), "ok-Datei");
        assertTrue(sink.files.containsKey(FileNamer.name("testuser", items.get(2))), "flaky-Datei");
        assertTrue(!sink.files.containsKey(FileNamer.name("testuser", items.get(3))),
                "kaputte Teildatei wurde entfernt");
        assertEquals("image/jpeg", sink.mimes.get(FileNamer.name("testuser", items.get(0))), "MIME");
        assertEquals("ok", new String(sink.files.get(FileNamer.name("testuser", items.get(0))).toByteArray(),
                StandardCharsets.UTF_8), "Inhalt");
    }

    public static void downloaderHonoursCancellation() {
        FakeHttp http = new FakeHttp();
        http.binaries.put("https://pbs.twimg.com/media/A.jpg:orig", new byte[]{1});
        FakeHttp.MemorySink sink = new FakeHttp.MemorySink();
        AtomicBoolean cancel = new AtomicBoolean(true);
        MediaDownloader.Summary s = new MediaDownloader(http, 3, 0L).run("u",
                Arrays.asList(photo("1", "https://pbs.twimg.com/media/A.jpg:orig")), sink, null, cancel);
        assertTrue(s.cancelled, "abgebrochen");
        assertEquals(0, s.downloaded, "nichts geladen");
        assertTrue(sink.files.isEmpty(), "keine Dateien");
    }

    public static void downloaderReportsProgress() {
        FakeHttp http = new FakeHttp();
        http.binaries.put("https://pbs.twimg.com/media/A.jpg:orig", new byte[]{1});
        final List<String> events = new ArrayList<String>();
        MediaDownloader.Listener l = new MediaDownloader.Listener() {
            @Override
            public void onStart(int index, int total, String fileName) {
                events.add("start " + index + "/" + total);
            }

            @Override
            public void onDone(int index, int total, String fileName, String outcome) {
                events.add("done " + outcome);
            }
        };
        new MediaDownloader(http, 1, 0L).run("u",
                Arrays.asList(photo("1", "https://pbs.twimg.com/media/A.jpg:orig")),
                new FakeHttp.MemorySink(), l, null);
        assertEquals("[start 1/1, done ok]", events.toString(), "Ereignisse");
    }

    /** Zwei Seiten, dasselbe Medium auf beiden Seiten -> nur einmal laden. */
    public static void jobCollectsAllPagesAndDeduplicates() throws Exception {
        final MediaItem a = photo("1", "https://pbs.twimg.com/media/A.jpg:orig");
        final MediaItem b = photo("2", "https://pbs.twimg.com/media/B.jpg:orig");
        final MediaItem aAgain = photo("1", "https://pbs.twimg.com/media/A.jpg:orig");
        XAccess access = new XAccess() {
            @Override
            public String displayName() {
                return "fake";
            }

            @Override
            public XUser lookupUser(String screenName) {
                return new XUser("1", screenName, "", "", 0L);
            }

            @Override
            public TimelinePage fetchPage(XUser user, String cursor) {
                if (cursor == null) {
                    return new TimelinePage(new ArrayList<MediaItem>(Arrays.asList(a, b)), "c2");
                }
                assertEquals("c2", cursor, "Cursor der zweiten Seite");
                return new TimelinePage(new ArrayList<MediaItem>(Arrays.asList(aAgain)), null);
            }
        };
        FakeHttp http = new FakeHttp();
        http.binaries.put(a.url, new byte[]{1});
        http.binaries.put(b.url, new byte[]{2});
        FakeHttp.MemorySink sink = new FakeHttp.MemorySink();
        DownloadJob.Result r = DownloadJob.run(access, "testuser", sink,
                new MediaDownloader(http, 1, 0L), null, null, new AtomicBoolean(false));
        assertEquals(2, r.found, "zwei eindeutige Medien");
        assertEquals(2, r.summary.downloaded, "beide geladen");
        assertEquals(2, sink.files.size(), "keine Dubletten");
    }

    public static void credentialsReportMissingFields() {
        Credentials none = new Credentials("", "", "", "", "");
        assertEquals("Bearer-Token fehlt", none.missingFor(Mode.BEARER), "Bearer");
        assertTrue(none.missingFor(Mode.OAUTH1) != null, "OAuth unvollstaendig");
        assertEquals(null, none.missingFor(Mode.SYNDICATION), "Syndication braucht nichts");
        Credentials full = new Credentials(" t ", "k", "s", "a", "b");
        assertEquals(null, full.missingFor(Mode.OAUTH1), "OAuth vollstaendig");
        assertEquals("t", full.bearerToken, "getrimmt");
    }
}
