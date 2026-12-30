package de.cloudjah86.xbulkloader.api;

import de.cloudjah86.xbulkloader.net.HttpFetcher;

/** Gemeinsame Fehlerbehandlung fuer HTTP-Antworten. */
final class Errors {

    private Errors() {
    }

    /** Wirft ApiException, wenn die Antwort kein 2xx ist. */
    static void check(HttpFetcher.Response r, String apiMessage) throws ApiException {
        if (r.isOk()) {
            return;
        }
        String detail = apiMessage;
        if (detail == null || detail.isEmpty()) {
            detail = r.code == 429
                    ? "Rate-Limit erreicht – bitte spaeter erneut versuchen"
                    : r.code == 401 || r.code == 403
                    ? "Zugangsdaten werden abgelehnt (HTTP " + r.code + ")"
                    : r.code == 404
                    ? "Account nicht gefunden (HTTP 404)"
                    : "Unerwartete Antwort von X (HTTP " + r.code + ")";
        }
        throw new ApiException(r.code, detail);
    }
}
