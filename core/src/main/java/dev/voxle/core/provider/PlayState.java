package dev.voxle.core.provider;

import dev.voxle.core.model.RepeatMode;
import dev.voxle.core.model.Track;

/** Immutable snapshot of what a provider is doing and which controls it supports right now. */
public final class PlayState {
    public static final PlayState IDLE = new PlayState(null, false, 0, false, RepeatMode.OFF, 1, false, false, false);

    public final Track track;
    public final boolean playing;
    public final long durationMs;
    public final boolean shuffle;
    public final RepeatMode repeat;
    public final float volume;
    public final boolean canSeek, canSetVolume, canSetModes;

    public PlayState(Track track, boolean playing, long durationMs, boolean shuffle, RepeatMode repeat, float volume, boolean canSeek, boolean canSetVolume, boolean canSetModes) {
        this.track = track;
        this.playing = playing;
        this.durationMs = durationMs;
        this.shuffle = shuffle;
        this.repeat = repeat;
        this.volume = volume;
        this.canSeek = canSeek;
        this.canSetVolume = canSetVolume;
        this.canSetModes = canSetModes;
    }
}
