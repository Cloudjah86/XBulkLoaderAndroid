package de.cloudjah86.xbulkloader.api;

import java.util.regex.Pattern;

/** Validierung von X-Benutzernamen (Screen Names). */
public final class ScreenName {

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_]{1,15}");

    private ScreenName() {
    }

    /**
     * Entfernt Leerzeichen und fuehrendes "@", prueft die Form.
     *
     * @throws IllegalArgumentException bei ungueltigem Namen
     */
    public static String normalize(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.startsWith("@")) {
            s = s.substring(1);
        }
        if (!VALID.matcher(s).matches()) {
            throw new IllegalArgumentException(
                    "Ungueltiger Benutzername (nur Buchstaben, Ziffern, _; max. 15 Zeichen)");
        }
        return s;
    }
}
