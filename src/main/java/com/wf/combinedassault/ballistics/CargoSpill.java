package com.wf.combinedassault.ballistics;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.render.RenderParticles;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.mist.api.spray.SprayPayload;
import com.wf.wflib.mist.api.spray.SprayPayloads;
import com.wf.wflib.mist.api.spray.SprayStream;
import com.wf.wflib.mist.api.spray.Sprays;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** What a destroyed vehicle's cargo tank adds, by its fluid. Server. */
final class CargoSpill {

    private static final TagKey<Fluid> FUEL = TagKey.create(Registries.FLUID, CombinedAssault.modLocation("fuel"));
    /** Below this share a flammable cargo is mostly vapour: harder blast, little fire. */
    private static final float VAPOUR = 0.15f;
    private static final float VAPOUR_BLAST = 1.5f;
    private static final int MB_PER_PARCEL = 50, PARCELS_MAX = 240;
    /** Each may set a block alight. */
    private static final int BURNING_MAX = 60;
    private static final float SPREAD_DEG = 14;
    /** Blocks. */
    private static final double SPLASH_MAX = 12;
    /** Burning puddles at a full {@link #POOL_MB}: count, blocks from the wreck, ticks. One wide patch glows solid white. */
    private static final int PUDDLES = 9, POOL_MB = 5000, POOL_TICKS = 20 * 20;
    private static final float POOL_REACH = 5, PUDDLE_WIDTH = 1.3f, PUDDLE_HEIGHT = 1.5f;

    private CargoSpill() {
    }

    /** Blast radius factor of what is aboard. */
    static float blast(AbstractVehicle wreck) {
        IFluidHandler tank = wreck.cargoTank();
        FluidStack cargo = tank == null ? FluidStack.EMPTY : tank.getFluidInTank(0);
        if (cargo.isEmpty() || !flammable(cargo)) {
            return 1;
        }
        float share = (float) cargo.getAmount() / tank.getTankCapacity(0);
        return share < VAPOUR ? VAPOUR_BLAST : 1 + share;
    }

    /** Empties the tank into the world. */
    static void release(ServerLevel level, AbstractVehicle wreck) {
        IFluidHandler tank = wreck.cargoTank();
        FluidStack cargo = tank == null ? FluidStack.EMPTY : tank.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
        if (cargo.isEmpty()) {
            return;
        }
        Vec3 at = new Vec3(wreck.mainBox().center()).add(0, wreck.mainBox().extents().y, 0);
        if (Sprays.isGas(cargo.getFluid())) {
            Sprays.emit(level, cargo.getFluid(), at, Math.clamp(cargo.getAmount() / 1000, 3, 8), null);
            return;
        }
        boolean burns = flammable(cargo);
        SprayStream stream = new SprayStream(wreck, 0, null, burns, null);
        RandomSource random = level.random;
        int parcels = Math.clamp(cargo.getAmount() / MB_PER_PARCEL, 4, burns ? BURNING_MAX : PARCELS_MAX);
        for (int i = 0; i < parcels; i++) {
            double angle = random.nextDouble() * 2 * Math.PI;
            Vec3 out = new Vec3(Math.cos(angle), (burns ? 0.3 : 0.05) + random.nextDouble() * (burns ? 1.4 : 0.9), Math.sin(angle)).normalize();
            Sprays.jet(level, stream, cargo.getFluid(), at.add(out), out, SPREAD_DEG, 1);
        }
        SprayPayload payload = SprayPayloads.get(cargo.getFluid());
        if (payload != null && payload.douses()) {
            double reach = Math.min(SPLASH_MAX, 3 + 2 * Math.sqrt(cargo.getAmount() / 1000.0));
            for (ServerPlayer player : level.players()) {
                level.sendParticles(player, RenderParticles.SPLASH.get(), true, at.x, at.y, at.z, 0, reach, 0, 0, 1);
            }
        }
        if (burns) {
            float full = Mth.sqrt(Math.min(1, (float) cargo.getAmount() / POOL_MB));
            for (int i = 0; i < Mth.ceil(PUDDLES * full); i++) {
                double angle = random.nextDouble() * 2 * Math.PI, reach = POOL_REACH * full * Math.sqrt(random.nextDouble());
                FireLingeringEntity.spawn(level, wreck.getX() + Math.cos(angle) * reach, wreck.getY(),
                        wreck.getZ() + Math.sin(angle) * reach, PUDDLE_WIDTH, PUDDLE_HEIGHT,
                        (int) (POOL_TICKS * full * (0.6f + 0.4f * random.nextFloat())), FireType.NORMAL);
            }
        }
    }

    private static boolean flammable(FluidStack cargo) {
        SprayPayload payload = SprayPayloads.get(cargo.getFluid());
        return payload != null && payload.flammable() || cargo.is(FUEL);
    }
}
