package com.wf.combinedassault.satellite;

import com.wf.combinedassault.ballistics.component.ComponentDamage;
import com.wf.combinedassault.ballistics.component.ComponentState;
import com.wf.combinedassault.dynamics.VehiclePartSpawner;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.vehicle.Airfall;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.NoneVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatBody;
import com.wf.wflib.orbital.api.SatCondition;
import com.wf.wflib.orbital.api.SatReckoning;
import com.wf.wflib.physics.api.BodyState;
import com.wf.wflib.physics.api.StepResult;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Bound to a record: the orbit sets the pose, no solve, never saved. Unbound: a loose vehicle.
 */
public class SatelliteVehicle extends NoneVehicle implements SatBody {

    private static final EntityDataAccessor<Boolean> BOUND =
            SynchedEntityData.defineId(SatelliteVehicle.class, EntityDataSerializers.BOOLEAN);
    /** Synced because the vanilla velocity packet clamps at 3.9 blocks/tick. */
    private static final EntityDataAccessor<Vector3f> ORBIT_VELOCITY =
            SynchedEntityData.defineId(SatelliteVehicle.class, EntityDataSerializers.VECTOR3);
    /** Hull points under the own pool below which a record's lower health is rounding. */
    private static final float ROUNDING = 0.01F;

    private SatellitePojo.Attributes attributes;
    private long satId;
    private final SatReckoning reckoning = new SatReckoning();
    @Nullable
    private Report reported;
    /** Let go short of orbit. */
    private boolean dropped;
    private final Airfall airfall = new Airfall();

    public SatelliteVehicle(EntityType<? extends AbstractVehicle> type, Level level) {
        super(type, level);
    }

    void configure(SatellitePojo.Attributes attributes) {
        this.attributes = attributes;
        attributes.panels.forEach(this::part);
        part(attributes.dish);
        part(attributes.instrument);
    }

    private PartUnit<?> part(String id) {
        PartUnit<?> part = partUnitMap.get(id);
        if (part == null) {
            throw new IllegalStateException(getVehicleId() + ": no part " + id);
        }
        return part;
    }

    public boolean bound() {
        return entityData.get(BOUND);
    }

    public ResourceLocation payload() {
        return attributes.payload;
    }

    /** Falls on its own chunk tickets. */
    public void drop(Airfall from) {
        dropped = true;
        airfall.part(from, this, (ServerLevel) level());
    }

    public long satId() {
        return satId;
    }

    public boolean lost(String partId) {
        return ComponentDamage.state(part(partId)) == ComponentState.BROKEN;
    }

    @Override
    public Entity entity() {
        return this;
    }

    @Override
    public void bind(long id) {
        satId = id;
        entityData.set(BOUND, true);
    }

    @Override
    public void restore(CompoundTag state) {
        ready();
        for (PartUnit<?> part : getPartUnits()) {
            if (Nbt.contains(state, part.getId())) {
                part.deserializeNBT(registryAccess(), Nbt.getCompound(state, part.getId()));
            }
        }
    }

    @Override
    public void follow(Vec3 pos, Vec3 velocity, float health) {
        ready();
        setPos(pos);
        setDeltaMovement(velocity);
        entityData.set(ORBIT_VELOCITY, velocity.toVector3f());
        if (velocity.lengthSqr() > 0) {
            setYRot((float) (Mth.atan2(velocity.z, velocity.x) * Mth.RAD_TO_DEG) - 90);
        }
        if (!isDestroyed()) {
            if (health <= 0) {
                setDestroyed();
            } else if (health * getMaxHealth() < getHealth() - ROUNDING) {
                setHealth(health * getMaxHealth());
            }
        }
        deploy();
        updateOBBs();
    }

