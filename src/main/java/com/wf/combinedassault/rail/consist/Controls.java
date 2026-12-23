package com.wf.combinedassault.rail.consist;

/** Driver inputs for one step. */
public final class Controls {
    /** 0..1 */
    public double throttle;
    /** -1, 0 or 1 */
    public int reverser;
    /** 0..1 train air brake application */
    public double trainBrake;
    /** 0..1 direct brake on locomotives only */
    public double locoBrake;
    public boolean sand;
    /** Car whose driver works the brake pipe. */
    public int lead;
    /** Per car, share of its traction available; null => all of it. */
    public double[] output;
}
