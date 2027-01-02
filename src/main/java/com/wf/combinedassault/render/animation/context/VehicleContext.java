package com.wf.combinedassault.render.animation.context;

import com.wf.combinedassault.cargo.CargoHold;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.mine.MineFlailUnit;
import com.wf.combinedassault.render.entity.vehicle.VehicleRender;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.GroundVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.RotatableUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.VehicleTool;
import com.wf.combinedassault.weapon.VehicleWeaponAgent;
import com.wf.combinedassault.weapon.ordnance.RackedMissiles;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.ammo.api.AmmoItems;
import com.wf.wflib.ammo.api.AmmoVariant;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

public class VehicleContext<E extends AbstractVehicle> extends EntityContext<E> {

    /** Ground covered in one frame past which this is a teleport, not a roll, in blocks. */
    private static final double MAX_STEP = 2.0;
    /** Seconds to full {@code tool_spin} speed, and back to rest. */
    private static final float SPIN_UP = 1.2f;
    private static final float SPIN_DOWN = 2.0f;

    /** Set the first time a binding asks for the roll, so a vehicle with no wheels never measures one. */
    private boolean rolls;
    private boolean seen;
    private double seenX;
    private double seenZ;
    private float seenYaw;
    /** Ground covered along the vehicle's own heading since it was first drawn, in blocks. */
    private double rolled;
    /** In a level no server drives: speeds come from the drawn motion. */
    private final boolean posed;

    public VehicleContext(E entity) {
        super(entity);
        posed = !(entity.level() instanceof ClientLevel);
    }

    @Override
    public void tick() {
        super.tick();
        if (posed) {
            // setOldPosAndRot writes Entity's fields, hidden by the vehicle's own.
            E vehicle = getEntity();
            vehicle.xRotO = vehicle.getXRot();
            vehicle.yRotO = vehicle.getYRot();
            vehicle.zRotO = vehicle.getZRot();
        }
        if (rolls || posed) {
            advanceRoll();
        }
        if (spins) {
            advanceSpin(frameSeconds());
        }
        if (flail != null) {
            flail.advance(entity.getPartUnits().stream().anyMatch(part -> part instanceof MineFlailUnit unit && unit.spinning()), frameSeconds());
        }
    }

    /** From drawn position, not drivetrain: covers trailers on a hitch, hulls on a deck, cable-towed vehicles. */
    private void advanceRoll() {
        E vehicle = getEntity();
        double x = Mth.lerp(partialTick, vehicle.xo, vehicle.getX());
        double z = Mth.lerp(partialTick, vehicle.zo, vehicle.getZ());
        float yaw = Mth.rotLerp(partialTick, vehicle.yRotO, vehicle.getYRot());
        double step = 0;
        float turn = 0;
        if (seen) {
            double dx = x - seenX;
            double dz = z - seenZ;
            if (dx * dx + dz * dz <= MAX_STEP * MAX_STEP) {
                step = dz * Mth.cos(yaw * Mth.DEG_TO_RAD) - dx * Mth.sin(yaw * Mth.DEG_TO_RAD);
                turn = Mth.wrapDegrees(yaw - seenYaw) * Mth.DEG_TO_RAD;
                rolled += step;
            }
        }
        float seconds = frameSeconds();
        if (posed && seconds > 0 && vehicle instanceof GroundVehicle ground) {
            ground.setDrawnMotion((float) (step / (seconds * 20)), turn / seconds);
        }
        seenX = x;
        seenZ = z;
        seenYaw = yaw;
        seen = true;
    }

    /** {@code radius} in blocks. */
    public float getWheelDegrees(float radius) {
        if (radius <= 1.0e-4f) {
            return 0f;
        }
        return (float) (rolled / (2 * Math.PI * radius) * 360.0 % 360.0);
    }

    /** Whether the {@code tool_spin} binding was asked: measured only then. */
    private boolean spins;
    private float spinEase;
    private float spinDegrees;
    /** Degrees per second at full speed: the binding's param. */
    private float spinRate = 360f;
    private FlailSpin flail;

    private void advanceSpin(float seconds) {
        boolean on = false;
        for (PartUnit<?> part : entity.getPartUnits()) {
            if (part instanceof WeaponUnit unit && unit.getCurrentWeapon().orElse(null) instanceof VehicleTool tool && tool.spinning()) {
                on = true;
                break;
            }
        }
        spinEase = Mth.clamp(spinEase + (on ? seconds / SPIN_UP : -seconds / SPIN_DOWN), 0f, 1f);
        spinDegrees = (spinDegrees + spinEase * spinRate * seconds) % 360f;
    }

