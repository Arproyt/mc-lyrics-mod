package dev.voxle.core.online;

import dev.voxle.core.util.Http;
import dev.voxle.core.util.Log;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads a YouTube playlist without an API key. A page on this computer shows YouTube's own embedded player, which tells
 * the page which videos the playlist holds. The page answers only on this computer, only with a secret in its address,
 * and only for a few minutes.
 */
final class ListReader {
    interface Then { void done(List<String> ids, String error); }

    private static volatile ServerSocket open;

    private ListReader() {}

    /** Blocks until the page has answered. Run it on a background thread. */
    static void read(String list, dev.voxle.core.provider.SpotifyProvider.Browser browser, Then then) {
        close();
        byte[] r = new byte[18];
        new SecureRandom().nextBytes(r);
        String key = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(r);
        try (ServerSocket ss = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))) {
            open = ss;
            ss.setSoTimeout(1000);
            browser.open("http://127.0.0.1:" + ss.getLocalPort() + "/?k=" + key);
            long end = System.currentTimeMillis() + 4 * 60000;
            final java.util.concurrent.atomic.AtomicReference<String> answer = new java.util.concurrent.atomic.AtomicReference<String>();
            final int port = ss.getLocalPort();
            ss.setSoTimeout(250);
            while (System.currentTimeMillis() < end && answer.get() == null) {
                try {
                    // Browsers open spare connections and leave them silent, so each one gets its own thread.
                    final Socket s = ss.accept();
                    Thread t = new Thread(() -> {
                        try (Socket c = s) {
                            c.setSoTimeout(8000);
                            String got = handle(c, port, key, list);
                            if (got != null) answer.compareAndSet(null, got);
                        } catch (IOException e) { /* closed or silent */ }
                    }, "Voxle Playlist Page");
                    t.setDaemon(true);
                    t.start();
                } catch (java.net.SocketTimeoutException e) { /* loop checks the time */ }
                catch (IOException e) { if (ss.isClosed()) return; Log.info("Playlist page: " + e); }
            }
            if (answer.get() != null) {
                if (answer.get().startsWith("!")) { then.done(null, "YouTube wouldn't open that playlist. It has to be public or unlisted"); return; }
                List<String> ids = new ArrayList<String>();
                for (String id : answer.get().split(",")) if (id.matches("[\\w-]{11}") && !ids.contains(id)) ids.add(id);
                then.done(ids, ids.isEmpty() ? "That playlist has no songs that can be read" : null);
                return;
            }
            then.done(null, "The playlist page was closed before it finished");
        } catch (IOException e) { if (!"Socket closed".equals(e.getMessage())) then.done(null, "The playlist page couldn't be opened"); }
        finally { open = null; }
    }

    static void close() { ServerSocket s = open; if (s != null) try { s.close(); } catch (IOException ignored) { /* already gone */ } }

    private static String handle(Socket s, int port, String key, String list) throws IOException {
        InputStream in = s.getInputStream();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII));
        String line = r.readLine();
        if (line == null) return null;
        String[] p = line.split(" ");
        String host = "", h;
        int length = 0;
        while ((h = r.readLine()) != null && !h.isEmpty()) {
            String l = h.toLowerCase(java.util.Locale.ROOT);
            if (l.startsWith("host:")) host = l.substring(5).trim();
            if (l.startsWith("content-length:")) try { length = Integer.parseInt(l.substring(15).trim()); } catch (NumberFormatException ignored) { /* none */ }
        }
        int q = p.length > 1 ? p[1].indexOf('?') : -1;
        Map<String, String> args = q < 0 ? java.util.Collections.<String, String>emptyMap() : Http.parseQuery(p[1].substring(q + 1));
        if (!host.equals("127.0.0.1:" + port) || !key.equals(args.get("k"))) { reply(s, "404 Not Found", "text/plain", "Not found"); return null; }
        if (p[0].equals("GET")) { reply(s, "200 OK", "text/html; charset=utf-8", page(key, list)); return null; }
        if (!p[0].equals("POST") || length <= 0 || length > 200000) { reply(s, "400 Bad Request", "text/plain", ""); return null; }
        char[] b = new char[length];
        int n = 0;
        while (n < length) { int k = r.read(b, n, length - n); if (k < 0) break; n += k; }
        reply(s, "200 OK", "text/plain", "ok");
        return new String(b, 0, n);
    }

    private static void reply(Socket s, String status, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\nReferrer-Policy: strict-origin-when-cross-origin\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        o.write(b);
        o.flush();
    }

    static String page(String key, String list) {
        return "<!doctype html><html lang=en><meta charset=utf-8><meta name=viewport content='width=device-width'><title>Voxle playlist</title><style>"
            + "body{margin:0;min-height:100vh;background:#1d2a52;color:#f1f4ff;font:18px/1.5 system-ui,sans-serif;display:grid;place-items:center}main{width:min(680px,92vw)}h1{font-size:34px;line-height:1.15;margin:0 0 8px}p{color:#aab7e2;margin:0 0 24px}#v{width:100%;aspect-ratio:16/9;background:#18234a}#v iframe{width:100%;height:100%}</style>"
            + "<main><h1 id=t>Reading your playlist</h1><p id=s>This takes a few seconds.</p><div id=v><div id=pl></div></div></main><script>"
            + "var sent=0,p,tries=0;function say(a,b){t.textContent=a;s.textContent=b}"
            + "function send(x,n){if(sent)return;sent=1;fetch('/ids?k=" + key + "',{method:'POST',body:x}).then(function(){n?say('Added '+n+(n==1?' song':' songs'),'You can go back to Minecraft now.'):say('This playlist can\\u2019t be read','Set it to Public or Unlisted on YouTube, then try again in Voxle.')},function(){say('Voxle stopped waiting','Paste the link in Voxle again.')})}"
            + "function look(){var l=p&&p.getPlaylist&&p.getPlaylist();if(l&&l.length)return send(l.join(','),l.length);if(++tries>60)return send('!',0);setTimeout(look,300)}"
            + "function onYouTubeIframeAPIReady(){p=new YT.Player('pl',{width:680,height:382,playerVars:{listType:'playlist',list:'" + list.replaceAll("[^\\w-]", "") + "',origin:location.origin},events:{onReady:look}})}"
            + "</script><script src='https://www.youtube.com/iframe_api' onerror=\"say('YouTube can\\u2019t be reached','Check your connection and try again.')\"></script>";
    }
}
