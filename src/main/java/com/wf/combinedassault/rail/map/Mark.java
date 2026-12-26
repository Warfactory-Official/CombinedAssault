package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.net.RailNetwork;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * A signal, stop or substation beside the track, for trains going toward higher chainage ({@code rising}) or lower; {@code post} is its packed block position.
 * A buffer stop has none and closes the end trains going that way come to. {@code limit}: trains a stop takes at once, 0 for any number;
 * blocks of a monorail pillar, {@code post} the top one.
 */
public record Mark(int id, Kind kind, int edge, double at, boolean rising, String name, long post, int limit) {

    /** {@code CHAIN}: opens only with the way through to the next plain signal. */
    public enum Kind { STOP, SIGNAL, CHAIN, SUBSTATION, BUFFER, PILLAR }

    private static final long NO_POST = Long.MIN_VALUE;

    /** {@code end}: an edge end of the network, {@code at} its chainage. */
    public static Mark buffer(int end, double at) {
        return new Mark(0, Kind.BUFFER, RailNetwork.edgeOf(end), at, RailNetwork.atTo(end), "", NO_POST, 0);
    }

    public boolean signal() {
        return kind == Kind.SIGNAL || kind == Kind.CHAIN;
    }

    Mark on(int newEdge, double newAt) {
        return new Mark(id, kind, newEdge, newAt, rising, name, post, limit);
    }

    Mark withId(int newId) {
        return new Mark(newId, kind, edge, at, rising, name, post, limit);
    }

    public Mark withLimit(int newLimit) {
        return new Mark(id, kind, edge, at, rising, name, post, newLimit);
    }

    void write(DataOutputStream out) throws IOException {
        out.writeInt(id);
        out.writeByte(kind.ordinal());
        out.writeInt(edge);
        out.writeDouble(at);
        out.writeBoolean(rising);
        out.writeUTF(name);
        out.writeLong(post);
        out.writeInt(limit);
    }

    static Mark read(DataInputStream in) throws IOException {
        return new Mark(in.readInt(), Kind.values()[in.readUnsignedByte()], in.readInt(), in.readDouble(), in.readBoolean(), in.readUTF(),
                in.readLong(), in.readInt());
    }

    byte[] toBytes() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            write(new DataOutputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    static Mark fromBytes(byte[] data) {
        try {
            return read(new DataInputStream(new ByteArrayInputStream(data)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