    @Override
    public float getBindingValue(String source, Float param) {
        if ("tool_spin".equals(source)) {
            spins = true;
            if (param != null) {
                spinRate = param;
            }
            return spinDegrees;
        }
        if ("flail_drum".equals(source) || "flail_chain".equals(source)) {
            if (flail == null) {
                flail = new FlailSpin();
            }
            return "flail_drum".equals(source) ? flail.drum() : flail.chain(param != null ? param : 0f);
        }
        if ("wheel_rotation".equals(source)) {
            rolls = true;
            return getWheelDegrees(param != null ? param : 0.5f);
        }
        float lever = entity.lever(source);
        return lever == lever ? lever : super.getBindingValue(source, param);
    }

    public void setBoneVisible(String boneName, boolean visible) {
        VehicleModelInstance vehicleModelInstance = VehicleRenderState.of(entity).hull;
        if (vehicleModelInstance != null) {
            vehicleModelInstance.setBoneVisible(boneName, visible);
        }
        VehicleModelInstance cabinModelInstance = VehicleRenderState.of(entity).cabin;
        if (cabinModelInstance != null) {
            cabinModelInstance.setBoneVisible(boneName, visible);
        }
    }

    public boolean isOwnLensView() {
        return VehicleRender.ownLensView(getEntity());
    }

    public void setBoneIlluminated(String boneName, boolean illuminated) {
        VehicleModelInstance vehicleModelInstance = VehicleRenderState.of(entity).hull;
        if (vehicleModelInstance != null) {
            vehicleModelInstance.setBoneIlluminated(boneName, illuminated);
        }
        VehicleModelInstance cabinModelInstance = VehicleRenderState.of(entity).cabin;
        if (cabinModelInstance != null) {
            cabinModelInstance.setBoneIlluminated(boneName, illuminated);
        }
    }

    public float getXRot() {
        return getEntity().getXRot();
    }

    public float getYRot() {
        return getEntity().getYRot();
    }

    public float getZRot() {
        return getEntity().getZRot();
    }

    public double getSpeed() {
        return getEntity().getDeltaMovement().length();
    }

    /** Hull system pool {@code id} ({@code "rotor FL"}): 0 broken .. 1; no such pool => 1. */
    public float getSystemEffectiveness(String id) {
        HullComponents systems = entity.hullComponents();
        int at = systems.indexOf(id);
        return at < 0 ? 1 : systems.effectiveness(at);
    }

    public float getPower() {
        return getEntity().getPower();
    }

    public float getEngineSpeed() {
        return getEntity().getEngineSpeed();
    }

    public float getPartXRot(String id) {
        return getEntity().getPartUnit(id).map(part -> {
            if (part instanceof RotatableUnit<?> rotatable) {
                return rotatable.getViewXRot(partialTick);
            }
            return 0f;
        }).orElse(0f);
    }

    public float getPartYRot(String id) {
        return getEntity().getPartUnit(id).map(part -> {
            if (part instanceof RotatableUnit<?> rotatable) {
                return rotatable.getViewYRot(partialTick);
            }
            return 0f;
        }).orElse(0f);
    }

    public boolean isPartOn(String id) {
        return getEntity().getPartUnit(id).map(part -> {
            if (part instanceof SwitchableUnit<?> switchableUnit) {
                return switchableUnit.isOn();
            }
            return false;
        }).orElse(false);
    }

    public int getWeaponRemainAmmo(String id, int weaponIndex) {
        Optional<PartUnit<?>> partUnitOptional = getEntity().getPartUnit(id);
        if (partUnitOptional.isEmpty()) {
            return 0;
        }
        if (partUnitOptional.get() instanceof WeaponUnit weaponUnit) {
            List<AbstractVehicleWeapon<?>> indexedWeapons = weaponUnit.getIndexedWeapons();
            if (weaponIndex >= 0 && weaponIndex < indexedWeapons.size()) {
                AbstractVehicleWeapon<?> weapon = indexedWeapons.get(weaponIndex);
                if (weapon instanceof VehicleWeaponAgent weaponAgent) {
                    return weaponAgent.getWeaponUnit().getCurrentWeapon().get().getRemainAmmo();
                }
                return weapon.getRemainAmmo();
            }
        }
        return 0;
    }

    @Nullable
    private AbstractVehicleWeapon<?> weapon(String id, int weaponIndex) {
        return getEntity().getPartUnit(id).map(part -> part instanceof WeaponUnit unit
                && weaponIndex >= 0 && weaponIndex < unit.getIndexedWeapons().size()
                ? unit.getIndexedWeapons().get(weaponIndex) : null).orElse(null);
    }

    /** Loaded round: ammo variant id, else item id; "" when empty. */
    public String getWeaponRound(String id, int weaponIndex) {
        AbstractVehicleWeapon<?> weapon = weapon(id, weaponIndex);
        ItemStack round = weapon == null ? ItemStack.EMPTY : weapon.getLoadedRound();
        if (round.isEmpty()) {
            return "";
        }
        AmmoVariant variant = AmmoItems.variantOf(round);
        return (variant != null ? variant.id() : BuiltInRegistries.ITEM.getKey(round.getItem())).toString();
    }

