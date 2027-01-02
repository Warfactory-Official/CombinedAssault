package com.wf.combinedassault.tether;

import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** One player's end of the rope, on the side that moves that player. */
public final class TetherHold {

    private Vec3 lastAnchor;
    private double reeled = Double.NaN;

    /** Once a tick, after the player and the ship have moved. */
    public void tick(Player player, Vec3 anchor, boolean reeling) {
        Vec3 drift = lastAnchor == null ? Vec3.ZERO : anchor.subtract(lastAnchor);
        lastAnchor = anchor;
        if (drift.lengthSqr() > Tether.SNAP * Tether.SNAP) {
            drift = Vec3.ZERO;
        }
        Vec3 out = Tether.waist(player, 1).subtract(anchor);
        double distance = out.length();
        // Ship and player moved between frames of space one after the other.
        if (distance > Tether.LENGTH + Tether.SNAP) {
            reeled = Double.NaN;
            return;
        }
        reeled = reeling ? TetherMath.reel(reeled, distance) : Double.NaN;
        double length = reeling ? reeled : Tether.LENGTH;
        Vec3 pull = TetherMath.pull(out, length);
        if (pull.lengthSqr() > 1.0e-12) {
            player.move(MoverType.SELF, pull);
        }
        if (reeling) {
            player.setDeltaMovement(drift);
        } else if (distance >= length - 1.0e-3) {
            player.setDeltaMovement(TetherMath.hold(player.getDeltaMovement(), drift, out));
        }
    }
}
