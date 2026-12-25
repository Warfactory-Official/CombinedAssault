package com.wf.combinedassault.walker;

import net.minecraft.network.FriendlyByteBuf;

/** What one tick's foothold searches came to: the driver's client searches, the server checks. */
final class Footholds {
    private int searched, found;
    private final double[] x = new double[Integer.SIZE], z = new double[Integer.SIZE];

    void none(int leg) {
        searched |= 1 << leg;
        found &= ~(1 << leg);
    }

    void at(int leg, double x, double z) {
        searched |= 1 << leg;
        found |= 1 << leg;
        this.x[leg] = x;
        this.z[leg] = z;
    }

    boolean isEmpty() {
        return searched == 0;
    }

    boolean searched(int leg) {
        return (searched & 1 << leg) != 0;
    }

    boolean found(int leg) {
        return (found & 1 << leg) != 0;
    }

    double x(int leg) {
        return x[leg];
    }

    double z(int leg) {
        return z[leg];
    }

    void write(FriendlyByteBuf buf) {
        buf.writeVarInt(searched);
        buf.writeVarInt(found);
        for (int i = 0; i < Integer.SIZE; i++) {
            if (found(i)) {
                buf.writeDouble(x[i]);
                buf.writeDouble(z[i]);
            }
        }
    }

    static Footholds read(FriendlyByteBuf buf) {
        Footholds read = new Footholds();
        read.searched = buf.readVarInt();
        read.found = buf.readVarInt() & read.searched;
        for (int i = 0; i < Integer.SIZE; i++) {
            if (read.found(i)) {
                read.x[i] = buf.readDouble();
                read.z[i] = buf.readDouble();
            }
        }
        return read;
    }
}