    @Override
    public Report report() {
        List<String> lost = new ArrayList<>();
        int panels = 0;
        for (String id : attributes.panels) {
            if (lost(id)) {
                lost.add(id.replace('_', ' '));
            } else {
                panels++;
            }
        }
        boolean dish = !lost(attributes.dish);
        if (!dish) {
            lost.add(attributes.dish.replace('_', ' '));
        }
        boolean instrument = !lost(attributes.instrument);
        if (!instrument) {
            lost.add(attributes.instrument.replace('_', ' '));
        }
        CompoundTag state = new CompoundTag();
        for (PartUnit<?> part : getPartUnits()) {
            state.put(part.getId(), part.serializeNBT(registryAccess()));
        }
        float solar = attributes.panels.isEmpty() ? 0 : (float) panels / attributes.panels.size();
        return new Report(state, isDestroyed() ? 0 : getHealth() / getMaxHealth(),
                new SatCondition(solar, dish, instrument, List.copyOf(lost)));
    }

    /** Before joining the level: parts exist. */
    private void ready() {
        if (!dataInitialized) {
            initData();
        }
    }

    /** Panels open while in orbit. */
    private void deploy() {
        for (String id : attributes.panels) {
            if (part(id) instanceof SwitchableUnit<?> panel && !panel.isDetached()) {
                panel.setOn(true);
            }
        }
    }

    /** Client: flies over chunks the client lacks, where vanilla stops ticking an entity for good. */
    @Override
    public boolean isAlwaysTicking() {
        return level().isClientSide() || aloft();
    }

    private boolean aloft() {
        return airfall.aloft() || VehicleHarness.carrierOf(this) instanceof AbstractVehicle carrier && carrier.isAlwaysTicking();
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved() || !dataInitialized) {
            return;
        }
        shed(level);
        if (dropped) {
            airfall.tick(this, level);
        }
        if (bound()) {
            Report now = report();
            if (!now.equals(reported)) {
                reported = now;
                OrbitalNet.report(level, satId, now);
            }
        }
    }

    @Override
    protected boolean skipRestingSolve() {
        return airfall.hanging() || super.skipRestingSolve();
    }

    /** A broken part comes off; in orbit it is gone, loose it drops as debris. */
    private void shed(ServerLevel level) {
        for (PartUnit<?> part : getPartUnits()) {
            if (!part.isDetached() && ComponentDamage.state(part) == ComponentState.BROKEN) {
                if (bound()) {
                    part.setDetached(true);
                } else {
                    VehiclePartSpawner.popOff(part);
                }
            }
        }
    }

    @Override
    public void crossed(Turn turn) {
        super.crossed(turn);
        if (level() instanceof ServerLevel level) {
            airfall.crossed(this, level);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        if (level() instanceof ServerLevel level) {
            airfall.release(this, level);
        }
        super.onRemovedFromLevel();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (dropped) {
            tag.putBoolean("SatDropped", true);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        dropped = tag.getBoolean("SatDropped");
    }

    @Override
    public boolean isRailed() {
        return bound();
    }

    @Override
    public boolean shouldBeSaved() {
        return !bound() && super.shouldBeSaved() && !(aloft() && level().getServer().isRunning());
    }

    /** A wreck in orbit stays with its record. */
    @Override
    protected int wreckTicks() {
        return bound() ? Integer.MAX_VALUE : super.wreckTicks();
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        return !(bound() && isDestroyed()) && super.hurt(source, amount);
    }

    /** The bus is the satellite. */
    @Override
    protected boolean allSystemsLost() {
        return getHealth() <= 0;
    }

    @Override
    public void capture(BodyState step, boolean async) {
        super.capture(step, async);
        if (bound()) {
            step.inverseMass = 0;
            step.inverseInertia.zero();
            step.acceleration.zero();
        }
    }

    @Override
    public void complete(StepResult step) {
        if (!bound()) {
            super.complete(step);
        }
    }

    @Override
    protected void tickPosAndRot() {
        super.tickPosAndRot();
        if (level().isClientSide() && bound()) {
            Vec3 velocity = new Vec3(entityData.get(ORBIT_VELOCITY));
            setDeltaMovement(velocity);
            setPos(reckoning.step(position(), velocity));
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (bound()) {
            reckoning.correct(x, y, z);
        } else {
            super.lerpTo(x, y, z, yRot, xRot, steps);
        }
    }

    @Override
    public void lerpMotion(double x, double y, double z) {
        if (!bound()) {
            super.lerpMotion(x, y, z);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BOUND, false);
        builder.define(ORBIT_VELOCITY, new Vector3f());
    }
}
