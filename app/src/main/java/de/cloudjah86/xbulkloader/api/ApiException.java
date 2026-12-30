package de.cloudjah86.xbulkloader.api;

import java.io.IOException;

/** Fehler bei einem X-Aufruf mit lesbarer Meldung (fuer die Anzeige in der App). */
public class ApiException extends IOException {

    private static final long serialVersionUID = 1L;

    public final int httpCode;

    public ApiException(int httpCode, String message) {
        super(message);
        this.httpCode = httpCode;
    }
}
