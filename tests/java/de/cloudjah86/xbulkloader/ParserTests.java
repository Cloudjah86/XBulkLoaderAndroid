package de.cloudjah86.xbulkloader;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.cloudjah86.xbulkloader.api.MediaUrls;
import de.cloudjah86.xbulkloader.api.OAuth1a;
import de.cloudjah86.xbulkloader.api.syndication.SynParser;
import de.cloudjah86.xbulkloader.api.v1.V1Parser;
import de.cloudjah86.xbulkloader.api.v2.V2Parser;
import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;

import static de.cloudjah86.xbulkloader.TestSupport.assertEquals;
import static de.cloudjah86.xbulkloader.TestSupport.assertTrue;
import static de.cloudjah86.xbulkloader.TestSupport.fixture;

/** Alle Testfaelle. Jede public static void test*()-Methode wird vom Runner ausgefuehrt. */
public final class ParserTests {

    private ParserTests() {
    }

    // ---------------------------------------------------------------- Quality / URLs

    public static void qualityFromOrdinalFallsBackToOriginal() {
        assertEquals(Quality.ORIGINAL, Quality.fromOrdinalSafe(-1), "negativ");
        assertEquals(Quality.ORIGINAL, Quality.fromOrdinalSafe(99), "zu gross");
        assertEquals(Quality.SMALL, Quality.fromOrdinalSafe(4), "letzter Wert");
    }

    public static void v2ImageReplacesNameParameter() {
        String url = "https://pbs.twimg.com/media/AAA?format=jpg&name=small";
        assertEquals("https://pbs.twimg.com/media/AAA?format=jpg&name=orig",
                MediaUrls.v2Image(url, Quality.ORIGINAL), "orig");
        assertEquals("https://pbs.twimg.com/media/AAA?format=jpg&name=medium",
                MediaUrls.v2Image(url, Quality.MEDIUM), "medium");
    }

    public static void v2ImageAddsNameWhenMissing() {
        assertEquals("https://pbs.twimg.com/media/X.jpg?name=large",
                MediaUrls.v2Image("https://pbs.twimg.com/media/X.jpg", Quality.LARGE), "ohne Query");
        assertEquals("https://pbs.twimg.com/media/X?format=png&name=large",
                MediaUrls.v2Image("https://pbs.twimg.com/media/X?format=png", Quality.LARGE), "mit Query");
    }

    public static void v1ImageUsesSuffixForPlainUrls() {
        assertEquals("https://pbs.twimg.com/media/AAA.jpg:orig",
                MediaUrls.v1Image("https://pbs.twimg.com/media/AAA.jpg", Quality.ORIGINAL), "orig");
        assertEquals("https://pbs.twimg.com/media/AAA.png:large",
                MediaUrls.v1Image("https://pbs.twimg.com/media/AAA.png", Quality.LARGE), "large");
    }

    public static void bestVideoPicksHighestBitrateWithinTarget() {
        // Variante mit 640 px Breite fuer MEDIUM (Ziel 640) und 1280 px fuer ORIGINAL
        String json = "[{\"content_type\":\"video/mp4\",\"bit_rate\":2000000,"
                + "\"url\":\"https://v/vid/1280x720/a.mp4\"},"
                + "{\"content_type\":\"video/mp4\",\"bit_rate\":900000,"
                + "\"url\":\"https://v/vid/640x360/b.mp4\"},"
                + "{\"content_type\":\"video/mp4\",\"bit_rate\":300000,"
                + "\"url\":\"https://v/vid/320x180/c.mp4\"}]";
        org.json.JSONArray arr = new org.json.JSONArray(json);
        assertEquals("https://v/vid/1280x720/a.mp4",
                MediaUrls.bestVideoUrl(arr, Quality.ORIGINAL, null), "ORIGINAL");
        assertEquals("https://v/vid/640x360/b.mp4",
                MediaUrls.bestVideoUrl(arr, Quality.MEDIUM, null), "MEDIUM");
        assertEquals("https://v/vid/320x180/c.mp4",
                MediaUrls.bestVideoUrl(arr, Quality.SMALL, null), "SMALL");
    }

    public static void bestVideoIgnoresStreamsAndAcceptsV1BitrateKey() {
        String json = "[{\"content_type\":\"application/x-mpegURL\",\"url\":\"https://v/pl.m3u8\"},"
                + "{\"content_type\":\"video/mp4\",\"bitrate\":500000,\"url\":\"https://v/vid/640x360/x.mp4\"}]";
        List<MediaItem.Variant> out = new java.util.ArrayList<MediaItem.Variant>();
        String best = MediaUrls.bestVideoUrl(new org.json.JSONArray(json), Quality.ORIGINAL, out);
        assertEquals("https://v/vid/640x360/x.mp4", best, "m3u8 muss ignoriert werden");
        assertEquals(1, out.size(), "nur mp4-Varianten");
        assertEquals(500000, out.get(0).bitRate, "bitrate-Schluessel (v1.1)");
    }

