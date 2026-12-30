package de.cloudjah86.xbulkloader.api;

import java.io.IOException;

import de.cloudjah86.xbulkloader.model.XUser;

/** Ein Zugangsweg zu den Medien eines Accounts (v2, v1.1 oder Syndication). */
public interface XAccess {

    /** Kurzname fuer die Anzeige, z. B. "API v2 (Bearer)". */
    String displayName();

    /** Loest einen Benutzernamen auf. Wirft ApiException bei Fehlern. */
    XUser lookupUser(String screenName) throws IOException;

    /** Holt die naechste Seite der Medien. cursor == null: erste Seite. */
    TimelinePage fetchPage(XUser user, String cursor) throws IOException;
}
