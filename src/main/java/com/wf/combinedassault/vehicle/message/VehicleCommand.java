package com.wf.combinedassault.vehicle.message;

import net.minecraft.network.FriendlyByteBuf;

public sealed interface VehicleCommand {

    record Leave() implements VehicleCommand {}

    record Engine() implements VehicleCommand {}

    record Gear() implements VehicleCommand {}

    record Airbrake() implements VehicleCommand {}

    /** Fixed wing: hold altitude + heading as of now, or release. */
    record Autopilot() implements VehicleCommand {}

    /** -1 notch up, +1 notch down. */
    record FlapStep(int step) implements VehicleCommand {}

    record Hover() implements VehicleCommand {}

    record Smoke(int r, int g, int b) implements VehicleCommand {}

    record TogglePart(int partIndex) implements VehicleCommand {}

    record Lock(int entityId) implements VehicleCommand {}

    record ChangeSeat(int seat) implements VehicleCommand {}

    /** Radars of the sender's station; its vehicle's for a driver without any. */
    record Radar() implements VehicleCommand {}

    /** Needs the DRIVER crew role. */
    default boolean driverOnly() {
        return switch (this) {
            case Engine e -> true;
            case Gear g -> true;
            case Airbrake a -> true;
            case Autopilot a -> true;
            case FlapStep f -> true;
            case Hover h -> true;
            case Smoke s -> true;
            case Leave l -> false;
            case TogglePart t -> false;
            case Lock l -> false;
            case ChangeSeat c -> false;
            case Radar r -> false;
        };
    }

    static void write(FriendlyByteBuf buf, VehicleCommand command) {
        switch (command) {
            case Leave l -> buf.writeByte(0);
            case Engine e -> buf.writeByte(1);
            case Gear g -> buf.writeByte(2);
            case Airbrake a -> buf.writeByte(3);
            case FlapStep f -> buf.writeByte(4).writeByte(f.step());
            case Hover h -> buf.writeByte(5);
            case Smoke s -> buf.writeByte(6).writeInt(s.r()).writeInt(s.g()).writeInt(s.b());
            case TogglePart t -> buf.writeByte(7).writeInt(t.partIndex());
            case Lock l -> buf.writeByte(8).writeInt(l.entityId());
            case ChangeSeat c -> buf.writeByte(9).writeInt(c.seat());
            case Autopilot a -> buf.writeByte(10);
            case Radar r -> buf.writeByte(11);
        }
    }

    static VehicleCommand read(FriendlyByteBuf buf) {
        return switch (buf.readByte()) {
            case 0 -> new Leave();
            case 1 -> new Engine();
            case 2 -> new Gear();
            case 3 -> new Airbrake();
            case 4 -> new FlapStep(buf.readByte());
            case 5 -> new Hover();
            case 6 -> new Smoke(buf.readInt(), buf.readInt(), buf.readInt());
            case 7 -> new TogglePart(buf.readInt());
            case 8 -> new Lock(buf.readInt());
            case 9 -> new ChangeSeat(buf.readInt());
            case 10 -> new Autopilot();
            case 11 -> new Radar();
            default -> throw new IllegalArgumentException("vehicle command tag");
        };
    }
}
