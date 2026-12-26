package com.wf.combinedassault.rail.map;

/** Two rails on a bed, or a girder with the running surface inside it and the car below. */
public enum TrackKind {
    RAILS(25, 0.04, 0.36, 0.35),
    MONORAIL(30, 0.08, 0, 4.4 / 13.4);

    /** Girder, m: underside to running surface, height, half its width. */
    public static final double UNDERSIDE = 0.12;
    public static final int GIRDER = 2;
    public static final double HALF_GIRDER = 1;

    public final double minRadius;
    public final double maxGrade;
    /** Wheels run this far above the path's line. */
    public final double railTop;
    /** Bogie centres from the car's middle, share of its length. */
    public final double bogies;

    TrackKind(double minRadius, double maxGrade, double railTop, double bogies) {
        this.minRadius = minRadius;
        this.maxGrade = maxGrade;
        this.railTop = railTop;
        this.bogies = bogies;
    }
}