    public static void bestVideoReturnsNullWithoutMp4() {
        assertEquals(null, MediaUrls.bestVideoUrl(new org.json.JSONArray("[]"), Quality.ORIGINAL, null),
                "leer");
        assertEquals(null, MediaUrls.bestVideoUrl(null, Quality.ORIGINAL, null), "null");
    }

    // ---------------------------------------------------------------- v2

    public static void v2TimelineExtractsAllMedia() {
        List<MediaItem> items = V2Parser.parseTimeline(fixture("fixture_v2.json"), "testuser",
                Quality.ORIGINAL);
        Map<String, MediaItem> byKey = byKey(items);
        assertEquals(4, items.size(), "Anzahl Medien");
        assertTrue(byKey.containsKey("3_2001"), "Foto");
        assertTrue(byKey.containsKey("3_2002"), "Video");
        assertTrue(byKey.containsKey("3_2003"), "GIF");
        assertTrue(byKey.containsKey("3_2004"), "Medium aus Retweet-Original");
    }

    public static void v2TypesAndUrls() {
        Map<String, MediaItem> byKey = byKey(V2Parser.parseTimeline(fixture("fixture_v2.json"),
                "testuser", Quality.ORIGINAL));
        MediaItem photo = byKey.get("3_2001");
        assertEquals(MediaItem.Type.PHOTO, photo.type, "Foto-Typ");
        assertEquals("https://pbs.twimg.com/media/AAA?format=jpg&name=orig", photo.url, "Foto-URL");
        assertEquals("1001", photo.tweetId, "tweetId");
        assertEquals("https://x.com/testuser/status/1001", photo.tweetUrl, "tweetUrl");
        assertTrue(photo.createdAtMs > 0, "Datum geparst");

        MediaItem video = byKey.get("3_2002");
        assertEquals(MediaItem.Type.VIDEO, video.type, "Video-Typ");
        assertEquals("https://video.twimg.com/ext_tw_video/2002/pu/vid/1280x720/ccc.mp4", video.url,
                "beste mp4-Variante");
        assertEquals(3, video.variants.size(), "3 mp4-Varianten (720p/360p/180p), m3u8 ausgeschlossen");
        assertEquals(15000L, video.durationMs, "Dauer");

        assertEquals(MediaItem.Type.GIF, byKey.get("3_2003").type, "GIF-Typ");
    }

    public static void v2RetweetResolvesOriginalTweet() {
        Map<String, MediaItem> byKey = byKey(V2Parser.parseTimeline(fixture("fixture_v2.json"),
                "testuser", Quality.ORIGINAL));
        MediaItem rt = byKey.get("3_2004");
        assertEquals("9001", rt.tweetId, "Original-Tweet-ID");
    }

    public static void v2TimelineHasNoDuplicatesAndSkipsTextOnly() {
        List<MediaItem> items = V2Parser.parseTimeline(fixture("fixture_v2.json"), "testuser",
                Quality.ORIGINAL);
        assertEquals(items.size(), byKey(items).size(), "keine Duplikate");
    }

    public static void v2NextTokenAndUser() {
        assertEquals("b26v89c19zqg8o3fp", V2Parser.nextToken(fixture("fixture_v2.json")), "next_token");
        XUser u = V2Parser.parseUser(fixture("fixture_v2_user.json"));
        assertEquals("777", u.id, "id");
        assertEquals("testuser", u.username, "username");
        assertEquals(1234L, u.followers, "followers");
    }

    public static void v2ErrorMessageIsReadable() {
        String err = "{\"errors\":[{\"detail\":\"Unauthorized\",\"title\":\"Unauthorized\"}]}";
        assertTrue(V2Parser.errorMessage(err) != null, "Fehlertext erwartet");
        assertTrue(V2Parser.errorMessage(err).contains("Unauthorized"), "Detail enthalten");
    }

    // ---------------------------------------------------------------- v1.1

    public static void v1TimelineExtractsMediaAndResolvesRetweet() {
        List<MediaItem> items = V1Parser.parseTimeline(fixture("fixture_v1.json"), Quality.ORIGINAL);
        Map<String, MediaItem> byKey = byKey(items);
        assertEquals(3, items.size(), "Foto, Video, Retweet-Medium");
        assertEquals("https://pbs.twimg.com/media/AAA.jpg:orig", byKey.get("2001").url, "Foto-URL");
        assertEquals("9001", byKey.get("2004").tweetId, "Retweet -> Original");
        assertEquals("https://pbs.twimg.com/media/DDD.png:orig", byKey.get("2004").url, "png-Suffix");
    }

