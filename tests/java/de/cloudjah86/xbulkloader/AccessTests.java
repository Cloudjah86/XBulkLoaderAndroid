package de.cloudjah86.xbulkloader;

import de.cloudjah86.xbulkloader.api.ApiException;
import de.cloudjah86.xbulkloader.api.BearerV2Access;
import de.cloudjah86.xbulkloader.api.OAuthV1Access;
import de.cloudjah86.xbulkloader.api.ScreenName;
import de.cloudjah86.xbulkloader.api.SyndicationAccess;
import de.cloudjah86.xbulkloader.api.TimelinePage;
import de.cloudjah86.xbulkloader.model.MediaItem;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;

import static de.cloudjah86.xbulkloader.TestSupport.assertEquals;
import static de.cloudjah86.xbulkloader.TestSupport.assertTrue;
import static de.cloudjah86.xbulkloader.TestSupport.fixture;

/** Zugriffsschicht gegen gefaelschte HTTP-Antworten. */
public final class AccessTests {

    private AccessTests() {
    }

    public static void bearerLookupSendsBearerHeaderAndParsesUser() throws Exception {
        FakeHttp http = new FakeHttp();
        http.on("https://api.x.com/2/users/by/username/testuser", 200, fixture("fixture_v2_user.json"));
        XUser u = new BearerV2Access(http, "TOKEN123", Quality.ORIGINAL).lookupUser("testuser");
        assertEquals("Bearer TOKEN123", http.lastHeader("Authorization"), "Authorization");
        assertEquals("777", u.id, "id");
    }

    public static void bearerPagesWithPaginationToken() throws Exception {
        FakeHttp http = new FakeHttp();
        http.on("https://api.x.com/2/users/777/tweets", 200, fixture("fixture_v2.json"));
        XUser user = new XUser("777", "testuser", "", "", 0L);
        BearerV2Access access = new BearerV2Access(http, "T", Quality.ORIGINAL);

        TimelinePage first = access.fetchPage(user, null);
        assertEquals("b26v89c19zqg8o3fp", first.nextCursor, "next cursor");
        assertTrue(!http.requestedUrls.get(0).contains("pagination_token"), "erste Seite ohne Token");

        access.fetchPage(user, "abc");
        assertTrue(http.requestedUrls.get(1).contains("pagination_token=abc"), "Token in Folgeseite");
        assertTrue(!first.items.isEmpty(), "Medien vorhanden");
    }

    public static void bearerRateLimitGivesReadableError() throws Exception {
        FakeHttp http = new FakeHttp();
        http.on("https://api.x.com/2/users/by/username/", 429, "");
        try {
            new BearerV2Access(http, "T", Quality.ORIGINAL).lookupUser("testuser");
            throw new AssertionError("ApiException erwartet");
        } catch (ApiException e) {
            assertEquals(429, e.httpCode, "HTTP-Code");
            assertTrue(e.getMessage().contains("Rate-Limit"), "lesbare Meldung: " + e.getMessage());
        }
    }

    public static void bearerUsesApiErrorDetail() throws Exception {
        FakeHttp http = new FakeHttp();
        http.on("https://api.x.com/2/users/by/username/", 401,
                "{\"errors\":[{\"detail\":\"Unauthorized\"}]}");
        try {
            new BearerV2Access(http, "bad", Quality.ORIGINAL).lookupUser("testuser");
            throw new AssertionError("ApiException erwartet");
        } catch (ApiException e) {
            assertTrue(e.getMessage().contains("Unauthorized"), "API-Detail uebernommen");
        }
    }

    public static void oauthSignsLookupRequest() throws Exception {
        FakeHttp http = new FakeHttp();
        http.on("https://api.twitter.com/1.1/users/show.json", 200,
                "{\"id_str\":\"777\",\"screen_name\":\"testuser\",\"name\":\"T\",\"followers_count\":5}");
        OAuthV1Access access = new OAuthV1Access(http, "ck", "cs", "tok", "ts", Quality.ORIGINAL);
        XUser u = access.lookupUser("testuser");
        assertEquals("777", u.id, "id");
        String url = http.requestedUrls.get(0);
        assertTrue(url.endsWith("/users/show.json?screen_name=testuser"), "Query-String: " + url);
        String auth = http.lastHeader("Authorization");
        assertTrue(auth.startsWith("OAuth "), "OAuth-Praefix");
        assertTrue(auth.contains("oauth_consumer_key=\"ck\""), "consumer key");
        assertTrue(auth.contains("oauth_token=\"tok\""), "token");
        assertTrue(auth.contains("oauth_signature_method=\"HMAC-SHA1\""), "Signaturmethode");
        assertTrue(auth.contains("oauth_signature=\""), "Signatur vorhanden");
        assertTrue(!auth.contains("screen_name"), "Query-Parameter nicht im Header");
    }