    /** [0,1] of the weapon's {@code spin_up}; 1 without one. */
    public float getWeaponSpin(String id, int weaponIndex) {
        AbstractVehicleWeapon<?> weapon = weapon(id, weaponIndex);
        return weapon == null ? 0 : weapon.spin();
    }

    /** +inf before the first firing. */
    public float getWeaponShotSeconds(String id, int weaponIndex) {
        AbstractVehicleWeapon<?> weapon = weapon(id, weaponIndex);
        return weapon == null ? Float.POSITIVE_INFINITY : weapon.secondsSinceShot(partialTick);
    }

    /** Firings so far (parity alternates barrels). */
    public int getWeaponShots(String id, int weaponIndex) {
        AbstractVehicleWeapon<?> weapon = weapon(id, weaponIndex);
        return weapon == null ? 0 : weapon.shotCount();
    }

    /** A vehicle stowed in the hold, or standing in its bay (seats fold for it). */
    public boolean isHoldTaken() {
        CargoHold hold = getEntity().cargoHold();
        return hold != null && hold.taken();
    }

    /** {@code stow_when_towed} leg: 0 stowed .. 1 down; 1 without such a part. */
    public float getLegDeploy(String id) {
        return getEntity().getPartUnit(id).map(part -> part instanceof SuspensionUnit<?> leg ? leg.deployed() : 1f).orElse(1f);
    }

    /** Suspension part's drawn travel from bind, blocks, up positive. */
    public float getLegTravel(String id) {
        return getEntity().getPartUnit(id).map(part -> part instanceof SuspensionUnit<?> leg
                ? (float) leg.getVisualOffset(partialTick).y : 0f).orElse(0f);
    }

    /** A round in {@code missile_holder} part {@code id}'s slot. */
    public boolean isStationLoaded(String id, int slot) {
        return getEntity().getPartUnit(id).map(part -> part instanceof MissileHolderUnit rack && rack.loaded(slot)).orElse(false);
    }

    /** Round in {@code missile_holder} part {@code id}'s slot: item id; "" when empty. */
    public String getStationRound(String id, int slot) {
        return getEntity().getPartUnit(id).map(part -> part instanceof MissileHolderUnit rack && rack.loaded(slot)
                ? BuiltInRegistries.ITEM.getKey(rack.round(slot).getItem()).toString() : "").orElse("");
    }

    /** Blocks from the centre line of the round in {@code missile_holder} part {@code id}'s slot down to its skin, {@code along} toward its nose; 0 = none there. */
    public float getRoundUnderside(String id, int slot, float along) {
        return getEntity().getPartUnit(id).map(part -> part instanceof MissileHolderUnit rack && rack.loaded(slot)
                ? RackedMissiles.underside(rack.round(slot), along) : 0f).orElse(0f);
    }

    /** Metres a rail car has rolled toward its front. */
    public double getRolled() {
        return getEntity().rolled(partialTick);
    }

    /** {@code rail_throttle} | {@code rail_train_brake} | {@code rail_loco_brake} 0..1, {@code rail_reverser} -1..1. */
    public float getLever(String name) {
        return entity.lever(name);
    }

    /** On track with an overhead wire. */
    public boolean isUnderWire() {
        return getEntity().underWire();
    }

    /** Construction drones on a rail car's racks. */
    public int getDronesAboard() {
        return getEntity().dronesAboard();
    }

    /** Turns a rail car's cutting head has made. */
    public float getDrillTurned() {
        return getEntity().drillTurned(partialTick);
    }

    /** Share a rail car's current collector is raised. */
    public float getCollectorRaised() {
        return getEntity().collectorRaised(partialTick);
    }

    /** Degrees, between ticks too. */
    public float getRoll() {
        return getEntity().getViewZRot(partialTick);
    }

    /** Share a rail car's passenger doors are open. */
    public float getDoorsOpened() {
        return getEntity().doorsOpened(partialTick);
    }

    /** Degrees a rail car's bogie, 0 front, 1 rear, is turned under it. */
    public float getBogieTurned(int bogie) {
        return getEntity().bogieTurned(bogie, partialTick);
    }

    /** [0,1] through the current reload; 0 when not reloading. */
    public float getWeaponReload(String id, int weaponIndex) {
        AbstractVehicleWeapon<?> weapon = weapon(id, weaponIndex);
        return weapon == null ? 0 : weapon.reloadProgress(partialTick);
    }

    public double getContainerFillRate() {
        return getEntity().getContainerFillRate();
    }

    public int tickCount() {
        return getEntity().tickCount;
    }

    public long lastRenderTime() {
        return VehicleRenderState.of(getEntity()).lastRenderTime;
    }

    /** Seconds since the vehicle was last drawn; 0 before its first draw (epoch-sized step => float accumulators lose all precision). */
    public float frameSeconds() {
        long last = lastRenderTime();
        return last == 0 ? 0f : (currentTimeMillis() - last) / 1000f;
    }

}