    public static void v1VideoUsesBestVariant() {
        MediaItem video = byKey(V1Parser.parseTimeline(fixture("fixture_v1.json"), Quality.ORIGINAL))
                .get("2002");
        assertEquals(MediaItem.Type.VIDEO, video.type, "Typ");
        assertEquals("https://video.twimg.com/ext_tw_video/2002/pu/vid/1280x720/ccc.mp4", video.url, "URL");
        assertEquals(15000L, video.durationMs, "Dauer");
    }

    public static void v1ParsesUserAndErrors() {
        XUser u = V1Parser.parseUser("{\"id_str\":\"777\",\"screen_name\":\"testuser\",\"name\":\"T\","
                + "\"followers_count\":42,\"profile_image_url_https\":\"https://p/x.jpg\"}");
        assertEquals("testuser", u.username, "screen_name");
        assertEquals(42L, u.followers, "followers");
        String err = V1Parser.errorMessage("{\"errors\":[{\"message\":\"Rate limit exceeded\",\"code\":88}]}");
        assertEquals("Rate limit exceeded (Code 88)", err, "Fehlertext");
    }

    // ---------------------------------------------------------------- Syndication (experimentell)

    public static void synTimelineFindsTweetsRecursively() {
        List<MediaItem> items = SynParser.parseTimeline(fixture("fixture_syndication.json"),
                Quality.ORIGINAL);
        Map<String, MediaItem> byKey = byKey(items);
        assertEquals(2, items.size(), "Foto, Video; Duplikat und Text-Tweet verworfen");
        assertEquals(MediaItem.Type.PHOTO, byKey.get("6001").type, "Foto");
        assertEquals(MediaItem.Type.VIDEO, byKey.get("6002").type, "Video");
        assertEquals("https://video.twimg.com/ext_tw_video/6002/vid/1280x720/b.mp4",
                byKey.get("6002").url, "beste Variante");
    }

    public static void synCursor() {
        assertEquals("1700000000000000000", SynParser.nextCursor(fixture("fixture_syndication.json")),
                "next_cursor");
        assertEquals(null, SynParser.nextCursor("{\"next_cursor\":0}"), "0 bedeutet Ende");
    }

    // ---------------------------------------------------------------- OAuth 1.0a

    /**
     * Offizielles Beispiel aus der OAuth-1.0a-Dokumentation von Twitter/X
     * ("Creating a signature"). Erwartete Signatur: tnnArxj06cWHq44gCs1OSKk/jLY=
     */
    public static void oauthSignatureMatchesReferenceExample() {
        Map<String, String> oauth = new HashMap<String, String>();
        oauth.put("oauth_consumer_key", "xvz1evFS4wEEPTGEFPHBog");
        oauth.put("oauth_nonce", "kYjzVBB8Y0ZFabxSWbWovY3uYSQ2pTgmZeNu2VS4cg");
        oauth.put("oauth_signature_method", "HMAC-SHA1");
        oauth.put("oauth_timestamp", "1318622958");
        oauth.put("oauth_token", "370773112-GmHxMAgYyLbNEtIKZeRNFsMKPR9EyMZeS9weJAEb");
        oauth.put("oauth_version", "1.0");

        Map<String, String> body = new HashMap<String, String>();
        body.put("status", "Hello Ladies + Gentlemen, a signed OAuth request!");
        body.put("include_entities", "true");

        String header = OAuth1a.authorizationHeader("POST",
                "https://api.twitter.com/1/statuses/update.json", oauth, body,
                "kAcSOqF21Fu85e7zjz7ZN2U4ZRhfV3WpwPAoE3Z7kBw",
                "LswwdoUaIvS8ltyTt5jkRh4J50vUPVVHtR2YPi5kE");
        assertTrue(header.startsWith("OAuth "), "Praefix");
        assertTrue(header.contains("oauth_signature=\"tnnArxj06cWHq44gCs1OSKk%2FjLY%3D\""),
                "Signatur stimmt nicht: " + header);
    }

    public static void oauthNonceAndEncoding() {
        String n = OAuth1a.nonce();
        assertEquals(32, n.length(), "Nonce-Laenge");
        assertEquals("a%20b~%2A", OAuth1a.enc("a b~*"), "RFC-3986: ~ bleibt unkodiert, * wird kodiert");
    }

    // ---------------------------------------------------------------- Helfer

    private static Map<String, MediaItem> byKey(List<MediaItem> items) {
        Map<String, MediaItem> map = new HashMap<String, MediaItem>();
        for (MediaItem m : items) {
            map.put(m.mediaKey, m);
        }
        return map;
    }
}
