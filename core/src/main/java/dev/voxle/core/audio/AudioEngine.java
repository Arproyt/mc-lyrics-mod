package dev.voxle.core.audio;

import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Plays one source at a time on a dedicated thread. Every public method just queues a command, so callers
 * (including Minecraft's render thread) never block. A single thread owns the source and the output line,
 * which is what guarantees that two tracks can never sound at once.
 */
public final class AudioEngine {
    public interface Listener {
        /** Called on the audio thread. */
        void onFinished(long token);
        void onError(long token, String message);
    }

    private static final int BLOCK = 1024;
    private static final float PAUSE_FADE_SECONDS = 0.12f;
    private static final float VOLUME_FADE_SECONDS = 0.18f;

    private interface Command { void run() throws IOException; }

    private final LinkedBlockingQueue<Command> commands = new LinkedBlockingQueue<Command>();
    private final PcmSink sink;
    private final Listener listener;
    private final Thread thread;

    // Owned by the audio thread.
    private PcmSource source;
    private long token;
    private int openRate;
    private float gain;
    private boolean wantPlaying;
    /** Song position, in source frames, after the audio written so far. */
    private double songFrames;
    private final EffectChain chain = new EffectChain();
    private final Spectrum spectrum = new Spectrum();
    private final float[] pcm = new float[BLOCK * 2];
    private final byte[] bytes = new byte[BLOCK * 4];

    // Published to other threads.
    private volatile float volume = 0.7f;
    private volatile boolean closed;
    private volatile boolean playing;
    private volatile long durationMs;
    private volatile float level;
    private volatile Clock clock = new Clock(0, 0, 0);

    private static final class Clock {
        final double ms;
        final long nanos;
        /** Song milliseconds per real millisecond; 0 while paused. */
        final double speed;
        Clock(double ms, long nanos, double speed) { this.ms = ms; this.nanos = nanos; this.speed = speed; }
    }

    public AudioEngine(PcmSink sink, Listener listener) {
        this.sink = sink;
        this.listener = listener;
        thread = new Thread(new Runnable() { @Override public void run() { loop(); } }, "Voxle Audio");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY - 1);
        thread.start();
    }

    /** Opens and plays a file, replacing whatever was playing. The token is echoed to the listener. */
    public void play(final File file, final long newToken, final long startMs, final boolean startPlaying) {
        commands.add(new Command() {
            @Override public void run() {
                closeSource();
                token = newToken;
                try {
                    PcmSource s = Decoders.open(file);
                    long at = startMs > 0 ? s.seek(startMs) : 0;
                    if (openRate != s.sampleRate()) {
                        openRate = 0;
                        try { sink.open(s.sampleRate()); }
                        catch (IOException e) { s.close(); throw e; }
                        openRate = s.sampleRate();
                    } else sink.flush();
                    source = s;
                    chain.open(openRate);
                    spectrum.setSampleRate(openRate);
                    spectrum.reset();
                    songFrames = at * openRate / 1000.0;
                    durationMs = s.durationMs();
                    gain = 0;
                    setPlaying(startPlaying);
                    clock = new Clock(at, System.nanoTime(), 0);
                } catch (IOException | RuntimeException e) {
                    Log.warn("Could not play " + file, e);
                    setPlaying(false);
                    listener.onError(newToken, e.getMessage() == null ? "Could not play this file" : e.getMessage());
                }
            }
        });
    }

    public void resume() { commands.add(new Command() { @Override public void run() { if (source != null) setPlaying(true); } }); }
    public void pause() { commands.add(new Command() { @Override public void run() { setPlaying(false); } }); }

    public void stop() {
        commands.add(new Command() {
            @Override public void run() {
                closeSource();
                setPlaying(false);
                sink.flush();
                durationMs = 0;
                clock = new Clock(0, 0, 0);
            }
        });
    }

    public void seek(final long ms) {
        commands.add(new Command() {
            @Override public void run() throws IOException {
                if (source == null) return;
                long at = source.seek(ms);
                sink.flush();
                chain.reset();
                spectrum.reset();
                songFrames = at * openRate / 1000.0;
                gain = 0; // short fade-in avoids a click
                clock = new Clock(at, System.nanoTime(), 0);
            }
        });
    }

    /** Linear 0..1 slider value. Changes are ramped, never stepped. */
    public void setVolume(float v) { volume = Math.max(0, Math.min(1, v)); }

    /** Applies while playing, without a click. */
    public void setEffects(final Effects e) { commands.add(new Command() { @Override public void run() { chain.set(e); } }); }

    public boolean isPlaying() { return playing; }
    public long durationMs() { return durationMs; }

    /** Position of the audio being heard right now, interpolated between device updates. */
    public double positionMs() {
        Clock c = clock;
        double ms = c.ms + c.speed * Math.min(250, (System.nanoTime() - c.nanos) / 1e6);
        long d = durationMs;
        return d > 0 ? Math.min(ms, d) : ms;
    }

    /** Smoothed loudness 0..1, used by visuals. */
    public float level() { return playing ? level : 0; }

    /** Latest sub-bass / kick energy 0..1, used by beat-reactive visuals. */
    public float bass() { return playing ? spectrum.bass() : 0; }

    /** Copies the latest 12-band audio spectrum (0..1) into {@code out}. */
    public void spectrum(float[] out) {
        if (playing) spectrum.copy(out);
        else java.util.Arrays.fill(out, 0f);
    }

    /** Stops playback and releases the audio device. Safe to call more than once. */
    public void close() {
        closed = true;
        thread.interrupt();
        if (Thread.currentThread() != thread) {
            try { thread.join(1500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    private void setPlaying(boolean p) {
        wantPlaying = p;
        playing = p;
    }

    private void closeSource() {
        if (source == null) return;
        try { source.close(); } catch (IOException e) { Log.warn("Closing audio file failed", e); }
        source = null;
    }

    private void loop() {
        try {
            while (!closed) {
                boolean active = source != null && (wantPlaying || gain > 0);
                Command c = active ? commands.poll() : commands.poll(1, TimeUnit.SECONDS);
                if (c != null) {
                    try { c.run(); }
                    catch (IOException | RuntimeException e) { fail(e); }
                } else if (active) {
                    try { pump(); }
                    catch (IOException | RuntimeException e) { fail(e); }
                }
            }
        } catch (InterruptedException e) {
            // closing
        } finally {
            closeSource();
            sink.close();
            playing = false;
        }
    }

    private void fail(Exception e) {
        if (closed) return;
        Log.warn("Audio playback failed", e);
        closeSource();
        setPlaying(false);
        gain = 0;
        listener.onError(token, "Playback stopped: " + e.getMessage());
    }

    private void pump() throws IOException {
        int n = chain.read(source, pcm, BLOCK);
        if (n < 0) {
            long queued = sink.queuedFrames();
            if (queued > openRate / 50 && wantPlaying) { // let the tail play out; commands stay responsive
                publish(queued);
                try { Thread.sleep(5); } catch (InterruptedException e) { closed = true; }
                return;
            }
            closeSource();
            gain = 0;
            setPlaying(false);
            clock = new Clock(durationMs, 0, 0);
            listener.onFinished(token);
            return;
        }
        float target = wantPlaying ? volume * volume : 0; // squared: closer to perceived loudness
        float step = 1f / (openRate * (wantPlaying && gain > 0 ? VOLUME_FADE_SECONDS : PAUSE_FADE_SECONDS));
        float peak = 0;
        int o = 0;
        int used = n;
        for (int i = 0; i < n; i++) {
            gain = gain < target ? Math.min(target, gain + step) : Math.max(target, gain - step);
            for (int c = 0; c < 2; c++) {
                float raw = pcm[i * 2 + c];
                peak += raw * raw;
                int v = Math.round(raw * gain * 32767f);
                v = v > 32767 ? 32767 : v < -32768 ? -32768 : v;
                bytes[o++] = (byte) v;
                bytes[o++] = (byte) (v >> 8);
            }
            if (!wantPlaying && gain == 0) { used = i + 1; break; }
        }
        if (used > 0) {
            spectrum.analyze(pcm, used);
            float rms = Math.min(1, (float) Math.sqrt(peak / (used * 2)) * 2.6f);
            level += (rms - level) * (rms > level ? 0.5f : 0.12f);
        }
        sink.write(bytes, o);
        songFrames += used * chain.speed();
        if (!wantPlaying && gain == 0) {
            // Faded out: rewind to the last audible frame so resuming continues exactly from there.
            double at = songFrames * 1000 / openRate;
            source.seek((long) at);
            chain.reset();
            clock = new Clock(at, 0, 0);
        } else publish(sink.queuedFrames());
    }

    private void publish(long queued) {
        clock = new Clock(Math.max(0, songFrames - queued * chain.speed()) * 1000.0 / openRate, System.nanoTime(), wantPlaying ? chain.speed() : 0);
    }
}
