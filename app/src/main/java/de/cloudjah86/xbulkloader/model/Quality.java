package de.cloudjah86.xbulkloader.model;

/**
 * Gewuenschte Bild-/Videoqualitaet.
 *
 * v2 (API v2, pbs.twimg.com "name=") und v1.1 (":suffix") haben unterschiedliche
 * Schreibweisen derselben Stufen – hier zentral mapped.
 */
public enum Quality {
    ORIGINAL("orig", "orig", 4096),
    ULTRA("4096x4096", "orig", 4096),
    LARGE("large", "large", 1280),
    MEDIUM("medium", "medium", 640),
    SMALL("small", "small", 320);

    /** Wert fuer "name=..." in v2-URLs. */
    public final String v2Name;
    /** Suffix fuer v1.1-URLs (":large" usw.). */
    public final String v1Suffix;
    /** Zielbreite in Pixeln fuer die Auswahl der Video-Variante. */
    public final int targetWidth;

    Quality(String v2Name, String v1Suffix, int targetWidth) {
        this.v2Name = v2Name;
        this.v1Suffix = v1Suffix;
        this.targetWidth = targetWidth;
    }

    public static Quality fromOrdinalSafe(int ordinal) {
        Quality[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return ORIGINAL;
        }
        return values[ordinal];
    }
}
