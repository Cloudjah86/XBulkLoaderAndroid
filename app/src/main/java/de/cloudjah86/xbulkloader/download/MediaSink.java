package de.cloudjah86.xbulkloader.download;

import java.io.IOException;
import java.io.OutputStream;

/** Ziel fuer heruntergeladene Medien (Android: MediaStore/Downloads, Desktop: Verzeichnis). */
public interface MediaSink {

    /** true, wenn unter diesem Namen bereits eine Datei existiert. */
    boolean exists(String fileName) throws IOException;

    /** Oeffnet einen Schreibstream fuer eine neue Datei. */
    OutputStream create(String fileName, String mimeType) throws IOException;

    /** Entfernt eine unvollstaendige Datei nach einem Fehler. */
    void delete(String fileName);
}
