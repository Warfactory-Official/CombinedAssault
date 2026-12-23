package com.wf.combinedassault.rail.net;

import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.geom.TrackShape;

final class StraightShape implements TrackShape {

    private final double length;

    StraightShape(double length) {
        this.length = length;
    }

    @Override
    public double length() {
        return length;
    }

    @Override
    public void sample(double chainage, TrackSample out) {
        double c = Math.max(0.0, Math.min(length, chainage));
        out.x = c;
        out.y = 0.0;
        out.z = 0.0;
        out.heading = 0.0;
        out.grade = 0.0;
        out.curvature = 0.0;
        out.cant = 0.0;
    }
}
