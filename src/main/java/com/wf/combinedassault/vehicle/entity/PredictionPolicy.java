package com.wf.combinedassault.vehicle.entity;

/** Whether the driver's client simulates the vehicle ahead of the server. */
final class PredictionPolicy {
    /** Lookahead of the client-terrain check: covers an RTT of unacked steps. */
    static final double TERRAIN_TICKS = 10;
    static final double NEIGHBOUR_REACH = 4;

    /**
     * @param terrainLoaded every chunk under the swept lookahead exists client-side (absent => the step flies through
     *                      what the server collides with)
     * @param neighbourInReach colliding body within {@link #NEIGHBOUR_REACH}; gap: none exist client-side, so server
     *                         contacts would correct every tick
     */
    record Facts(boolean settingOn, boolean predictable, boolean hasBody, boolean gone, boolean harnessed,
                 boolean onDeck, boolean carrierLinked, boolean towTractor, boolean towHitch,
                 boolean terrainLoaded, boolean neighbourInReach) {
        Facts withWorld(boolean terrainLoaded, boolean neighbourInReach) {
            return new Facts(settingOn, predictable, hasBody, gone, harnessed, onDeck, carrierLinked, towTractor,
                    towHitch, terrainLoaded, neighbourInReach);
        }
    }

    private PredictionPolicy() {
    }

    static boolean eligible(Facts f) {
        return f.settingOn() && f.predictable() && f.hasBody() && !f.gone() && !f.harnessed() && !f.onDeck()
                && !f.carrierLinked() && !f.towTractor() && !f.towHitch() && f.terrainLoaded() && !f.neighbourInReach();
    }
}
