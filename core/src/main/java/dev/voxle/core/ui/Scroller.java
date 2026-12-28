package dev.voxle.core.ui;

/** Where a scrolling area is and where it is heading. Moved by the render thread at the game's own frame rate. */
final class Scroller {
    volatile float target, pos, max;
    /** Bumped whenever the target moves, so stale hover states and strips can be told apart. */
    volatile int moves;

    void by(float units) { to(target + units); }
    void to(float v) { v = Math.max(0, Math.min(max, v)); if (v != target) { target = v; moves++; } }
    void jump(float v) { target = pos = Math.max(0, v); speed = 0; moves++; }
    boolean moving() { return Math.abs(target - pos) > 0.25f; }

    private float speed;

    /** A soft spring that never overshoots: it starts gently, keeps its momentum between turns of the wheel and settles without a jolt. Independent of the frame rate. */
    void step(float dt, float rate) {
        float t = Math.max(0, Math.min(max, target));
        if (t != target) target = t;
        float d = pos - t;
        if (rate <= 0 || Math.abs(d) < 0.25f && Math.abs(speed) < 12) { pos = t; speed = 0; return; }
        float w = 17 * Math.max(0.4f, rate), q = (speed + w * d) * dt, e = (float) Math.exp(-w * dt);
        speed = (speed - w * q) * e;
        float to = t + (d + q) * e;
        if (to < 0 || to > max) { to = Math.max(0, Math.min(max, to)); speed = 0; }
        pos = to;
    }
}
