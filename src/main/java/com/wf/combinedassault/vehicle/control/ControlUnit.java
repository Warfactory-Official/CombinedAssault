package com.wf.combinedassault.vehicle.control;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;


/** One tick of operator input; the live controls of a vehicle and the unit of prediction history and wire. */
public class ControlUnit {

    public boolean forward;
    public boolean backward;
    public boolean left;
    public boolean right;
    public boolean up;
    public boolean down;
    public boolean leftYaw;
    public boolean rightYaw;
    public boolean functionalUp;
    public boolean functionalDown;
    public boolean functionalLeft;
    public boolean functionalRight;
    public float xRot;
    public boolean xRotKeep;
    public float yRot;
    public boolean yRotKeep;
    /**
     * Cockpit pilot. Fixed wing: {@link #stickX}/{@link #stickY} replace the {@link #xRot}/{@link #yRot} aim; -1..1,
     * x = roll (+ right), y = pitch (+ nose down). Helicopter: turn rates of the top rate, x = yaw (+ right), y = pitch.
     */
    public boolean stick;
    public float stickX;
    public float stickY;
    /** FPV turn this tick, body frame, deg: pitch (+ nose down), yaw (+ right). Server-side drivers only. */
    public float turnX;
    public float turnY;
    /** FPV: operator client's attitude, stepped through the previous input; server adopts it. */
    public boolean reported;
    public float reportedXRot;
    public float reportedYRot;
    public float reportedZRot;
    /** Wheeled driver, mouse wheel: {@link #wheel} (-1..1, + right) is the steering lock wanted; replaces left / right. */
    public boolean wheelSteer;
    public float wheel;
    /** Manual gearbox: gear the driver selected (sticky), {@link #NO_GEAR} until the first shift. */
    public byte gearRequest = NO_GEAR;
    public static final byte NO_GEAR = Byte.MIN_VALUE;
    /** Quarter turns the vehicle had been given by edges of the ground when {@link #yRot} was read, 0..3. */
    public byte quarter;
    /** Server: seq of the input in effect (ack); client: seq of this input. -1 none. */
    public int seq = -1;

    public void reset() {
        forward = false;
        backward = false;
        left = false;
        right = false;
        up = false;
        down = false;
        leftYaw = false;
        rightYaw = false;
        functionalUp = false;
        functionalDown = false;
        functionalLeft = false;
        functionalRight = false;
        xRot = 0;
        xRotKeep = false;
        yRot = 0;
        yRotKeep = false;
        stick = false;
        stickX = 0;
        stickY = 0;
        turnX = 0;
        turnY = 0;
        reported = false;
        gearRequest = NO_GEAR;
        wheelSteer = false;
        wheel = 0;
    }

    /** No keys, attitude held. */
    public void neutral() {
        reset();
        xRotKeep = true;
        yRotKeep = true;
    }

    /**
     * Everything the wire carries. {@link #turnX}/{@link #turnY} are server-side driver inputs and are not
     * copied: they persist across inputs until their writer clears them.
     */
    public void copyFrom(ControlUnit from) {
        forward = from.forward;
        backward = from.backward;
        left = from.left;
        right = from.right;
        up = from.up;
        down = from.down;
        leftYaw = from.leftYaw;
        rightYaw = from.rightYaw;
        functionalUp = from.functionalUp;
        functionalDown = from.functionalDown;
        functionalLeft = from.functionalLeft;
        functionalRight = from.functionalRight;
        xRot = from.xRot;
        xRotKeep = from.xRotKeep;
        yRot = from.yRot;
        yRotKeep = from.yRotKeep;
        stick = from.stick;
        stickX = from.stickX;
        stickY = from.stickY;
        reported = from.reported;
        reportedXRot = from.reportedXRot;
        reportedYRot = from.reportedYRot;
        reportedZRot = from.reportedZRot;
        gearRequest = from.gearRequest;
        wheelSteer = from.wheelSteer;
        wheel = from.wheel;
        seq = from.seq;
        quarter = from.quarter;
    }

