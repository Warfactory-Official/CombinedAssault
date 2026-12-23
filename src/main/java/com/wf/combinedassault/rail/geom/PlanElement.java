package com.wf.combinedassault.rail.geom;

/** One horizontal plan segment; length is horizontal (plan) arc length in blocks. */
public sealed interface PlanElement permits Straight, Arc, Easement {

    double length();
}
