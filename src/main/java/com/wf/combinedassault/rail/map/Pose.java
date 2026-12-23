package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.geom.TrackSample;

/** A point track can start from; heading from +X toward +Z, grade = dy/ds. */
public record Pose(double x, double y, double z, double heading, double grade) {

    public static Pose of(TrackSample s) {
        return new Pose(s.x, s.y, s.z, s.heading, s.grade);
    }

    public Pose turned() {
        return new Pose(x, y, z, Math.IEEEremainder(heading + Math.PI, 2 * Math.PI), -grade);
    }
}
