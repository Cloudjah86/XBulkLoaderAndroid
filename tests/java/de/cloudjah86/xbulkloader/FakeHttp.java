package de.cloudjah86.xbulkloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.cloudjah86.xbulkloader.net.HttpFetcher;

/** Fake-HTTP fuer Tests: Antworten per URL-Praefix, Download-Fehler kontrollierbar. */
final class FakeHttp implements HttpFetcher {

    final Map<String, Response> responses = new HashMap<String, Response>();
    final Map<String, byte[]> binaries = new HashMap<String, byte[]>();
    final Map<String, Integer> failuresLeft = new HashMap<String, Integer>();
    final List<String> requestedUrls = new ArrayList<String>();
    final List<Map<String, String>> requestedHeaders = new ArrayList<Map<String, String>>();

    void on(String urlPrefix, int code, String body) {
        responses.put(urlPrefix, new Response(code, body));
    }

    @Override
    public Response get(String url, Map<String, String> headers) throws IOException {
        requestedUrls.add(url);
        requestedHeaders.add(headers == null ? new HashMap<String, String>() : headers);
        for (Map.Entry<String, Response> e : responses.entrySet()) {
            if (url.startsWith(e.getKey())) {
                return e.getValue();
            }
        }
        return new Response(404, "");
    }

    @Override
    public void download(String url, OutputStream out) throws IOException {
        requestedUrls.add(url);
        Integer left = failuresLeft.get(url);
        if (left != null && left > 0) {
            failuresLeft.put(url, left - 1);
            out.write("teil".getBytes(StandardCharsets.UTF_8));
            throw new IOException("Verbindung abgebrochen");
        }
        byte[] data = binaries.get(url);
        if (data == null) {
            throw new IOException("HTTP 404 beim Download");
        }
        out.write(data);
    }

    String lastHeader(String name) {
        return requestedHeaders.get(requestedHeaders.size() - 1).get(name);
    }

    /** Speicher-Ziel fuer Downloads. */
    static final class MemorySink implements de.cloudjah86.xbulkloader.download.MediaSink {
        final Map<String, ByteArrayOutputStream> files = new HashMap<String, ByteArrayOutputStream>();
        final Map<String, String> mimes = new HashMap<String, String>();

        @Override
        public boolean exists(String fileName) {
            return files.containsKey(fileName);
        }

        @Override
        public OutputStream create(String fileName, String mimeType) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            files.put(fileName, bos);
            mimes.put(fileName, mimeType);
            return bos;
        }

        @Override
        public void delete(String fileName) {
            files.remove(fileName);
        }
    }
}
