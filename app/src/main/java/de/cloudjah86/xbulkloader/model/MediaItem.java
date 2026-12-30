package de.cloudjah86.xbulkloader.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ein einzelnes Medium (Foto, Video oder GIF), das zu einem Tweet gehoert.
 *
 * Bewusst frei von Android-Imports, damit die Parser logik auf dem Desktop
 * getestet werden kann.
 */
public final class MediaItem {

    public enum Type {
        PHOTO, VIDEO, GIF
    }

    /** Eine Video-Variante (mp4) mit Aufloesung/Bitrate. */
    public static final class Variant {
        public final String url;
        public final int bitRate;
        public final int width;
        public final int height;

        public Variant(String url, int bitRate, int width, int height) {
            this.url = url;
            this.bitRate = bitRate;
            this.width = width;
            this.height = height;
        }
    }

    public final String mediaKey;
    public final Type type;
    /** Download-URL in der gewuenschten Qualitaet. */
    public final String url;
    /** Vorschaubild (fuer Listen). */
    public final String thumbUrl;
    public final int width;
    public final int height;
    public final long durationMs;
    public final String tweetId;
    public final String tweetUrl;
    /** Rohes Datum aus der API (Anzeige) und als Millisekunden (Sortierung). */
    public final String createdAtText;
    public final long createdAtMs;
    /** Alle mp4-Varianten (Bitrate absteigend), nur bei VIDEO/GIF. */
    public final List<Variant> variants;

    private MediaItem(Builder b) {
        this.mediaKey = b.mediaKey;
        this.type = b.type;
        this.url = b.url;
        this.thumbUrl = b.thumbUrl;
        this.width = b.width;
        this.height = b.height;
        this.durationMs = b.durationMs;
        this.tweetId = b.tweetId;
        this.tweetUrl = b.tweetUrl;
        this.createdAtText = b.createdAtText;
        this.createdAtMs = b.createdAtMs;
        this.variants = Collections.unmodifiableList(new ArrayList<Variant>(b.variants));
    }

    public boolean isVideoLike() {
        return type == Type.VIDEO || type == Type.GIF;
    }

    @Override
    public String toString() {
        return type + " " + mediaKey + " " + width + "x" + height + " " + url;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String mediaKey = "";
        private Type type = Type.PHOTO;
        private String url = "";
        private String thumbUrl = "";
        private int width;
        private int height;
        private long durationMs;
        private String tweetId = "";
        private String tweetUrl = "";
        private String createdAtText = "";
        private long createdAtMs;
        private final List<Variant> variants = new ArrayList<Variant>();

        public Builder mediaKey(String v) { this.mediaKey = v; return this; }
        public Builder type(Type v) { this.type = v; return this; }
        public Builder url(String v) { this.url = v; return this; }
        public Builder thumbUrl(String v) { this.thumbUrl = v; return this; }
        public Builder width(int v) { this.width = v; return this; }
        public Builder height(int v) { this.height = v; return this; }
        public Builder durationMs(long v) { this.durationMs = v; return this; }
        public Builder tweetId(String v) { this.tweetId = v; return this; }
        public Builder tweetUrl(String v) { this.tweetUrl = v; return this; }
        public Builder createdAtText(String v) { this.createdAtText = v; return this; }
        public Builder createdAtMs(long v) { this.createdAtMs = v; return this; }
        public Builder addVariant(Variant v) { this.variants.add(v); return this; }

        public MediaItem build() {
            return new MediaItem(this);
        }
    }
}
