package com.wf.combinedassault.render.animation.context;

/** Angles of a flail drum and its chains, degrees. A stopping drum runs out on a whole turn: its chains hang plumb. */
final class FlailSpin {

    private static final float RATE = 1200f;
    private static final float SPIN_UP = 1.5f;
    private static final float SPIN_DOWN = 2.0f;
    /** Spread of the hanging chains to either side. */
    private static final float HANG = 9f;

    private float ease;
    private float drum;
    /** Per second, while stopping. */
    private float slowing;

    void advance(boolean on, float seconds) {
        if (on) {
            slowing = 0;
            ease = Math.min(1, ease + seconds / SPIN_UP);
            drum = (drum + RATE * ease * seconds) % 360f;
            return;
        }
        if (ease <= 0) {
            return;
        }
        if (slowing == 0) {
            double run = Math.ceil((drum + RATE * ease * SPIN_DOWN / 2) / 360) * 360 - drum;
            slowing = (float) (RATE * ease * ease / (2 * run));
        }
        float left = Math.max(0, ease - slowing * seconds);
        drum = left == 0 ? 0 : (drum + RATE * (ease * ease - left * left) / (2 * slowing)) % 360f;
        ease = left;
    }

    float drum() {
        return drum;
    }

    /** @param phase of the chain's row round the drum */
    float chain(float phase) {
        return drum + ease * phase + (1 - ease) * HANG * (float) Math.sin(Math.toRadians(phase));
    }
}
