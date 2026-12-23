package com.wf.combinedassault.airdefense;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.VehicleLaser;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.ordnance.Ordnance;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.missile.api.InterceptBattery;
import com.wf.wflib.missile.api.InterceptTarget;
import com.wf.wflib.missile.api.MissileItem;
import com.wf.wflib.missile.api.MissilePreset;
import com.wf.wflib.missile.api.SimMissileManager;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

public final class AirDefense implements InterceptBattery.Mount {

    public enum Mode {
        MANUAL,
        AUTO
    }

    public enum Source {
        NETWORK,
        ORGANIC
    }

    public enum FireMode {
        CLOSE,
        EARLY
    }

    public static final int MAX_SALVO = 2;
    private static final double BEAM_SPEED = 1.0e6;
    private static final double LAID = Math.toRadians(2.0);
    private static final double LOCK_CONE = Math.toRadians(3.0);
    private static final double LAY_DISTANCE = 64.0;

    private final WeaponUnit unit;
    private final AirDefenseSpec spec;
    private Mode mode = Mode.MANUAL;
    private Source source = Source.NETWORK;
    private FireMode fireMode = FireMode.CLOSE;
    private int salvo = 1;
    @Nullable
    private InterceptBattery battery;
    private boolean running;
    private InterceptBattery.State state = InterceptBattery.State.IDLE;

    public AirDefense(WeaponUnit unit, AirDefenseSpec spec) {
        this.unit = unit;
        this.spec = spec;
    }

    public void tick() {
        AbstractVehicle vehicle = this.unit.getVehicle();
        if (!(vehicle.level() instanceof ServerLevel sl)) {
            return;
        }
        if (this.mode != Mode.AUTO || this.unit.getOwner() != null || vehicle.isDestroyed()
                || this.unit.isDestroyed()) {
            if (this.running) {
                this.battery().release(sl);
                this.running = false;
            }
            this.state = InterceptBattery.State.IDLE;
            return;
        }
        this.running = true;
        boolean beam = this.beam();
        boolean early = this.fireMode == FireMode.EARLY && !beam;
        this.state = this.battery().tick(sl, new InterceptBattery.Settings(this.spec.range(),
                this.source == Source.ORGANIC, this.spec.mast(), beam ? this.spec.dwell() : this.salvo,
                beam ? 0 : this.spec.salvoSpacing(), this.spec.cooldown(), early));
    }

    private InterceptBattery battery() {
        if (this.battery == null) {
            UUID id = this.unit.getVehicle().getUUID();
            this.battery = new InterceptBattery(this, id.getMostSignificantBits() ^ id.getLeastSignificantBits()
                    ^ this.unit.getIndex(), id);
        }
        return this.battery;
    }

    @Nullable
    public Entity lockCandidate(Vec3 lookAt) {
        Vec3 eye = this.unit.worldOpticalSightPosition(1.0f);
        UUID self = this.unit.getVehicle().getUUID();
        return InterceptBattery.lockCandidate(this.unit.getVehicle().level(), eye, lookAt.subtract(eye),
                this.spec.range(), LOCK_CONE, e -> !self.equals(((InterceptTarget) e).interceptControlId()));
    }


    @Override
    public Vec3 muzzle() {
        return this.unit.aimPivot();
    }

    @Override
    public UUID controlId() {
        return this.unit.getVehicle().getUUID();
    }

    @Nullable
    @Override
    public UUID team() {
        return ReconOwners.owningEntity(this.unit.getVehicle());
    }

    @Override
    public long netId() {
        UUID team = this.team();
        return ReconNet.netId(team != null ? team : this.unit.getVehicle().getUUID());
    }

    @Override
    public double interceptorSpeed() {
        VehicleLaser laser = this.laser();
        if (laser != null) {
            return laser.ready() ? BEAM_SPEED : Double.NaN;
        }
        VehicleMissile launcher = this.launcher();
        MissileHolderUnit holder = launcher == null ? null : launcher.missileHolder();
        int slot = holder == null ? -1 : holder.nextLoaded(Ordnance::isInterceptor);
        return slot < 0 ? Double.NaN : ((MissileItem) holder.round(slot).getItem()).preset().cruiseSpeed();
    }

