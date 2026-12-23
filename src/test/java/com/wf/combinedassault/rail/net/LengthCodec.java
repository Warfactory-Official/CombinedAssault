package com.wf.combinedassault.rail.net;

import com.wf.combinedassault.rail.geom.TrackShape;

import java.nio.ByteBuffer;

final class LengthCodec implements RailNetwork.ShapeCodec {

    @Override
    public byte[] write(TrackShape s) {
        return ByteBuffer.allocate(8).putDouble(s.length()).array();
    }

    @Override
    public TrackShape read(byte[] b) {
        if (b.length != 8) {
            throw new IllegalArgumentException("shape bytes: " + b.length);
        }
        return new StraightShape(ByteBuffer.wrap(b).getDouble());
    }
}
