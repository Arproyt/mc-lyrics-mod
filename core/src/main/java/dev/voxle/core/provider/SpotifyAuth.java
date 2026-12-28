package dev.voxle.core.provider;

import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Spotify Authorization Code flow with PKCE. There is no client secret. The refresh token is kept outside the
 * Minecraft folder, readable only by the current user, so sharing a modpack or log cannot leak it.
 */
final class SpotifyAuth {
    static final int PORT = 43821;
    static final String REDIRECT = "http://127.0.0.1:" + PORT + "/callback";
    private static final String SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing playlist-read-private playlist-read-collaborative";
    private static final long LOGIN_TIMEOUT_MS = 180000;

    private final String accountsUrl;
    private final Path tokenFile;
    private String clientId = "";
    private String refreshToken;
    private String accessToken;
    private long expiresAt;
    private volatile ServerSocket server;

    static final class LoginException extends IOException {
        LoginException(String m) { super(m); }
    }

    SpotifyAuth(String accountsUrl, Path tokenFile) {
        this.accountsUrl = accountsUrl;
        this.tokenFile = tokenFile;
        if (Files.isRegularFile(tokenFile)) try {
            Map<String, Object> m = Json.parseObject(Files2.read(tokenFile));
            clientId = Json.str(m, "clientId");
            refreshToken = Json.str(m, "refreshToken");
        } catch (IOException | RuntimeException e) { Log.info("Stored Spotify login is unreadable; please connect again"); }
    }

    synchronized boolean loggedIn() { return refreshToken != null; }

    synchronized void logout() {
        refreshToken = accessToken = null;
        try { Files.deleteIfExists(tokenFile); } catch (IOException e) { Log.warn("Could not delete the Spotify login", e); }
    }

    private static String random(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    void cancelLogin() {
        ServerSocket s = server;
        if (s != null) try { s.close(); } catch (IOException ignored) { /* already closed */ }
    }

    /** Runs the whole browser login. Blocks for up to three minutes; call from a background thread. */
    void login(String id, SpotifyProvider.Browser browser) throws IOException {
        String verifier = random(48), state = random(16), challenge;
        try { challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        String code = null;
        try (ServerSocket ss = new ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"))) {
            server = ss;
            browser.open(accountsUrl + "/authorize?" + Http.form("client_id", id, "response_type", "code", "redirect_uri", REDIRECT, "scope", SCOPES, "state", state, "code_challenge_method", "S256", "code_challenge", challenge));
            long deadline = System.currentTimeMillis() + LOGIN_TIMEOUT_MS;
            while (code == null) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) throw new LoginException("Spotify login timed out");
                ss.setSoTimeout((int) left);
                try (Socket s = ss.accept()) {
                    s.setSoTimeout(5000);
                    code = handle(s, state);
                } catch (java.net.SocketTimeoutException e) { /* loop checks the deadline */ }
            }
        } catch (java.net.BindException e) {
            throw new LoginException("Port " + PORT + " is in use, so Spotify login can't finish");
        } catch (java.net.SocketException e) {
            throw new LoginException("Spotify login was cancelled");
        } finally { server = null; }
        token(id, Http.form("grant_type", "authorization_code", "code", code, "redirect_uri", REDIRECT, "client_id", id, "code_verifier", verifier));
    }

    private String handle(Socket s, String state) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
        String line = r.readLine();
        if (line == null) return null;
        String[] p = line.split(" ");
        boolean ours = p.length > 1 && p[0].equals("GET") && p[1].startsWith("/callback?");
        Map<String, String> q = ours ? Http.parseQuery(p[1].substring(10)) : Collections.<String, String>emptyMap();
        boolean valid = ours && state.equals(q.get("state"));
        String message = !valid ? "Not found" : q.containsKey("code") ? "Spotify is connected. You can go back to Minecraft." : "Spotify was not connected. You can close this page.";
        byte[] body = ("<!doctype html><meta charset=utf-8><title>Voxle</title><body style='background:#0b0c0d;color:#f2f4f0;font:18px system-ui;display:grid;place-items:center;height:90vh'>" + message).getBytes(StandardCharsets.UTF_8);
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + (valid ? "200 OK" : "404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        o.write(body);
        o.flush();
        if (!valid) return null; // favicon requests and forged callbacks
        if (!q.containsKey("code")) throw new LoginException("Spotify access was declined");
        return q.get("code");
    }

    private synchronized void token(String id, String form) throws IOException {
        Map<String, String> h = new LinkedHashMap<String, String>();
        h.put("Content-Type", "application/x-www-form-urlencoded");
        Http.Response r = Http.request("POST", accountsUrl + "/api/token", h, form.getBytes(StandardCharsets.UTF_8));
        if (r.status == 400 || r.status == 401) {
            logout();
            throw new LoginException("Spotify rejected the login. Check the Client ID and connect again");
        }
        if (!r.ok()) throw new IOException("Spotify login answered " + r.status);
        Object j = Json.parse(r.text());
        accessToken = Json.str(j, "access_token");
        expiresAt = System.currentTimeMillis() + (long) Json.num(j, 3600, "expires_in") * 1000;
        String rt = Json.str(j, "refresh_token");
        clientId = id;
        if (rt != null && !rt.equals(refreshToken)) { refreshToken = rt; store(); }
    }

    synchronized String accessToken(boolean forceRefresh) throws IOException {
        if (refreshToken == null) throw new LoginException("Spotify is not connected");
        if (forceRefresh || accessToken == null || System.currentTimeMillis() > expiresAt - 60000)
            token(clientId, Http.form("grant_type", "refresh_token", "refresh_token", refreshToken, "client_id", clientId));
        return accessToken;
    }

    private void store() throws IOException {
        Files.createDirectories(tokenFile.getParent());
        if (!Files.exists(tokenFile)) Files.createFile(tokenFile);
        restrict(tokenFile); // before the secret is written
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("clientId", clientId);
        m.put("refreshToken", refreshToken);
        Files.write(tokenFile, Json.write(m).getBytes(StandardCharsets.UTF_8));
    }

    private static void restrict(Path p) throws IOException {
        PosixFileAttributeView posix = Files.getFileAttributeView(p, PosixFileAttributeView.class);
        if (posix != null) { posix.setPermissions(PosixFilePermissions.fromString("rw-------")); return; }
        AclFileAttributeView acl = Files.getFileAttributeView(p, AclFileAttributeView.class);
        if (acl != null) acl.setAcl(Collections.singletonList(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(p)).setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
    }
}
