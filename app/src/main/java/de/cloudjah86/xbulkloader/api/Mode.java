package de.cloudjah86.xbulkloader.api;

/** Zugriffsart, wie sie in der UI gewaehlt wird. */
public enum Mode {
    BEARER("API v2 (Bearer-Token)", false),
    OAUTH1("API v1.1 (OAuth 1.0a)", false),
    SYNDICATION("Experimentell – ohne Schluessel", true);

    public final String label;
    /** true = inoffizieller Zugang, muss in der UI deutlich gekennzeichnet sein. */
    public final boolean experimental;

    Mode(String label, boolean experimental) {
        this.label = label;
        this.experimental = experimental;
    }

    public static Mode fromOrdinalSafe(int ordinal) {
        Mode[] v = values();
        return ordinal < 0 || ordinal >= v.length ? BEARER : v[ordinal];
    }
}
