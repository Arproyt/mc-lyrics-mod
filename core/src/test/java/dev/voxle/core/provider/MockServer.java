package dev.voxle.core.provider;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Records requests and answers from a table of "METHOD /path" to body or status. */
public final class MockServer implements AutoCloseable {
    public final Map<String, Object> replies = new ConcurrentHashMap<>();
    public final List<String> log = Collections.synchronizedList(new ArrayList<>());
    public final Map<String, String> headers = new ConcurrentHashMap<>();
    private final HttpServer s;

    public MockServer() throws Exception {
        s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            ByteArrayOutputStream in = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = x.getRequestBody().read(b)) > 0;) in.write(b, 0, n);
            String key = x.getRequestMethod() + " " + x.getRequestURI().getPath();
            log.add(x.getRequestMethod() + " " + x.getRequestURI() + " " + in.toString("UTF-8"));
            String auth = x.getRequestHeaders().getFirst("Authorization");
            if (auth != null) headers.put(key, auth);
            Object r = replies.get(key);
            if (r instanceof int[]) { x.getResponseHeaders().set("Retry-After", "7"); x.sendResponseHeaders(((int[]) r)[0], -1); }
            else {
                String[] p = r == null ? new String[] {"404", "{}"} : r instanceof String[] ? (String[]) r : new String[] {"200", (String) r};
                byte[] o = p[1].getBytes("UTF-8");
                x.sendResponseHeaders(Integer.parseInt(p[0]), o.length == 0 ? -1 : o.length);
                x.getResponseBody().write(o);
            }
            x.close();
        });
        s.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        s.start();
    }

    public String url() { return "http://127.0.0.1:" + s.getAddress().getPort(); }
    public boolean saw(String part) { synchronized (log) { for (String l : log) if (l.contains(part)) return true; } return false; }
    @Override public void close() { s.stop(0); }
}
