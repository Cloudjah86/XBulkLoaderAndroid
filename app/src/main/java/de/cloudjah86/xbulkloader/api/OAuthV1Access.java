package de.cloudjah86.xbulkloader.api;

import java.io.IOException;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONException;

import de.cloudjah86.xbulkloader.api.v1.V1Parser;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;
import de.cloudjah86.xbulkloader.net.HttpFetcher;

/**
 * Zugriff ueber die X API v1.1 mit OAuth 1.0a (Nutzer-Kontext).
 * Die Anfragen werden mit HMAC-SHA1 signiert.
 */
public final class OAuthV1Access implements XAccess {

    static final String DEFAULT_BASE = "https://api.twitter.com/1.1";

    private final HttpFetcher http;
    private final String consumerKey;
    private final String consumerSecret;
    private final String token;
    private final String tokenSecret;
    private final Quality quality;
    private final String base;

    public OAuthV1Access(HttpFetcher http, String consumerKey, String consumerSecret,
                         String token, String tokenSecret, Quality quality) {
        this(http, consumerKey, consumerSecret, token, tokenSecret, quality, DEFAULT_BASE);
    }

    OAuthV1Access(HttpFetcher http, String consumerKey, String consumerSecret,
                  String token, String tokenSecret, Quality quality, String base) {
        this.http = http;
        this.consumerKey = consumerKey;
        this.consumerSecret = consumerSecret;
        this.token = token;
        this.tokenSecret = tokenSecret;
        this.quality = quality;
        this.base = base;
    }

    @Override
    public String displayName() {
        return "API v1.1 (OAuth 1.0a)";
    }

    @Override
    public XUser lookupUser(String screenName) throws IOException {
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("screen_name", screenName);
        HttpFetcher.Response r = signedGet("/users/show.json", query);
        Errors.check(r, V1Parser.errorMessage(r.body));
        try {
            return V1Parser.parseUser(r.body);
        } catch (JSONException e) {
            throw new ApiException(r.code, "Antwort von X ist kein gueltiges JSON");
        }
    }

    @Override
    public TimelinePage fetchPage(XUser user, String cursor) throws IOException {
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("screen_name", user.username);
        query.put("count", "200");
        query.put("include_rts", "true");
        query.put("tweet_mode", "extended");
        if (cursor != null) {
            query.put("max_id", cursor);
        }
        HttpFetcher.Response r = signedGet("/statuses/user_timeline.json", query);
        Errors.check(r, V1Parser.errorMessage(r.body));
        try {
            String lowest = V1Parser.lowestId(r.body);
            String next = lowest == null ? null
                    : new BigInteger(lowest).subtract(BigInteger.ONE).toString();
            // Schutz gegen Endlosschleifen: gleicher Cursor = Ende
            if (next != null && next.equals(cursor)) {
                next = null;
            }
            return new TimelinePage(V1Parser.parseTimeline(r.body, quality), next);
        } catch (JSONException e) {
            throw new ApiException(r.code, "Antwort von X ist kein gueltiges JSON");
        }
    }

    private HttpFetcher.Response signedGet(String path, Map<String, String> query) throws IOException {
        String url = base + path;
        StringBuilder qs = new StringBuilder();
        for (Map.Entry<String, String> e : query.entrySet()) {
            qs.append(qs.length() == 0 ? "?" : "&")
              .append(OAuth1a.enc(e.getKey())).append('=').append(OAuth1a.enc(e.getValue()));
        }
        Map<String, String> oauth = new HashMap<String, String>();
        oauth.put("oauth_consumer_key", consumerKey);
        oauth.put("oauth_nonce", OAuth1a.nonce());
        oauth.put("oauth_signature_method", "HMAC-SHA1");
        oauth.put("oauth_timestamp", String.valueOf(OAuth1a.timestamp()));
        oauth.put("oauth_token", token);
        oauth.put("oauth_version", "1.0");

        // Signatur ueber URL inkl. Query; der Header enthaelt nur die oauth_*-Parameter
        String header = OAuth1a.authorizationHeader("GET", url + qs, oauth, null,
                consumerSecret, tokenSecret);
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Authorization", header);
        return http.get(url + qs, headers);
    }
}
