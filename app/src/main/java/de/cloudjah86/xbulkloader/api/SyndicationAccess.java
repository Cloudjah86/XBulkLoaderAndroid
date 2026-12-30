package de.cloudjah86.xbulkloader.api;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONException;

import de.cloudjah86.xbulkloader.api.syndication.SynParser;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;
import de.cloudjah86.xbulkloader.net.HttpFetcher;

/**
 * EXPERIMENTELL – ohne API-Schluessel.
 *
 * Nutzt die oeffentliche, aber UNDOKUMENTIERTE Syndication-Seite, die X fuer
 * eingebettete Timelines ausliefert. Die Antwort enthaelt die letzten Tweets
 * als eingebettetes JSON ("__NEXT_DATA__"). Es gibt keine Paginierung und keine
 * Garantie, dass das Format stabil bleibt. Nutzung auf eigene Verantwortung.
 */
public final class SyndicationAccess implements XAccess {

    static final String DEFAULT_BASE = "https://syndication.twitter.com/srv/timeline-profile/screen-name/";

    private static final Pattern NEXT_DATA = Pattern.compile(
            "<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", Pattern.DOTALL);

    private final HttpFetcher http;
    private final Quality quality;
    private final String base;

    public SyndicationAccess(HttpFetcher http, Quality quality) {
        this(http, quality, DEFAULT_BASE);
    }

    SyndicationAccess(HttpFetcher http, Quality quality, String base) {
        this.http = http;
        this.quality = quality;
        this.base = base;
    }

    @Override
    public String displayName() {
        return "Experimentell (ohne Schluessel)";
    }

    /** Ohne Schluessel gibt es keine Profilabfrage; der Name reicht fuer die Timeline. */
    @Override
    public XUser lookupUser(String screenName) {
        return new XUser("", screenName, "", "", 0L);
    }

    /** Nur die erste (und einzige) Seite – Cursor wird ignoriert. */
    @Override
    public TimelinePage fetchPage(XUser user, String cursor) throws IOException {
        if (cursor != null) {
            return new TimelinePage(new java.util.ArrayList<de.cloudjah86.xbulkloader.model.MediaItem>(), null);
        }
        HttpFetcher.Response r = http.get(base + user.username, null);
        Errors.check(r, null);
        String json = extractJson(r.body);
        if (json == null) {
            throw new ApiException(r.code, "Syndication-Antwort hat kein erwartetes Format "
                    + "(experimenteller Modus evtl. nicht mehr verfuegbar)");
        }
        try {
            return new TimelinePage(SynParser.parseTimeline(json, quality), null);
        } catch (JSONException e) {
            throw new ApiException(r.code, "Syndication-Antwort ist kein gueltiges JSON");
        }
    }

    /** Liefert das JSON aus __NEXT_DATA__ oder die Antwort selbst, wenn sie schon JSON ist. */
    public static String extractJson(String body) {
        if (body == null) {
            return null;
        }
        String trimmed = body.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return trimmed;
        }
        Matcher m = NEXT_DATA.matcher(body);
        return m.find() ? m.group(1).trim() : null;
    }
}
