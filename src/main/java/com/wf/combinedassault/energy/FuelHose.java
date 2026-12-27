package com.wf.combinedassault.energy;

import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Fuel hose from a tanker's cargo tank. State = tanker's synced {@link AbstractVehicle#HOSE} (+ receiver's
 * {@link AbstractVehicle#HOSE_IN}); nothing server-only, nothing saved. Held: peer = player id. Plugged: peer =
 * receiver id. Ends are vehicle-frame anchors, so the rope follows hulls. Break = state cleared, no side effects.
 */
public final class FuelHose {

    public static final double MAX_LENGTH = 32;
    /** Scan radius for a held hose's tanker: {@link #MAX_LENGTH} + hull half-extent. */
    public static final double SEARCH = 64;
    public static final int RATE_MB_PER_TICK = 25;
    /** {@code fuel_hose_flow_*} less their cross-fade. */
    private static final int FLOW_SOUND_TICKS = 20;

    /**
     * @param from   tanker anchor, vehicle frame about hull pivot; @param to receiver anchor (plugged only)
     * @param intake plugged into the receiver's fill port (cargo -> cargo), not its fuel cap
     */
    public record State(int peer, boolean plugged, boolean intake, Vec3 from, Vec3 to) {
    }

    private FuelHose() {
    }

    public static double length() {
        return EnergyConfig.get().hoseLength();
    }

    @Nullable
    public static State of(AbstractVehicle tanker) {
        CompoundTag tag = tanker.getEntityData().get(AbstractVehicle.HOSE);
        if (tag.isEmpty()) {
            return null;
        }
        return new State(tag.getInt("Peer"), tag.getBoolean("Plugged"), tag.getBoolean("Intake"),
                new Vec3(tag.getDouble("Ax"), tag.getDouble("Ay"), tag.getDouble("Az")),
                new Vec3(tag.getDouble("Bx"), tag.getDouble("By"), tag.getDouble("Bz")));
    }

    /** Hull pivot + rotated anchor, interpolated like the vehicle's visual. */
    public static Vec3 point(AbstractVehicle vehicle, Vec3 anchor, float partialTick) {
        Vector3f rotated = vehicle.rotYXZ(partialTick).transform(anchor.toVector3f());
        return new Vec3(Mth.lerp(partialTick, vehicle.xo, vehicle.getX()),
                Mth.lerp(partialTick, vehicle.yo, vehicle.getY()),
                Mth.lerp(partialTick, vehicle.zo, vehicle.getZ()))
                .add(vehicle.centerOffset)
                .add(rotated.x, rotated.y, rotated.z);
    }

    private static Vec3 anchorAt(AbstractVehicle vehicle, Vec3 world) {
        Vec3 relative = world.subtract(vehicle.position()).subtract(vehicle.centerOffset);
        Vector3f local = vehicle.rotYXZ().conjugate().transform(relative.toVector3f());
        return new Vec3(local.x, local.y, local.z);
    }

    /** Where a held hose is gripped: in front of the main-hand shoulder. */
    public static Vec3 hand(Player player, float partialTick) {
        double yaw = Math.toRadians(Mth.lerp(partialTick, player.yRotO, player.getYRot()));
        double side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        double forward = 0.5;
        double right = 0.35 * side;
        return new Vec3(Mth.lerp(partialTick, player.xo, player.getX()),
                Mth.lerp(partialTick, player.yo, player.getY()) + player.getEyeHeight() * 0.7,
                Mth.lerp(partialTick, player.zo, player.getZ()))
                .add(-Math.sin(yaw) * forward - Math.cos(yaw) * right, 0, Math.cos(yaw) * forward - Math.sin(yaw) * right);
    }

    /** The tanker whose unplugged hose this player holds. Client + server. */
    @Nullable
    public static AbstractVehicle heldTanker(Player player) {
        return player.level().getEntitiesOfClass(AbstractVehicle.class, player.getBoundingBox().inflate(SEARCH), v -> {
            State state = of(v);
            return state != null && !state.plugged && state.peer == player.getId();
        }).stream().findFirst().orElse(null);
    }

    /** The tanker plugged into {@code receiver}, null = free. Stale ids (tanker gone, unplugged) read as free. */
    @Nullable
    public static AbstractVehicle supplier(AbstractVehicle receiver) {
        int id = receiver.getEntityData().get(AbstractVehicle.HOSE_IN);
        if (id < 0 || !(receiver.level().getEntity(id) instanceof AbstractVehicle tanker) || tanker.isRemoved()) {
            return null;
        }
        State state = of(tanker);
        return state != null && state.plugged && state.peer == receiver.getId() ? tanker : null;
    }

    /** Server. Tanker's hose node => the player holds the free end. */
    public static boolean extend(AbstractVehicle tanker, Player player, Vec3 node) {
        if (tanker.cargoTank() == null || of(tanker) != null) {
            return false;
        }
        if (heldTanker(player) != null) {
            tell(player, "hose.holding");
            return false;
        }
        set(tanker, new State(player.getId(), false, false, anchorAt(tanker, node), Vec3.ZERO));
        return true;
    }

    /** Server. Receiver's fuel cap node => the held hose plugs in. */
    public static boolean plug(AbstractVehicle receiver, Player player, Vec3 node) {
        AbstractVehicle tanker = heldTanker(player);
        if (tanker == null || tanker == receiver) {
            return false;
        }
        FluidStack cargo = tanker.cargoTank().getFluidInTank(0);
        if (receiver.isElectric()) {
            tell(player, "fuel.electric");
        } else if (supplier(receiver) != null) {
            tell(player, "hose.occupied");
        } else if (cargo.isEmpty()) {
            tell(player, "hose.empty");
        } else if (!receiver.fuelSpec().accepts(cargo.getFluid())) {
            tell(player, Component.translatable("message.combinedassault.fuel.rejected", cargo.getHoverName(),
                    String.join(", ", receiver.fuelSpec().describe())));
        } else if (receiver.fuelTank().wouldMix(cargo.getFluid())) {
            tell(player, Component.translatable("message.combinedassault.fuel.mixed",
                    receiver.fuelTank().getFluidInTank(0).getHoverName(), cargo.getHoverName()));
        } else if (point(tanker, of(tanker).from, 1).distanceTo(node) > length()) {
            tell(player, "hose.short");
        } else {
            set(tanker, new State(receiver.getId(), true, false, of(tanker).from, anchorAt(receiver, node)));
            receiver.getEntityData().set(AbstractVehicle.HOSE_IN, tanker.getId());
            return true;
        }
        return false;
    }

    /** Server. Receiver's fill port => the held hose plugs into its cargo tank. */
    public static boolean plugIntake(AbstractVehicle receiver, Player player, Vec3 node) {
        AbstractVehicle source = heldTanker(player);
        if (source == null || source == receiver || receiver.cargoTank() == null) {
            return false;
        }
        FluidStack cargo = source.cargoTank().getFluidInTank(0);
        Component refusal = cargo.isEmpty() ? Component.translatable("message.combinedassault.hose.empty")
                : FillPort.refusal(receiver.cargoTank(), cargo);
        if (refusal == null && supplier(receiver) != null) {
            refusal = Component.translatable("message.combinedassault.hose.occupied");
        } else if (refusal == null && point(source, of(source).from, 1).distanceTo(node) > length()) {
            refusal = Component.translatable("message.combinedassault.hose.short");
        }
        if (refusal != null) {
            tell(player, refusal);
            return false;
        }
        set(source, new State(receiver.getId(), true, true, of(source).from, anchorAt(receiver, node)));
        receiver.getEntityData().set(AbstractVehicle.HOSE_IN, source.getId());
        return true;
    }

    /** Server. Plugged hose comes out into this player's hand. */
    public static boolean unplug(AbstractVehicle receiver, Player player) {
        AbstractVehicle tanker = supplier(receiver);
        if (tanker == null) {
            return false;
        }
        if (heldTanker(player) != null) {
            tell(player, "hose.holding");
            return false;
        }
        receiver.getEntityData().set(AbstractVehicle.HOSE_IN, -1);
        set(tanker, new State(player.getId(), false, false, of(tanker).from, Vec3.ZERO));
        return true;
    }

    /** Server. Hose gone, whatever state it was in. */
    public static void retract(AbstractVehicle tanker) {
        State state = of(tanker);
        if (state == null) {
            return;
        }
        if (state.plugged && tanker.level().getEntity(state.peer) instanceof AbstractVehicle receiver
                && receiver.getEntityData().get(AbstractVehicle.HOSE_IN) == tanker.getId()) {
            receiver.getEntityData().set(AbstractVehicle.HOSE_IN, -1);
        }
        tanker.getEntityData().set(AbstractVehicle.HOSE, new CompoundTag());
    }

    /** Server, every tanker tick. */
    public static void tick(AbstractVehicle tanker) {
        State state = of(tanker);
        if (state == null) {
            return;
        }
        double length = length();
        Vec3 end = point(tanker, state.from, 1);
        var peer = tanker.level().getEntity(state.peer);
        if (peer == null || peer.isRemoved() || !peer.isAlive()) {
            retract(tanker);
        } else if (!state.plugged) {
            if (!(peer instanceof Player player) || hand(player, 1).distanceTo(end) > length) {
                retract(tanker);
            }
        } else if (!(peer instanceof AbstractVehicle receiver) || point(receiver, state.to, 1).distanceTo(end) > length) {
            retract(tanker);
        } else if (state.intake) {
            if (receiver.cargoTank() == null) {
                retract(tanker);
            } else {
                flowing(tanker, receiver, state, !FluidUtil.tryFluidTransfer(receiver.cargoTank(), tanker.cargoTank(), RATE_MB_PER_TICK, true).isEmpty());
            }
        } else {
            flowing(tanker, receiver, state, VehicleResupply.pullFuel(receiver, tanker.cargoTank(), RATE_MB_PER_TICK) > 0);
        }
    }

    private static void flowing(AbstractVehicle tanker, AbstractVehicle receiver, State state, boolean moved) {
        if (moved && tanker.tickCount % FLOW_SOUND_TICKS == 0) {
            Vec3 at = point(receiver, state.to, 1);
            receiver.level().playSound(null, at.x, at.y, at.z, VehicleSoundEvents.FUEL_HOSE_FLOW.get(), SoundSource.NEUTRAL, 0.7f, 1);
        }
    }

    private static void set(AbstractVehicle tanker, State state) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Peer", state.peer);
        tag.putBoolean("Plugged", state.plugged);
        tag.putBoolean("Intake", state.intake);
        tag.putDouble("Ax", state.from.x);
        tag.putDouble("Ay", state.from.y);
        tag.putDouble("Az", state.from.z);
        tag.putDouble("Bx", state.to.x);
        tag.putDouble("By", state.to.y);
        tag.putDouble("Bz", state.to.z);
        tanker.getEntityData().set(AbstractVehicle.HOSE, tag);
    }

    private static void tell(Player player, String key) {
        tell(player, Component.translatable("message.combinedassault." + key));
    }

    private static void tell(Player player, Component message) {
        if (player instanceof ServerPlayer sp) {
            sp.displayClientMessage(message, true);
        }
    }
}
