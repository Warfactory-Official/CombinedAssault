package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.map.RailChange;
import com.wf.combinedassault.rail.map.RailMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/** The current dimension's railway as the server last sent it. */
public final class ClientRails {

    private static ClientLevel level;
    private static RailMap map;

    private ClientRails() {
    }

    /** Null until the server's snapshot of this dimension arrived. */
    public static RailMap map() {
        return level == Minecraft.getInstance().level ? map : null;
    }

    public static void apply(RailChange change) {
        if (change.kind() == RailChange.Kind.ALL) {
            level = Minecraft.getInstance().level;
            map = change.apply(null);
            TrackRenderer.clear();
        } else if (map() != null) {
            change.apply(map);
            switch (change.kind()) {
                case REMOVE, DAMAGE, REPAIR, SUPPLY -> TrackRenderer.forget(change.edge());
                default -> {
                }
            }
            switch (change.kind()) {
                case LAY, REMOVE -> TrackRenderer.relaid();
                case DAMAGE, REPAIR, SWITCH, SET -> TrackRenderer.forgetSwitches();
                default -> {
                }
            }
            switch (change.kind()) {
                case REMOVE, DAMAGE, UNMARK -> TrackRenderer.forgetBuffers();
                default -> {
                }
            }
        }
    }
}
