package de.cloudjah86.xbulkloader.storage;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

import de.cloudjah86.xbulkloader.download.MediaSink;

/**
 * Speichert Medien in Download/XBulkLoader/&lt;Account&gt;.
 *
 * - Android 10+ (API 29+): MediaStore.Downloads, keine Speicherberechtigung noetig.
 * - Android 8/9 (API 26-28): direkter Dateizugriff; WRITE_EXTERNAL_STORAGE
 *   muss vorher erteilt sein (wird in MainActivity angefragt).
 */
public final class MediaStoreSink implements MediaSink {

    static final String ROOT_FOLDER = "XBulkLoader";

    private final Context context;
    private final ContentResolver resolver;
    private final String account;
    private final Map<String, Uri> pendingUris = new HashMap<String, Uri>();

    public MediaStoreSink(Context context, String account) {
        this.context = context.getApplicationContext();
        this.resolver = this.context.getContentResolver();
        this.account = account;
    }

    /** Relativer Pfad fuer MediaStore (mit abschliessendem "/"). */
    private String relativePath() {
        return Environment.DIRECTORY_DOWNLOADS + "/" + ROOT_FOLDER + "/" + account + "/";
    }

    private File legacyDir() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                ROOT_FOLDER + "/" + account);
    }

    @Override
    public boolean exists(String fileName) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Cursor c = resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                    new String[]{fileName, relativePath()}, null);
            if (c == null) {
                return false;
            }
            try {
                return c.moveToFirst();
            } finally {
                c.close();
            }
        }
        return new File(legacyDir(), fileName).exists();
    }

    @Override
    public OutputStream create(String fileName, String mimeType) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath());
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            final Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("MediaStore-Eintrag konnte nicht angelegt werden");
            }
            pendingUris.put(fileName, uri);
            final OutputStream os = resolver.openOutputStream(uri);
            if (os == null) {
                throw new IOException("Ausgabe konnte nicht geoeffnet werden");
            }
            return new OutputStream() {
                private boolean closed;

                @Override
                public void write(int b) throws IOException {
                    os.write(b);
                }

                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    os.write(b, off, len);
                }

                @Override
                public void close() throws IOException {
                    if (closed) {
                        return;
                    }
                    closed = true;
                    os.close();
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    resolver.update(uri, done, null, null);
                }
            };
        }

        final File dir = legacyDir();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Ordner konnte nicht angelegt werden: " + dir);
        }
        final File file = new File(dir, fileName);
        final FileOutputStream fos = new FileOutputStream(file);
        return new OutputStream() {
            private boolean closed;

            @Override
            public void write(int b) throws IOException {
                fos.write(b);
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                fos.write(b, off, len);
            }

            @Override
            public void close() throws IOException {
                if (closed) {
                    return;
                }
                closed = true;
                fos.close();
                MediaScannerConnection.scanFile(context, new String[]{file.getAbsolutePath()},
                        new String[]{mimeType}, null);
            }
        };
    }

    @Override
    public void delete(String fileName) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Uri uri = pendingUris.remove(fileName);
                if (uri != null) {
                    resolver.delete(uri, null, null);
                }
            } else {
                new File(legacyDir(), fileName).delete();
            }
        } catch (RuntimeException ignored) {
            // Teildatei bleibt im schlimmsten Fall liegen
        }
    }
}
