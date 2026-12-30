package de.cloudjah86.xbulkloader.api;

import de.cloudjah86.xbulkloader.model.Quality;
import de.cloudjah86.xbulkloader.net.HttpFetcher;

/** Baut den passenden XAccess-Zugriff zu Modus und Zugangsdaten. */
public final class AccessFactory {

    private AccessFactory() {
    }

    public static XAccess create(Mode mode, Credentials creds, Quality quality, HttpFetcher http) {
        switch (mode) {
            case BEARER:
                return new BearerV2Access(http, creds.bearerToken, quality);
            case OAUTH1:
                return new OAuthV1Access(http, creds.consumerKey, creds.consumerSecret,
                        creds.accessToken, creds.accessTokenSecret, quality);
            case SYNDICATION:
                return new SyndicationAccess(http, quality);
            default:
                throw new IllegalArgumentException("Unbekannter Modus: " + mode);
        }
    }
}