    public static void oauthPagesWithMaxIdBelowLowestId() throws Exception {
        FakeHttp http = new FakeHttp();
        http.on("https://api.twitter.com/1.1/statuses/user_timeline.json", 200, fixture("fixture_v1.json"));
        OAuthV1Access access = new OAuthV1Access(http, "ck", "cs", "tok", "ts", Quality.ORIGINAL);
        TimelinePage page = access.fetchPage(new XUser("777", "testuser", "", "", 0L), null);
        // kleinste id in fixture_v1 ist 1001 -> max_id = 1000
        assertEquals("1000", page.nextCursor, "Cursor = kleinste ID - 1");
        assertEquals(3, page.items.size(), "Medien");

        access.fetchPage(new XUser("777", "testuser", "", "", 0L), "1000");
        assertTrue(http.requestedUrls.get(1).contains("max_id=1000"), "max_id in Folgeseite");
    }

    public static void oauthStopsWhenCursorDoesNotAdvance() throws Exception {
        FakeHttp http = new FakeHttp();
        // kleinste ID 1000 -> next 999; Aufruf mit cursor 999 darf nicht erneut 999 liefern
        http.on("https://api.twitter.com/1.1/statuses/user_timeline.json", 200,
                "[{\"id_str\":\"1000\",\"text\":\"x\",\"user\":{\"screen_name\":\"a\"}}]");
        OAuthV1Access access = new OAuthV1Access(http, "ck", "cs", "tok", "ts", Quality.ORIGINAL);
        TimelinePage page = access.fetchPage(new XUser("1", "a", "", "", 0L), "999");
        assertEquals(null, page.nextCursor, "keine Endlosschleife");
    }

    public static void syndicationExtractsNextDataAndNestedTweets() throws Exception {
        FakeHttp http = new FakeHttp();
        String html = "<html><head></head><body><script id=\"__NEXT_DATA__\" type=\"application/json\">"
                + fixture("fixture_syndication_nested.json")
                + "</script></body></html>";
        http.on("https://syndication.twitter.com/srv/timeline-profile/screen-name/testuser", 200, html);
        TimelinePage page = new SyndicationAccess(http, Quality.ORIGINAL)
                .fetchPage(new XUser("", "testuser", "", "", 0L), null);
        assertEquals(2, page.items.size(), "Foto + Retweet-Original");
        assertEquals(null, page.nextCursor, "keine Paginierung");
        boolean sawOriginal = false;
        for (MediaItem m : page.items) {
            if ("7000".equals(m.tweetId)) {
                sawOriginal = true;
            }
        }
        assertTrue(sawOriginal, "Retweet loest auf Original auf");
    }

    public static void syndicationUnknownFormatIsReadableError() throws Exception {
        FakeHttp http = new FakeHttp();
        http.on("https://syndication.twitter.com/", 200, "<html>kaputt</html>");
        try {
            new SyndicationAccess(http, Quality.ORIGINAL).fetchPage(new XUser("", "x", "", "", 0L), null);
            throw new AssertionError("ApiException erwartet");
        } catch (ApiException e) {
            assertTrue(e.getMessage().contains("experimentell"), "Hinweis auf experimentellen Modus");
        }
    }

    public static void syndicationAcceptsPlainJson() throws Exception {
        assertTrue(SyndicationAccess.extractJson("  {\"a\":1} ").startsWith("{"), "JSON direkt");
        assertEquals(null, SyndicationAccess.extractJson("<html></html>"), "kein JSON");
    }

    public static void screenNameNormalization() {
        assertEquals("Test_User", ScreenName.normalize("  @Test_User "), "@ und Leerzeichen entfernt");
        assertThrows(() -> ScreenName.normalize("bad name!"), "Sonderzeichen");
        assertThrows(() -> ScreenName.normalize("abcdefghijklmnop"), "16 Zeichen");
        assertThrows(() -> ScreenName.normalize(""), "leer");
    }

    private interface Action {
        void run();
    }

    private static void assertThrows(Action a, String what) {
        try {
            a.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("IllegalArgumentException erwartet: " + what);
    }
}
