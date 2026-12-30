package de.cloudjah86.xbulkloader.api;

/** Zugangsdaten fuer die Modi. Nicht benoetigte Felder bleiben leer. */
public final class Credentials {

    public final String bearerToken;
    public final String consumerKey;
    public final String consumerSecret;
    public final String accessToken;
    public final String accessTokenSecret;

    public Credentials(String bearerToken, String consumerKey, String consumerSecret,
                       String accessToken, String accessTokenSecret) {
        this.bearerToken = trim(bearerToken);
        this.consumerKey = trim(consumerKey);
        this.consumerSecret = trim(consumerSecret);
        this.accessToken = trim(accessToken);
        this.accessTokenSecret = trim(accessTokenSecret);
    }

    /** Liefert eine Fehlermeldung, wenn fuer den Modus Felder fehlen, sonst null. */
    public String missingFor(Mode mode) {
        switch (mode) {
            case BEARER:
                return bearerToken.isEmpty() ? "Bearer-Token fehlt" : null;
            case OAUTH1:
                if (consumerKey.isEmpty() || consumerSecret.isEmpty()
                        || accessToken.isEmpty() || accessTokenSecret.isEmpty()) {
                    return "Alle vier OAuth-1.0a-Felder (Key, Secret, Access Token, Token Secret) ausfuellen";
                }
                return null;
            default:
                return null;
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
