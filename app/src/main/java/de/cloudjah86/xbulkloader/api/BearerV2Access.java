package de.cloudjah86.xbulkloader.api;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.json.JSONException;

import de.cloudjah86.xbulkloader.api.v2.V2Parser;
import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.model.XUser;
import de.cloudjah86.xbulkloader.net.HttpFetcher;

/** Zugriff ueber die X API v2 mit App-Bearer-Token (App-only). */
public final class BearerV2Access implements XAccess {

    static final String DEFAULT_BASE = "https://api.x.com/2";

    private static final String TIMELINE_FIELDS = "tweet.fields=created_at,referenced_tweets"
            + "&expansions=attachments.media_keys,referenced_tweets.id,referenced_tweets.id.attachments.media_keys"
            + "&media.fields=type,url,preview_image_url,variants,width,height,duration_ms";

    private final HttpFetcher http;
    private final String bearerToken;
    private final Quality quality;
    private final String base;

    public BearerV2Access(HttpFetcher http, String bearerToken, Quality quality) {
        this(http, bearerToken, quality, DEFAULT_BASE);
    }

    BearerV2Access(HttpFetcher http, String bearerToken, Quality quality, String base) {
        this.http = http;
        this.bearerToken = bearerToken;
        this.quality = quality;
        this.base = base;
    }

    @Override
    public String displayName() {
        return "API v2 (Bearer-Token)";
    }

    @Override
    public XUser lookupUser(String screenName) throws IOException {
        String url = base + "/users/by/username/" + screenName
                + "?user.fields=public_metrics,profile_image_url";
        HttpFetcher.Response r = http.get(url, headers());
        Errors.check(r, V2Parser.errorMessage(r.body));
        try {
            return V2Parser.parseUser(r.body);
        } catch (JSONException e) {
            throw new ApiException(r.code, "Antwort von X ist kein gueltiges JSON");
        }
    }

    @Override
    public TimelinePage fetchPage(XUser user, String cursor) throws IOException {
        StringBuilder url = new StringBuilder(base)
                .append("/users/").append(user.id).append("/tweets?max_results=100&")
                .append(TIMELINE_FIELDS);
        if (cursor != null) {
            url.append("&pagination_token=").append(cursor);
        }
        HttpFetcher.Response r = http.get(url.toString(), headers());
        Errors.check(r, V2Parser.errorMessage(r.body));
        try {
            return new TimelinePage(
                    V2Parser.parseTimeline(r.body, user.username, quality),
                    V2Parser.nextToken(r.body));
        } catch (JSONException e) {
            throw new ApiException(r.code, "Antwort von X ist kein gueltiges JSON");
        }
    }

    private Map<String, String> headers() {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Authorization", "Bearer " + bearerToken);
        return Collections.unmodifiableMap(h);
    }
}
