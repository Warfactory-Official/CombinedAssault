package com.wf.combinedassault.tether;

import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.spacesuit.api.SpaceEnvironment;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Safety line from a crewed spacecraft's hatch to a suited player outside it. State: the ship's synced
 * {@link RocketVehicle#tethers}, player id -> seat left; never saved. The server clips, unclips and seats; the player's
 * own side moves them ({@link TetherHold}).
 */
public final class Tether {

    /** Blocks of rope. */
    public static final double LENGTH = 20;
    /** From the anchor, within which the hatch takes the player back. */
    public static final double BOARD_REACH = 2.5;
    /** Past {@link #LENGTH} by this the two ends are in different frames of space: not overstretch. */
    public static final double SNAP = 64;
    /** Server: ticks apart by {@link #SNAP} after which the rope is gone. */
    public static final int LOST_TICKS = 100;
    /** Client reach against where the server has the player. */
    private static final double SERVER_SLACK = 1;

    private static final String SEAT = "Seat";
    private static final String LOST = "Lost";

    private Tether() {
    }

    /** By the ship's first hatch, on the skin of the hull; vehicle frame about the hull pivot. */
    public static Vec3 anchor(RocketVehicle ship, float partialTick) {
        Vec3 hatch = ship.entries().getFirst().getPivotOffset();
        double out = Math.hypot(hatch.x, hatch.z);
        double scale = out > 0 ? Math.max(1, ship.radius() / out) : 1;
        Vector3f turned = ship.rotYXZ(partialTick).transform(
                new Vec3(hatch.x * scale, hatch.y, hatch.z * scale).subtract(ship.centerOffset).toVector3f());
        return new Vec3(Mth.lerp(partialTick, ship.xo, ship.getX()), Mth.lerp(partialTick, ship.yo, ship.getY()),
                Mth.lerp(partialTick, ship.zo, ship.getZ()))
                .add(ship.centerOffset).add(turned.x, turned.y, turned.z);
    }

    public static Vec3 waist(Player player, float partialTick) {
        return player.getPosition(partialTick).add(0, player.getBbHeight() * 0.6, 0);
    }

    public static boolean holds(RocketVehicle ship, int playerId) {
        return Nbt.contains(ship.tethers(), Integer.toString(playerId));
    }

    /** Server: {@code player} is leaving {@code seat} of {@code ship}; clipped on if suited and without air. */
    static void leave(Player player, RocketVehicle ship, int seat) {
        SpaceEnvironment space = SpaceSuits.environment();
        if (space == null || !ship.crewed() || ship.entries().isEmpty() || ship.isRemoved() || ship.isDestroyed()
                || ship.onGround()
                || !player.isAlive() || player.isSpectator() || ship.getDetachedBodyAnchor(player) != null
                || !space.airless(player) || SpaceSuits.of(SpaceSuits.worn(player)) == null) {
            return;
        }
        CompoundTag tag = ship.tethers().copy();
        CompoundTag line = Nbt.tag();
        line.putInt(SEAT, seat);
        tag.put(Integer.toString(player.getId()), line);
        ship.tethers(tag);
    }

    private static void unclip(RocketVehicle ship, int playerId) {
        CompoundTag tag = ship.tethers().copy();
        Nbt.remove(tag, Integer.toString(playerId));
        ship.tethers(tag);
    }

    /** Server, every tick of a ship with lines out. */
    static void tick(RocketVehicle ship) {
        long now = ship.level().getGameTime();
        for (String key : Nbt.keys(ship.tethers()).toArray(String[]::new)) {
            int id = Integer.parseInt(key);
            Entity entity = ship.level().getEntity(id);
            if (ship.isDestroyed() || !(entity instanceof Player player) || !player.isAlive() || player.isSpectator()
                    || player.isPassenger()) {
                unclip(ship, id);
                continue;
            }
            CompoundTag line = Nbt.getCompound(ship.tethers(), key);
            boolean far = anchor(ship, 1).distanceTo(waist(player, 1)) > LENGTH + SNAP;
            if (far && Nbt.contains(line, LOST) && now - Nbt.getLong(line, LOST) >= LOST_TICKS) {
                unclip(ship, id);
            } else if (far != Nbt.contains(line, LOST)) {
                CompoundTag tag = ship.tethers().copy();
                if (far) {
                    Nbt.getCompound(tag, key).putLong(LOST, now);
                } else {
                    Nbt.remove(Nbt.getCompound(tag, key), LOST);
                }
                ship.tethers(tag);
            }
        }
    }

    /** Server: a tethered player at the hatch gets the seat they left, or the first free one. */
    public static void board(Player player, RocketVehicle ship) {
        if (!holds(ship, player.getId()) || !player.isAlive() || player.isPassenger() || ship.isDestroyed()
                || anchor(ship, 1).distanceTo(waist(player, 1)) > BOARD_REACH + SERVER_SLACK) {
            return;
        }
        int left = Nbt.getInt(Nbt.getCompound(ship.tethers(), Integer.toString(player.getId())), SEAT);
        AbstractVehicle.Seat seat = ship.seats.get(left).passengerId == -1 ? ship.seats.get(left)
                : ship.seats.stream().filter(free -> free.passengerId == -1).findFirst().orElse(null);
        if (seat != null && ship.reboard(player, seat.seatIndex)) {
            unclip(ship, player.getId());
        }
    }
}
