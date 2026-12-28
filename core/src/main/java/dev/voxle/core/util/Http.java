package dev.voxle.core.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Blocking HTTP helper. Only ever called from background threads. */
public final class Http {
    public static final String USER_AGENT = "Voxle/0.5.0 (Minecraft music mod)";
    private static final int MAX_BODY = 24 * 1024 * 1024;

    private Http() {}

    public static final class Response {
        public final int status;
        public final byte[] body;
        public final int retryAfterSeconds;

        Response(int status, byte[] body, int retryAfterSeconds) {
            this.status = status;
            this.body = body;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public String text() { return new String(body, StandardCharsets.UTF_8); }
        public boolean ok() { return status >= 200 && status < 300; }
    }

    public static Response request(String method, String url, Map<String, String> headers, byte[] body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestMethod(method);
            c.setRequestProperty("User-Agent", USER_AGENT);
            if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            if (body != null || method.equals("PUT") || method.equals("POST")) {
                byte[] b = body == null ? new byte[0] : body;
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(b.length);
                try (OutputStream o = c.getOutputStream()) { o.write(b); }
            }
            int status = c.getResponseCode();
            byte[] data = new byte[0];
            try (InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) data = readAll(in, MAX_BODY);
            }
            int retry = 0;
            String ra = c.getHeaderField("Retry-After");
            if (ra != null) try { retry = Integer.parseInt(ra.trim()); } catch (NumberFormatException ignored) { retry = 5; }
            return new Response(status, data, retry);
        } finally {
            c.disconnect();
        }
    }

    public static Response get(String url) throws IOException { return request("GET", url, null, null); }

    /** Streams a file to disk, following redirects between hosts. Only secure addresses and this computer are allowed. */
    public static void download(String url, java.io.File to, long limit) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            if (!url.startsWith("https://") && !url.startsWith("http://127.0.0.1")) throw new IOException("Not a secure address");
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setConnectTimeout(8000);
                c.setReadTimeout(20000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", USER_AGENT);
                int status = c.getResponseCode();
                if (status >= 300 && status < 400 && c.getHeaderField("Location") != null) { url = new URL(new URL(url), c.getHeaderField("Location")).toString(); continue; }
                if (status != 200) throw new IOException("Answered " + status);
                if (c.getContentLengthLong() > limit) throw new IOException("Too large");
                try (InputStream in = c.getInputStream(); OutputStream out = new java.io.FileOutputStream(to)) {
                    byte[] b = new byte[32768];
                    long total = 0;
                    for (int n; (n = in.read(b)) > 0;) { if ((total += n) > limit) throw new IOException("Too large"); out.write(b, 0, n); }
                }
                return;
            } finally { c.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }

    public static byte[] readAll(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (o.size() + n > limit) throw new IOException("Response too large");
            o.write(buf, 0, n);
        }
        return o.toByteArray();
    }

    public static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); }
        catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }

    /** Builds {@code a=1&b=2} from alternating keys and values. */
    public static String form(String... kv) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < kv.length; i += 2) b.append(i == 0 ? "" : "&").append(enc(kv[i])).append('=').append(enc(kv[i + 1]));
        return b.toString();
    }

    public static Map<String, String> parseQuery(String q) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String p : q.split("&")) {
            int e = p.indexOf('=');
            if (e < 0) continue;
            try { m.put(URLDecoder.decode(p.substring(0, e), "UTF-8"), URLDecoder.decode(p.substring(e + 1), "UTF-8")); }
            catch (UnsupportedEncodingException | IllegalArgumentException ignored) { /* skip malformed pair */ }
        }
        return m;
    }
}
