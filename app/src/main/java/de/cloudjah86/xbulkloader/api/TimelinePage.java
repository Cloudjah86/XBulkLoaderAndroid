package de.cloudjah86.xbulkloader.api;

import java.util.Collections;
import java.util.List;

import de.cloudjah86.xbulkloader.model.MediaItem;

/** Eine Seite Medien plus Cursor fuer die naechste Seite (null = Ende). */
public final class TimelinePage {

    public final List<MediaItem> items;
    public final String nextCursor;

    public TimelinePage(List<MediaItem> items, String nextCursor) {
        this.items = Collections.unmodifiableList(items);
        this.nextCursor = nextCursor;
    }
}
