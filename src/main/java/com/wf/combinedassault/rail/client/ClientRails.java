package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.RailChange;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.net.RailNetwork;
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
            BedModel.reload(map);
            for (int edge = 0; edge < map.net().edgeLimit(); edge++) {
                if (map.net().isLive(edge) && map.kind(edge) == TrackKind.RAILS) {
                    BedModel.redraw(map.path(edge));
                }
            }
        } else if (map() != null) {
            TrackPath gone = change.kind() == RailChange.Kind.REMOVE && map.kind(change.edge()) == TrackKind.RAILS ? map.path(change.edge()) : null;
            if (change.kind() == RailChange.Kind.UNMARK) {
                map.marks().stream().filter(mark -> mark.id() == change.edge() && mark.kind() == Mark.Kind.BUFFER).findAny()
                        .ifPresent(mark -> BufferWreck.gone(level, map.leaving(RailNetwork.end(mark.edge(), mark.rising()))));
            }
            change.apply(map);
            switch (change.kind()) {
                case REMOVE, DAMAGE, REPAIR -> TrackRenderer.forget(change.edge());
                case SUPPLY -> TrackRenderer.supplied(change.edge());
                default -> {
                }
            }
            switch (change.kind()) {
                case LAY -> {
                    TrackRenderer.relaid();
                    if (change.track() == TrackKind.RAILS) {
                        BedModel.laid(TrackPath.fromBytes(change.data()));
                    }
                }
                case REMOVE -> {
                    TrackRenderer.relaid();
                    if (gone != null) {
                        BedModel.reload(map);
                        BedModel.redraw(gone);
                    }
                }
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
