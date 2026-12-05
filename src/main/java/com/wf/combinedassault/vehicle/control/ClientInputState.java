package com.wf.combinedassault.vehicle.control;

public final class ClientInputState {

    /** UAV: FREE_CAMERA toggles (mouse turns the camera, heading held); other vehicles: held. */
    public boolean freeCamera;
    public boolean uavFreeLook;
    public float playerYRotO;
    public long seatSwitchedAt;
    /** Alt + wheel nozzle steps pending, one per input tick: + up, - down. */
    public int nozzleSteps;
    /** Client tick input seq, monotonic across vehicles. */
    public int nextSeq;

    /** Leaving a vehicle; {@link #nextSeq} stays monotonic. */
    public void reset() {
        freeCamera = false;
        uavFreeLook = false;
        playerYRotO = 0;
        seatSwitchedAt = 0;
        nozzleSteps = 0;
    }
}
