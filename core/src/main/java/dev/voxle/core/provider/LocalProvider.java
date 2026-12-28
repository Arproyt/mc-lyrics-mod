package dev.voxle.core.provider;

import dev.voxle.core.Settings;
import dev.voxle.core.audio.AudioEngine;
import dev.voxle.core.audio.PcmSink;
import dev.voxle.core.library.Library;
import dev.voxle.core.model.RepeatMode;
import dev.voxle.core.model.Track;
import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Plays files from the user's computer through the built-in audio engine. */
public final class LocalProvider implements MusicProvider, AudioEngine.Listener {
    public interface Messages { void show(String text); }
    /** Turns a song that isn't a file here into one. */
    public interface Loader { void load(Track t, Loaded then); }
    public interface Loaded { void done(File f, String error); }
    private volatile Loader loader;
    private volatile boolean loading;
    public void setLoader(Loader l) { loader = l; }
    /** True while the current song is on its way from the internet. */
    public boolean loading() { return loading; }

    private final Settings settings;
    private final Messages messages;
    private final AudioEngine engine;
    private final PlayQueue queue = new PlayQueue(new Random());
    private volatile Track track;
    private volatile List<Track> upcoming = Collections.emptyList();
    private volatile int queueIndex = -1;
    private long token;
    private int failures;
    private volatile boolean ended;
    private volatile File file;
    /** The file being played, or null while a song is still loading. */
    public File file() { return file; }
    /** The song after this one, or null at the end of the queue. */
    public Track upNext() { List<Track> l = upcoming; int i = queueIndex + 1; return i > 0 && i < l.size() ? l.get(i) : null; }

    public LocalProvider(Settings settings, PcmSink sink, Messages messages) {
        this.settings = settings;
        this.messages = messages;
        this.engine = new AudioEngine(sink, this);
        engine.setVolume(settings.volume);
        engine.setEffects(settings.effects());
    }

    /** Call after changing speed, pitch, reverb or equalizer settings. */
    public void applyEffects() {
        settings.changed();
        engine.setEffects(settings.effects());
    }

    @Override public String id() { return Library.LOCAL; }
    @Override public String displayName() { return "Voxle"; }
    @Override public boolean allowsOutsideLyrics() { return true; }
    @Override public double positionMs() { return loading ? 0 : engine.positionMs(); }
    public float level() { return engine.level(); }
    public float bass() { return engine.bass(); }
    public void spectrum(float[] out) { engine.spectrum(out); }
    public List<Track> queue() { return upcoming; }
    public int queueIndex() { return queueIndex; }

    /** Total duration in ms of the current track and all upcoming queued tracks. */
    public long remainingQueueDurationMs() {
        List<Track> q = upcoming;
        int cur = Math.max(0, queueIndex);
        long total = 0;
        for (int i = cur; i < q.size(); i++) {
            long d = q.get(i).durationMs;
            if (d > 0) total += d;
        }
        return total;
    }

    private volatile boolean stopAfterTrack;
    public boolean stopAfterTrack() { return stopAfterTrack; }
    public void setStopAfterTrack(boolean on) { stopAfterTrack = on; }

    @Override public PlayState state() {
        Track t = track;
        if (t == null) return new PlayState(null, false, 0, settings.shuffle, repeat(), settings.volume, false, true, true);
        long d = loading ? 0 : engine.durationMs();
        return new PlayState(t, !loading && engine.isPlaying(), d > 0 ? d : t.durationMs, settings.shuffle, repeat(), settings.volume, true, true, true);
    }

    private RepeatMode repeat() {
        RepeatMode[] modes = RepeatMode.values();
        int idx = Math.max(0, Math.min(modes.length - 1, settings.repeat));
        return modes[idx];
    }

    @Override public void setActive(boolean active) { if (!active) engine.pause(); }

    public synchronized void playAll(List<Track> tracks, int start) {
        if (tracks.isEmpty()) return;
        failures = 0;
        queue.set(tracks, start, settings.shuffle);
        start(queue.current());
    }

    public synchronized void playNext(Track t) {
        queue.playNext(t);
        if (track == null) start(queue.current());
        publish();
    }

    public synchronized void addLast(Track t) {
        queue.addLast(t);
        if (track == null) start(queue.current());
        publish();
    }

    public synchronized void removeAt(int i) { queue.removeAt(i); publish(); }
    public synchronized void clearUpcoming() { queue.clearUpcoming(); publish(); }

    public synchronized void jumpTo(int index) { failures = 0; start(queue.jump(index)); }

    private void start(Track t) {
        if (t == null) return;
        if (!settings.keepEffects && track != null && !t.equals(track)) { // these settings were for one song only
            settings.speed = 1;
            settings.pitch = 0;
            settings.reverbOn = false;
            applyEffects();
        }
        track = t;
        ended = false;
        publish();
        final long mine = ++token;
        loading = false;
        if (t.provider.equals(Library.LOCAL) || loader == null) { file = new File(t.uri); engine.play(file, mine, 0, true); return; }
        file = null;
        loading = wanted = true;
        engine.pause();
        loader.load(t, new Loaded() {
            @Override public void done(File f, String error) {
                synchronized (LocalProvider.this) {
                    if (mine != token) return;
                    loading = false;
                    if (f == null) onError(mine, error); else { file = f; engine.play(f, mine, 0, wanted); }
                }
            }
        });
    }

    /** Whether a song that is still loading should start once it is here. */
    private boolean wanted;

    private void publish() {
        upcoming = Collections.unmodifiableList(queue.tracks());
        queueIndex = queue.index();
    }

    @Override public synchronized void play() {
        if (track == null) return;
        wanted = true;
        if (ended) start(track); else if (!loading) engine.resume();
    }

    @Override public void pause() { wanted = false; engine.pause(); }
    @Override public synchronized void next() { failures = 0; start(queue.next(repeat(), true)); }

    @Override public synchronized void previous() {
        if (track != null && engine.positionMs() > 3000 && !ended) { engine.seek(0); return; }
        start(queue.previous(repeat()));
    }

    @Override public synchronized void seek(long ms) { if (!ended && !loading) engine.seek(ms); }

    @Override public void setVolume(float v) {
        settings.volume = Math.max(0, Math.min(1, v));
        settings.changed();
        engine.setVolume(settings.volume * duck);
    }

    private volatile float duck = 1;
    /** Turns the music down for a moment without touching the volume the user chose. */
    public void duck(float f) { if (f == duck) return; duck = f; engine.setVolume(settings.volume * f); }

    @Override public synchronized void setShuffle(boolean on) {
        settings.shuffle = on;
        settings.changed();
        queue.setShuffle(on);
        publish();
    }

    @Override public void setRepeat(RepeatMode m) {
        settings.repeat = m.ordinal();
        settings.changed();
    }

    @Override public synchronized void onFinished(long finished) {
        if (finished != token) return; // the user already chose something else
        failures = 0;
        if (stopAfterTrack) {
            stopAfterTrack = false;
            ended = true;
            messages.show("Stopped after track as scheduled");
            return;
        }
        Track n = queue.next(repeat(), false);
        if (n != null) start(n); else ended = true;
    }

    @Override public synchronized void onError(long failed, String message) {
        if (failed != token) return;
        messages.show(message);
        ended = true;
        // Skip past a broken file, but never loop forever through a folder of them.
        if (++failures < Math.min(5, upcoming.size())) start(queue.next(RepeatMode.OFF, true));
    }

    @Override public void close() { engine.close(); }
}
