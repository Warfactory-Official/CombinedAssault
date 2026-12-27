package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.geom.TrackPath;

/** One change to a {@link RailMap}; {@code edge} is the node for {@link Kind#SWITCH} and {@link Kind#SET}, the mark for {@link Kind#UNMARK}; same map + same change = same map, edge ids included. */
public record RailChange(Kind kind, int edge, double from, double to, byte[] data) {

    public enum Kind { ALL, LAY, REMOVE, DAMAGE, REPAIR, SWITCH, SET, MARK, UNMARK, SUPPLY }

    private static final byte[] NONE = {};

    public static RailChange all(RailMap map) {
        return new RailChange(Kind.ALL, -1, 0, 0, map.toBytes());
    }

    public static RailChange lay(TrackPath path) {
        return lay(TrackKind.RAILS, path);
    }

    public static RailChange lay(TrackKind kind, TrackPath path) {
        return new RailChange(Kind.LAY, -1, kind.ordinal(), 0, path.toBytes());
    }

    public static RailChange remove(int edge) {
        return new RailChange(Kind.REMOVE, edge, 0, 0, NONE);
    }

    public static RailChange damage(int edge, double from, double to) {
        return new RailChange(Kind.DAMAGE, edge, from, to, NONE);
    }

    public static RailChange repair(int edge, double from, double to) {
        return new RailChange(Kind.REPAIR, edge, from, to, NONE);
    }

    public static RailChange throwSwitch(int node) {
        return new RailChange(Kind.SWITCH, node, 0, 0, NONE);
    }

    /** Leads the switch to {@code leg}, an edge end. */
    public static RailChange setSwitch(int node, int leg) {
        return new RailChange(Kind.SET, node, leg, 0, NONE);
    }

    public static RailChange mark(Mark mark) {
        return new RailChange(Kind.MARK, -1, 0, 0, mark.toBytes());
    }

    public static RailChange unmark(int mark) {
        return new RailChange(Kind.UNMARK, mark, 0, 0, NONE);
    }

    public static RailChange supply(int edge, Supply supply, boolean on) {
        return new RailChange(Kind.SUPPLY, edge, supply.ordinal(), on ? 1 : 0, NONE);
    }

    /** Of a {@link Kind#LAY}. */
    public TrackKind track() {
        return TrackKind.values()[(int) from];
    }

    /** {@code map}, changed; {@link Kind#ALL} => a new one. */
    public RailMap apply(RailMap map) {
        switch (kind) {
            case ALL -> {
                return RailMap.fromBytes(data);
            }
            case LAY -> {
                RailMap.Laid laid = map.lay(track(), TrackPath.fromBytes(data));
                if (laid.refusal() != null) {
                    throw new IllegalStateException("track refused: " + laid.refusal());
                }
            }
            case REMOVE -> map.remove(edge);
            case DAMAGE -> map.damage(edge, from, to);
            case REPAIR -> map.repair(edge, from, to);
            case SWITCH -> map.throwSwitch(edge);
            case SET -> map.net().setSwitch(edge, map.net().switchEnds(edge)[0], (int) from);
            case MARK -> map.mark(Mark.fromBytes(data));
            case UNMARK -> map.unmark(edge);
            case SUPPLY -> map.supply(edge, Supply.values()[(int) from], to == 1);
        }
        return map;
    }
}
