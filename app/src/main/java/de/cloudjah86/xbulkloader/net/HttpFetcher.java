package de.cloudjah86.xbulkloader.net;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;

/**
 * Abstraktion ueber den HTTP-Zugriff. Die echte Implementierung nutzt
 * HttpURLConnection; Tests koennen eine Fake-Implementierung einsetzen.
 */
public interface HttpFetcher {

    /** Liefert Status und Body (Text) einer GET-Anfrage – auch bei Fehlercodes. */
    Response get(String url, Map<String, String> headers) throws IOException;

    /**
     * Streamt die Antwort in {@code out}. Wirft IOException bei Nicht-2xx-Status
     * oder Netzwerkfehlern.
     */
    void download(String url, OutputStream out) throws IOException;

    /** Ergebnis einer GET-Anfrage. */
    final class Response {
        public final int code;
        public final String body;

        public Response(int code, String body) {
            this.code = code;
            this.body = body;
        }

        public boolean isOk() {
            return code >= 200 && code < 300;
        }
    }
}
