package dev.voxle.core.provider;

import static org.junit.Assert.*;

import dev.voxle.core.*;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class OnlineTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void youtubeSearchAndPlaylists() throws Exception {
        try (MockServer web = new MockServer()) {
            Voxle.Endpoints e = TestApp.offline(tmp.getRoot().toPath());
            e.youtubeApi = web.url() + "/yt"; e.youtubeSite = web.url();
            Voxle app = new Voxle(TestApp.platform(tmp.getRoot().toPath()), new TestApp.FakeSink(1), e);
            List<Track> got = new ArrayList<>();
            String[] err = {null};
            YouTube.Callback cb = (t, x) -> { got.clear(); got.addAll(t); err[0] = x == null ? "" : x; };
            app.youtube.search("hello", cb);
            TestApp.await("no key", 3000, () -> err[0] != null);
            assertTrue(err[0].contains("key"));

            web.replies.put("GET /oembed", "{\"title\":\"Band - Tune [Official Video]\",\"author_name\":\"BandVEVO\"}");
            app.youtube.search("https://youtu.be/dQw4w9WgXcQ", cb);
            TestApp.await("link without a key", 3000, () -> got.size() == 1);
            assertEquals("Tune", got.get(0).title);
            assertEquals("Band", got.get(0).artist);

            app.settings.youtubeKey = "AIzaSyTESTTESTTESTTESTTEST";
            web.replies.put("GET /yt/search", "{\"items\":[{\"id\":{\"videoId\":\"aaaaaaaaaaa\"},\"snippet\":{\"title\":\"It&#39;s Us\",\"channelTitle\":\"Duo - Topic\"}}]}");
            web.replies.put("GET /yt/videos", "{\"items\":[{\"id\":\"aaaaaaaaaaa\",\"contentDetails\":{\"duration\":\"PT1H2M3S\"}}]}");
            app.youtube.search("us", cb);
            TestApp.await("search", 3000, () -> got.size() == 1 && got.get(0).title.equals("It's Us"));
            assertEquals("Duo", got.get(0).artist);
            assertEquals(3723000, got.get(0).durationMs);
            assertFalse("the key never appears in an address", web.saw("AIza"));

            web.replies.put("GET /yt/playlists", "{\"items\":[{\"snippet\":{\"title\":\"Mine\",\"channelTitle\":\"Me\"},\"contentDetails\":{\"itemCount\":2}}]}");
            web.replies.put("GET /yt/playlistItems", "{\"items\":[{\"snippet\":{\"title\":\"X\",\"videoOwnerChannelTitle\":\"Y\",\"thumbnails\":{\"default\":{}},\"resourceId\":{\"videoId\":\"aaaaaaaaaaa\"}}},{\"snippet\":{\"title\":\"Deleted video\",\"thumbnails\":{},\"resourceId\":{\"videoId\":\"bbbbbbbbbbb\"}}}]}");
            app.add("https://www.youtube.com/playlist?list=PL1234567890abcdef", (p, o) -> {});
            TestApp.await("playlist", 3000, () -> app.youtube.linked().get(0).tracks.size() == 1);
            assertEquals("Mine", app.youtube.linked().get(0).title);
            assertEquals("https://music.youtube.com/watch?v=aaaaaaaaaaa&list=PL1", YouTube.page(got.get(0), "PL1"));

            web.replies.put("GET /yt/search", new String[] {"403", "{\"error\":{\"errors\":[{\"reason\":\"quotaExceeded\"}]}}"});
            err[0] = null;
            app.youtube.search("other", cb);
            TestApp.await("quota", 3000, () -> err[0] != null);
            assertTrue(err[0], err[0].contains("daily limit"));
            app.close();
        }
    }

    @Test public void discordShowsAndClearsTheSong() throws Exception {
        List<String> frames = Collections.synchronizedList(new ArrayList<>());
        boolean[] closed = {false};
        Discord d = new Discord(() -> new Discord.Pipe() {
            ByteArrayInputStream reply = new ByteArrayInputStream(new byte[0]);
            @Override public void write(byte[] b) throws IOException {
                ByteBuffer q = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
                int op = q.getInt(), n = q.getInt();
                assertEquals(b.length - 8, n);
                frames.add(op + new String(b, 8, n, "UTF-8"));
                byte[] r = (op == 0 ? "{\"evt\":\"READY\"}" : "{}").getBytes();
                reply = new ByteArrayInputStream(ByteBuffer.allocate(8 + r.length).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(r.length).put(r).array());
            }
            @Override public void readFully(byte[] b) throws IOException { if (reply.read(b) != b.length) throw new EOFException(); }
            @Override public void close() { closed[0] = true; }
        });
        d.show("123456789012345678", new Discord.Song("Höme", "Artist", "", null, 1000, 5000));
        TestApp.await("song", 4000, () -> frames.size() == 2);
        assertEquals("0{\"v\":1,\"client_id\":\"123456789012345678\"}", frames.get(0));
        assertTrue(frames.get(1), frames.get(1).contains("\"type\":2") && frames.get(1).contains("Höme") && frames.get(1).contains("\"end\":5000"));
        d.show("123456789012345678", null);
        TestApp.await("cleared", 8000, () -> frames.size() == 3);
        assertFalse(frames.get(2).contains("activity\""));
        d.show(null, null);
        TestApp.await("disconnected", 4000, () -> closed[0]);
        d.close();
    }
}
