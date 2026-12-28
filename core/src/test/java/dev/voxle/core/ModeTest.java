package dev.voxle.core;

import static org.junit.Assert.*;

import dev.voxle.core.model.DisplayMode;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Bed Wars mode, and the move from the old name. */
public class ModeTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    @Test public void bedWarsModeComesAndGoesByItself() throws Exception {
        Path dir = tmp.getRoot().toPath().resolve("voxle");
        Voxle app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        app.setMode(DisplayMode.SKY);
        app.game(false, true);
        assertFalse("a hit outside Bed Wars changes nothing", app.fighting());
        app.game(true, false);
        assertEquals(DisplayMode.BEDWARS, app.mode());
        app.game(true, true);
        assertTrue(app.fighting());
        app.game(false, false);
        assertEquals("a short gap doesn't end it", DisplayMode.BEDWARS, app.mode());
        Thread.sleep(4100);
        app.game(false, false);
        assertEquals("back to what was chosen before", DisplayMode.SKY, app.mode());
        app.game(true, false);
        app.setMode(DisplayMode.PLAYER);
        app.game(true, false);
        assertEquals("the player's own choice wins", DisplayMode.PLAYER, app.mode());
        app.close();
        app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        app.settings.bedAuto = false;
        app.game(true, false);
        assertEquals(DisplayMode.PLAYER, app.mode());
        app.close();
    }

    @Test public void oldDataIsCopiedOnceAndLeftAlone() throws Exception {
        Path root = tmp.getRoot().toPath(), dir = root.resolve("voxle"), old = root.resolve("skysong");
        TestApp.wav(old.resolve("music/A - B.wav"), 31, 8000, 200);
        Files.createDirectories(old.resolve("themes"));
        Files.write(old.resolve("themes/mine.json"), "{\"skysongTheme\":1,\"name\":\"Mine\"}".getBytes("UTF-8"));
        Files.write(old.resolve("settings.json"), "{\"volume\":0.31,\"theme\":\"sakura\",\"minSeconds\":0}".getBytes("UTF-8"));
        Voxle.Endpoints e = TestApp.offline(dir);
        Files.createDirectories(e.oldSecretsDir);
        Files.write(e.oldSecretsDir.resolve("spotify.json"), "{}".getBytes("UTF-8"));
        Platform fresh = TestApp.platform(dir);
        Files.delete(dir.resolve("settings.json")); // the helper writes one
        Voxle app = new Voxle(fresh, new TestApp.FakeSink(1), e);
        assertEquals(0.31f, app.settings.volume, 0.001);
        assertEquals("a theme somebody chose stays", "sakura", app.settings.theme);
        assertTrue(Files.exists(dir.resolve("themes/mine.json")) && Files.exists(e.secretsDir.resolve("spotify.json")) && Files.exists(old.resolve("settings.json")));
        TestApp.await("songs are found where they were", 6000, () -> app.library.tracks().size() == 1);
        app.settings.volume = 0.5f;
        app.settings.changed();
        app.close();
        Voxle again = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        assertEquals("not copied a second time", 0.5f, again.settings.volume, 0.001);
        again.close();
    }
}
