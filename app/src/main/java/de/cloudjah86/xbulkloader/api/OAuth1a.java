package de.cloudjah86.xbulkloader.api;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * OAuth 1.0a-Signatur (HMAC-SHA1), wie sie X fuer v1.1-Endpunkte erwartet.
 *
 * reine Java-Standardbibliothek, desktop-testbar.
 */
public final class OAuth1a {

    private static final String HMAC_SHA1 = "HmacSHA1";
    private static final SecureRandom RANDOM = new SecureRandom();

    private OAuth1a() {
    }

    /**
     * Erzeugt den "Authorization: OAuth ..."-Header.
     *
     * @param method      GET/POST
     * @param url         URL; ein Query-Teil wird mit in die Signatur einbezogen
     * @param oauthParams oauth_consumer_key, oauth_token, oauth_callback, oauth_verifier, ...
     * @param queryParams zusaetzliche Query-Parameter (werden mit signiert, aber nicht in den Header)
     */
    public static String authorizationHeader(String method, String url,
                                            Map<String, String> oauthParams,
                                            Map<String, String> queryParams,
                                            String consumerSecret, String tokenSecret) {
        List<String[]> pairs = new ArrayList<String[]>();
        if (queryParams != null) {
            for (Map.Entry<String, String> e : queryParams.entrySet()) {
                if (e.getValue() != null) {
                    pairs.add(new String[]{e.getKey(), e.getValue()});
                }
            }
        }
        for (Map.Entry<String, String> e : oauthParams.entrySet()) {
            if (e.getValue() != null) {
                pairs.add(new String[]{e.getKey(), e.getValue()});
            }
        }

        // Query-Parameter aus der URL selbst mitsignieren (dekodiert, wird unten neu kodiert)
        String baseUrl = url;
        int q = url.indexOf('?');
        if (q >= 0) {
            baseUrl = url.substring(0, q);
            for (String part : url.substring(q + 1).split("&")) {
                if (part.isEmpty()) {
                    continue;
                }
                int eq = part.indexOf('=');
                String k = eq >= 0 ? part.substring(0, eq) : part;
                String v = eq >= 0 ? part.substring(eq + 1) : "";
                pairs.add(new String[]{urlDecode(k), urlDecode(v)});
            }
        }

        // OAuth 1.0a verlangt Sortierung nach dem *encodierten* Schluessel,
        // danach nach dem encodierten Wert.
        Collections.sort(pairs, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                int byKey = enc(a[0]).compareTo(enc(b[0]));
                if (byKey != 0) {
                    return byKey;
                }
                return enc(a[1]).compareTo(enc(b[1]));
            }
        });

        StringBuilder paramBuffer = new StringBuilder();
        boolean first = true;
        for (String[] pair : pairs) {
            if (!first) {
                paramBuffer.append('&');
            }
            first = false;
            paramBuffer.append(enc(pair[0])).append('=').append(enc(pair[1]));
        }

        String baseString = method.toUpperCase() + "&" + enc(baseUrl) + "&" + enc(paramBuffer.toString());
        String signingKey = enc(consumerSecret) + "&" + enc(tokenSecret == null ? "" : tokenSecret);
        String signature = sign(baseString, signingKey);

        StringBuilder header = new StringBuilder("OAuth ");
        List<String> names = new ArrayList<String>(oauthParams.keySet());
        Collections.sort(names);
        boolean hFirst = true;
        for (String name : names) {
            if (!hFirst) {
                header.append(", ");
            }
            hFirst = false;
            header.append(enc(name)).append("=\"").append(enc(oauthParams.get(name))).append('"');
        }
        if (!hFirst) {
            header.append(", ");
        }
        header.append(enc("oauth_signature")).append("=\"").append(enc(signature)).append('"');
        return header.toString();
    }

    private static String urlDecode(String value) {
        try {
            return java.net.URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    public static String nonce() {
        String chars = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
        StringBuilder sb = new StringBuilder(32);
        for (int i = 0; i < 32; i++) {
            sb.append(chars.charAt(RANDOM.nextInt(chars.length())));
        }
        return sb.toString();
    }

    public static long timestamp() {
        return System.currentTimeMillis() / 1000L;
    }

    /** RFC-3986-Percent-Encoding (OAuth-Praxis: ~, -, _, . unveraendert). */
    public static String enc(String value) {
        if (value == null) {
            return "";
        }
        try {
            return URLEncoder.encode(value, "UTF-8")
                    .replace("+", "%20")
                    .replace("*", "%2A")
                    .replace("%7E", "~");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    private static String sign(String baseString, String key) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA1);
            mac.init(new SecretKeySpec(key.getBytes("UTF-8"), HMAC_SHA1));
            byte[] raw = mac.doFinal(baseString.getBytes("UTF-8"));
            return java.util.Base64.getEncoder().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA1 nicht verfuegbar", e);
        }
    }
}
