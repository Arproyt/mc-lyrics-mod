package dev.voxle.core.provider;

import dev.voxle.core.model.RepeatMode;
import dev.voxle.core.model.Track;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Ordered play queue with shuffle and repeat. Not thread-safe; LocalProvider guards it. */
public final class PlayQueue {
    private final Random random;
    private List<Track> original = new ArrayList<Track>();
    private List<Track> order = new ArrayList<Track>();
    private int index = -1;
    private boolean shuffle;

    public PlayQueue(Random random) { this.random = random; }

    public void set(List<Track> tracks, int start, boolean shuffleOn) {
        original = new ArrayList<Track>(tracks);
        shuffle = shuffleOn;
        order = new ArrayList<Track>(tracks);
        index = tracks.isEmpty() ? -1 : Math.max(0, Math.min(tracks.size() - 1, start));
        if (shuffle) shuffleAroundCurrent();
    }

    private void shuffleAroundCurrent() {
        if (index < 0) return;
        Track cur = order.remove(index);
        Collections.shuffle(order, random);
        order.add(0, cur);
        index = 0;
    }

    public void setShuffle(boolean on) {
        if (on == shuffle) return;
        shuffle = on;
        if (index < 0) return;
        if (on) shuffleAroundCurrent();
        else {
            Track cur = current();
            order = new ArrayList<Track>(original);
            index = Math.max(0, order.indexOf(cur));
        }
    }

    public Track current() { return index >= 0 && index < order.size() ? order.get(index) : null; }

    /** Advances and returns the next track, or null at the end. A manual skip ignores repeat-one. */
    public Track next(RepeatMode repeat, boolean manual) {
        if (index < 0) return null;
        if (repeat == RepeatMode.ONE && !manual) return current();
        if (index + 1 < order.size()) { index++; return current(); }
        if (repeat == RepeatMode.OFF) return null;
        if (shuffle && order.size() > 1) {
            Track last = current();
            Collections.shuffle(order, random);
            if (order.get(0).equals(last)) Collections.swap(order, 0, order.size() - 1);
        }
        index = 0;
        return current();
    }

    public Track previous(RepeatMode repeat) {
        if (index < 0) return null;
        if (index > 0) index--;
        else if (repeat == RepeatMode.ALL) index = order.size() - 1;
        return current();
    }

    public void playNext(Track t) {
        order.add(index + 1, t);
        original.add(original.isEmpty() ? 0 : Math.min(original.size(), original.indexOf(current()) + 1), t);
        if (index < 0) index = 0;
    }

    public void addLast(Track t) {
        order.add(t);
        original.add(t);
        if (index < 0) index = 0;
    }

    /** Removes an entry other than the one playing. */
    public void removeAt(int i) {
        if (i < 0 || i >= order.size() || i == index) return;
        original.remove(order.remove(i));
        if (i < index) index--;
    }

    public void clearUpcoming() {
        while (order.size() > index + 1) original.remove(order.remove(order.size() - 1));
    }

    public Track jump(int i) {
        if (i < 0 || i >= order.size()) return null;
        index = i;
        return current();
    }

    public List<Track> tracks() { return new ArrayList<Track>(order); }
    public int index() { return index; }
}