    /** Headings as the vehicle has them now: an input may be on its way while its vehicle goes over an edge. */
    public void face(int quarter) {
        float turn = 90 * (quarter - this.quarter & 3);
        yRot += turn;
        reportedYRot += turn;
        this.quarter = (byte) quarter;
    }

    /** Aim and axes aside: the next input carries them again. */
    boolean sameSwitches(ControlUnit other) {
        return forward == other.forward && backward == other.backward && left == other.left && right == other.right
                && up == other.up && down == other.down && leftYaw == other.leftYaw && rightYaw == other.rightYaw
                && functionalUp == other.functionalUp && functionalDown == other.functionalDown
                && functionalLeft == other.functionalLeft && functionalRight == other.functionalRight
                && xRotKeep == other.xRotKeep && yRotKeep == other.yRotKeep && stick == other.stick
                && reported == other.reported && wheelSteer == other.wheelSteer && gearRequest == other.gearRequest;
    }

    /** Floats finite; false => reject. Axis inputs clamped to their range. */
    public boolean sanitize() {
        if (!Float.isFinite(xRot + yRot + stickX + stickY + wheel + reportedXRot + reportedYRot + reportedZRot)) {
            return false;
        }
        stickX = Mth.clamp(stickX, -1, 1);
        stickY = Mth.clamp(stickY, -1, 1);
        wheel = Mth.clamp(wheel, -1, 1);
        return true;
    }

    /** Optional floats are sent only when their flag is set. */
    public void write(FriendlyByteBuf buf) {
        buf.writeInt(seq);
        buf.writeByte(quarter);
        buf.writeBoolean(forward);
        buf.writeBoolean(backward);
        buf.writeBoolean(left);
        buf.writeBoolean(right);
        buf.writeBoolean(up);
        buf.writeBoolean(down);
        buf.writeBoolean(leftYaw);
        buf.writeBoolean(rightYaw);
        buf.writeBoolean(functionalUp);
        buf.writeBoolean(functionalDown);
        buf.writeBoolean(functionalLeft);
        buf.writeBoolean(functionalRight);
        buf.writeFloat(xRot);
        buf.writeBoolean(xRotKeep);
        buf.writeFloat(yRot);
        buf.writeBoolean(yRotKeep);
        buf.writeBoolean(stick);
        if (stick) {
            buf.writeFloat(stickX);
            buf.writeFloat(stickY);
        }
        buf.writeBoolean(reported);
        if (reported) {
            buf.writeFloat(reportedXRot);
            buf.writeFloat(reportedYRot);
            buf.writeFloat(reportedZRot);
        }
        buf.writeByte(gearRequest);
        buf.writeBoolean(wheelSteer);
        if (wheelSteer) {
            buf.writeFloat(wheel);
        }
    }

    public static ControlUnit read(FriendlyByteBuf buf) {
        ControlUnit input = new ControlUnit();
        input.seq = buf.readInt();
        input.quarter = (byte) (buf.readByte() & 3);
        input.forward = buf.readBoolean();
        input.backward = buf.readBoolean();
        input.left = buf.readBoolean();
        input.right = buf.readBoolean();
        input.up = buf.readBoolean();
        input.down = buf.readBoolean();
        input.leftYaw = buf.readBoolean();
        input.rightYaw = buf.readBoolean();
        input.functionalUp = buf.readBoolean();
        input.functionalDown = buf.readBoolean();
        input.functionalLeft = buf.readBoolean();
        input.functionalRight = buf.readBoolean();
        input.xRot = buf.readFloat();
        input.xRotKeep = buf.readBoolean();
        input.yRot = buf.readFloat();
        input.yRotKeep = buf.readBoolean();
        input.stick = buf.readBoolean();
        if (input.stick) {
            input.stickX = buf.readFloat();
            input.stickY = buf.readFloat();
        }
        input.reported = buf.readBoolean();
        if (input.reported) {
            input.reportedXRot = buf.readFloat();
            input.reportedYRot = buf.readFloat();
            input.reportedZRot = buf.readFloat();
        }
        input.gearRequest = buf.readByte();
        input.wheelSteer = buf.readBoolean();
        if (input.wheelSteer) {
            input.wheel = buf.readFloat();
        }
        return input;
    }
}
