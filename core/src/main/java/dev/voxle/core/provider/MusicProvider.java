package dev.voxle.core.provider;

import dev.voxle.core.model.RepeatMode;

/**
 * A source of playback. Implementations must return quickly from every method: network and process work
 * belongs on their own threads. Add a new service by implementing this and registering it in Voxle.
 */
public interface MusicProvider {
    String id();
    String displayName();
    PlayState state();
    double positionMs();

    /** Called when this provider becomes, or stops being, the one the player controls. */
    void setActive(boolean active);

    void play();
    void pause();
    void next();
    void previous();
    void seek(long ms);
    void setVolume(float volume);
    void setShuffle(boolean on);
    void setRepeat(RepeatMode mode);

    /** False when the service's terms do not allow showing lyrics from elsewhere beside its content. */
    boolean allowsOutsideLyrics();

    void close();
}