    @Override
    public boolean lay(Vec3 aimPoint) {
        Vec3 d = aimPoint.subtract(this.muzzle());
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        Vec3 bearing = horizontal > 1.0e-3 ? new Vec3(d.x / horizontal, 0.0, d.z / horizontal)
                : new Vec3(this.unit.worldVec().x, 0.0, this.unit.worldVec().z).normalize();
        double elevation = Math.toRadians(Math.max(this.spec.minElevation(), Math.min(Math.min(this.spec.maxElevation(), -this.unit.getXRotMin()),
                Math.toDegrees(Math.atan2(d.y, horizontal)))));
        Vec3 dir = bearing.scale(Math.cos(elevation)).add(0.0, Math.sin(elevation), 0.0);
        this.unit.aimAlong(dir, LAY_DISTANCE);
        return VectorUtil.angleBetween(this.unit.worldVec(), dir) < LAID;
    }

    @Override
    public boolean fire(InterceptTarget target) {
        VehicleLaser laser = this.laser();
        if (laser != null) {
            return laser.burn(target.interceptEntity(), null);
        }
        VehicleMissile launcher = this.launcher();
        return launcher != null && launcher.fireRound(Ordnance::isInterceptor, target.interceptEntity());
    }

    @Override
    public boolean fireEarly(InterceptBattery.EarlyShot shot) {
        VehicleMissile launcher = this.launcher();
        if (launcher == null) {
            return false;
        }
        ServerLevel level = (ServerLevel) this.unit.getVehicle().level();
        if (SimMissileManager.find(level, shot.targetId()) != null) {
            MissilePreset preset = launcher.takeInterceptorRound(Ordnance::isInterceptor);
            if (preset == null) {
                return false;
            }
            SimMissileManager.launchInterceptor(level, this.muzzle(), shot.targetId(), preset.cruiseSpeed(),
                    preset.interceptChance(), preset.fuelTicks(), this.controlId(), this.team());
            return true;
        }
        Entity target = level.getEntity(shot.targetId());
        return target != null && launcher.fireRound(Ordnance::isInterceptor, target);
    }

    @Override
    public boolean valid() {
        return this.unit.getVehicle().isAlive();
    }

    public boolean beam() {
        return this.laser() != null;
    }

    @Nullable
    private VehicleLaser laser() {
        return this.unit.getCurrentWeapon().orElse(null) instanceof VehicleLaser laser ? laser : null;
    }

    @Nullable
    private VehicleMissile launcher() {
        return this.unit.getCurrentWeapon().orElse(null) instanceof VehicleMissile missile ? missile : null;
    }


    public Mode mode() {
        return this.mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public Source source() {
        return this.source;
    }

    public void setSource(Source source) {
        this.source = source;
    }

    public FireMode fireMode() {
        return this.fireMode;
    }

    public void setFireMode(FireMode fireMode) {
        this.fireMode = fireMode;
    }

    public int salvo() {
        return this.salvo;
    }

    public void setSalvo(int salvo) {
        this.salvo = Math.max(1, Math.min(MAX_SALVO, salvo));
    }

    public InterceptBattery.State state() {
        return this.state;
    }

    @Nullable
    public UUID target() {
        return this.battery == null ? null : this.battery.target();
    }

    public int interceptors() {
        VehicleMissile launcher = this.launcher();
        MissileHolderUnit holder = launcher == null ? null : launcher.missileHolder();
        if (holder == null) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < holder.getCapacity(); i++) {
            ItemStack round = holder.round(i);
            if (!round.isEmpty() && Ordnance.isInterceptor(round)) {
                n++;
            }
        }
        return n;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Mode", this.mode.name());
        tag.putString("Source", this.source.name());
        tag.putString("FireMode", this.fireMode.name());
        tag.putInt("Salvo", this.salvo);
        return tag;
    }

    public void load(CompoundTag tag) {
        this.mode = Mode.valueOf(Nbt.getString(tag, "Mode"));
        this.source = Source.valueOf(Nbt.getString(tag, "Source"));
        String fireMode = Nbt.getString(tag, "FireMode");
        this.fireMode = fireMode.isEmpty() ? FireMode.CLOSE : FireMode.valueOf(fireMode);
        this.setSalvo(Nbt.getInt(tag, "Salvo"));
    }
}
