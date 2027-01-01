package com.wf.combinedassault.rocket.ground;

import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Launch pad: takes an upright rocket standing at its axis, holds it, fuels and drains it, lets go when it lifts itself.
 * Owner: a block entity that is a {@link Machine}; ticks it on both sides, sends {@link #save} when {@link #takeChanged}.
 */
public final class Pad {

    public interface Machine {

        /** World point on the rocket's axis where its base rests. */
        Vec3 base();

        /** False: takes nothing and moves no fluid; what it holds stays held. */
        boolean whole();

        /** Drained to fill the rocket, filled when it is drained. */
        IFluidHandler supply();

        Pad pad();

        /** A fuelled rocket blew up on it: break the site. */
        void wrecked();
    }

    /** mB per tick, both propellants together; 1 mB = 1 kg. */
    private static final int FLOW = 200;
    /** By mass: 1 kerosene to 2.6 oxygen. */
    private static final double KEROSENE = 5.0 / 18;
    private static final int SCAN = 20;
    /** Off the axis, and above / below the base, a rocket is still taken. */
    private static final double REACH = 2, ABOVE = 6, BELOW = 1;
    /** Degrees: the approach has to be level. */
    private static final double TILT = 1;
    private static final int CLOSE = 60, OPEN = 10;
    /** Ticks a held rocket may be missing from ticking ground. */
    private static final int LOST = 200;
    private static final float WRECK_POWER = 12;

    @Nullable
    private UUID held;
    private boolean draining;
    private boolean wrecked;
    private boolean changed;
    private int missing;
    /** Client. */
    private boolean shut;
    private float arms;
    private float armsBefore;

    /** 0 = open, 1 = shut on the rocket; both sides. */
    public float arms(float partial) {
        return Mth.lerp(partial, armsBefore, arms);
    }

    /** Server. */
    @Nullable
    public UUID held() {
        return held;
    }

    public boolean draining() {
        return draining;
    }

    public void drain(boolean drain) {
        draining = drain;
        changed = true;
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** A fuelled rocket on it was destroyed; broken on the next tick, clear of the damage that reported it. */
    public void wreck() {
        wrecked = true;
        held = null;
        changed = true;
    }

    public void tickClient() {
        move(shut);
    }

    private void move(boolean close) {
        armsBefore = arms;
        arms = Mth.approach(arms, close ? 1 : 0, 1F / (close ? CLOSE : OPEN));
    }

    /** Server. {@code self}: the machine's block. */
    public void tick(ServerLevel level, BlockPos self, Machine machine) {
        move(held != null);
        if (wrecked) {
            wrecked = false;
            Vec3 at = machine.base();
            machine.wrecked();
            level.explode(null, at.x, at.y + 1, at.z, WRECK_POWER, true, Level.ExplosionInteraction.BLOCK);
            return;
        }
        if (held == null) {
            if ((level.getGameTime() + self.asLong()) % SCAN == 0 && machine.whole()) {
                take(level, self, machine.base());
            }
            return;
        }
        if (!(level.getEntity(held) instanceof RocketVehicle rocket)) {
            if (level.isPositionEntityTicking(BlockPos.containing(machine.base())) && ++missing > LOST) {
                letGo();
            }
            return;
        }
        missing = 0;
        if (!rocket.clampedBy(self)) {
            letGo();
        } else if (rocket.lifts()) {
            rocket.unclamp();
            letGo();
        } else if (machine.whole() && !rocket.firing()) {
            if (draining) {
                empty(machine.supply(), rocket);
            } else {
                fill(machine.supply(), rocket);
            }
        }
    }

    private void letGo() {
        held = null;
        missing = 0;
        changed = true;
    }

    /** Server: the machine is gone, what it held stands free. */
    public void drop(ServerLevel level) {
        if (held != null && level.getEntity(held) instanceof RocketVehicle rocket) {
            rocket.unclamp();
        }
        letGo();
    }

    private void take(ServerLevel level, BlockPos self, Vec3 base) {
        AABB around = new AABB(base.x - REACH, base.y - BELOW, base.z - REACH, base.x + REACH, base.y + ABOVE, base.z + REACH);
        for (RocketVehicle rocket : level.getEntitiesOfClass(RocketVehicle.class, around)) {
            // Given up while its ground was away.
            if (rocket.clampedBy(self)) {
                held = rocket.getUUID();
                changed = true;
                return;
            }
            Vec3 off = rocket.position().subtract(base);
            if (rocket.root() == rocket && !rocket.isDestroyed() && rocket.launched() == 0 && !rocket.clampedByPad()
                    && rocket.pendingMount() == null && rocket.tilt() < TILT
                    && off.horizontalDistance() <= REACH && off.y >= -BELOW && off.y <= ABOVE && standing(rocket)) {
                rocket.clamp(self, base);
                held = rocket.getUUID();
                draining = false;
                changed = true;
                return;
            }
        }
    }

    private static boolean standing(RocketVehicle rocket) {
        return !(VehicleHarness.carrierOf(rocket) instanceof AbstractVehicle carrier)
                || carrier.getDeltaMovement().lengthSqr() < 1.0e-6;
    }

    /** Lowest stage with room first. */
    private static void fill(IFluidHandler supply, RocketVehicle rocket) {
        for (RocketVehicle stage : rocket.stages()) {
            int most = (int) Math.min(FLOW, stage.room());
            if (most < 1) {
                continue;
            }
            int kerosene = (int) Math.round(most * KEROSENE), oxygen = most - kerosene;
            double share = Math.min(share(drain(supply, PadContent.KEROSENE, kerosene, false), kerosene),
                    share(drain(supply, PadContent.OXIDIZER, oxygen, false), oxygen));
            if (share > 0) {
                int taken = drain(supply, PadContent.KEROSENE, (int) (kerosene * share), true)
                        + drain(supply, PadContent.OXIDIZER, (int) (oxygen * share), true);
                stage.load(taken);
            }
            return;
        }
    }

    /** Top stage with fuel first. */
    private static void empty(IFluidHandler supply, RocketVehicle rocket) {
        List<RocketVehicle> stages = rocket.stages();
        for (int i = stages.size() - 1; i >= 0; i--) {
            RocketVehicle stage = stages.get(i);
            int most = (int) Math.min(FLOW, Math.ceil(stage.fuel()));
            if (most < 1) {
                continue;
            }
            int kerosene = (int) Math.round(most * KEROSENE), oxygen = most - kerosene;
            FluidStack fuel = of(supply, PadContent.KEROSENE, kerosene), oxidizer = of(supply, PadContent.OXIDIZER, oxygen);
            double share = Math.min(share(fill(supply, fuel, false), kerosene), share(fill(supply, oxidizer, false), oxygen));
            if (share > 0) {
                int given = fill(supply, fuel.copyWithAmount((int) (kerosene * share)), true)
                        + fill(supply, oxidizer.copyWithAmount((int) (oxygen * share)), true);
                stage.load(-given);
            }
            return;
        }
    }

    private static double share(int moved, int asked) {
        return asked == 0 ? 1 : (double) moved / asked;
    }

    private static int fill(IFluidHandler supply, FluidStack stack, boolean execute) {
        return stack.isEmpty() ? 0 : supply.fill(stack, execute ? IFluidHandler.FluidAction.EXECUTE : IFluidHandler.FluidAction.SIMULATE);
    }

    private static int drain(IFluidHandler supply, TagKey<Fluid> tag, int most, boolean execute) {
        if (most <= 0) {
            return 0;
        }
        for (int i = 0; i < supply.getTanks(); i++) {
            FluidStack in = supply.getFluidInTank(i);
            if (in.is(tag)) {
                return supply.drain(in.copyWithAmount(most),
                        execute ? IFluidHandler.FluidAction.EXECUTE : IFluidHandler.FluidAction.SIMULATE).getAmount();
            }
        }
        return 0;
    }

    /** What the supply already holds of the tag, else the tag's first fluid. */
    private static FluidStack of(IFluidHandler supply, TagKey<Fluid> tag, int amount) {
        if (amount <= 0) {
            return FluidStack.EMPTY;
        }
        for (int i = 0; i < supply.getTanks(); i++) {
            FluidStack in = supply.getFluidInTank(i);
            if (in.is(tag)) {
                return in.copyWithAmount(amount);
            }
        }
        Fluid first = PadContent.first(tag);
        return first == Fluids.EMPTY ? FluidStack.EMPTY : new FluidStack(first, amount);
    }

    public CompoundTag save() {
        CompoundTag tag = Nbt.tag();
        if (held != null) {
            Nbt.putUUID(tag, "held", held);
        }
        tag.putBoolean("draining", draining);
        return tag;
    }

    public void load(CompoundTag tag) {
        held = Nbt.hasUUID(tag, "held") ? Nbt.getUUID(tag, "held") : null;
        shut = held != null;
        draining = Nbt.getBoolean(tag, "draining");
    }
}
