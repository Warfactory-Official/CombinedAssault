package com.wf.combinedassault.hud;

import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.VehicleWeaponTypes;
import com.wf.combinedassault.radar.WarningReceiver;
import com.wf.combinedassault.radar.client.RadarExpanded;
import com.wf.combinedassault.uav.payload.PayloadTypes;
import com.wf.combinedassault.uav.payload.client.PayloadKeys;
import com.wf.combinedassault.vehicle.ClientTracking;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.VehicleConfig;
import com.wf.combinedassault.vehicle.client.VehicleKeys;
import com.wf.combinedassault.vehicle.drive.Transmission;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.GroundVehicle;
import com.wf.combinedassault.vehicle.entity.NoneVehicle;
import com.wf.combinedassault.vehicle.entity.WheeledVehicle;
import com.wf.combinedassault.vehicle.light.VehicleLight;
import com.wf.combinedassault.vehicle.pojo.WarnType;
import com.wf.combinedassault.walker.LegUnit;
import com.wf.combinedassault.walker.WalkerVehicle;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.VehicleLoadedWeapon;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.SwitchedWeapon;
import com.wf.combinedassault.weapon.client.BarrelHud;
import com.wf.combinedassault.weapon.part.WeaponBayUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.part.data.WeaponUnitData;
import com.wf.wflib.ammo.api.client.AmmoGlyph;
import com.wf.wflib.radio.api.client.RadioCatalog;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;

import static com.wf.combinedassault.hud.HudSubjects.*;

/** Every value CA's HUD layouts can read. Units: km/h, metres, percent, degrees, seconds. */
public final class HudSignals {
    private static final double KMH_PER_BLOCK_PER_TICK = 72.0;
    private static final double KNOTS_PER_BLOCK_PER_TICK = 20.0 * 1.9438;

    private static final String[] AHEAD = {
            "ui.combinedassault.helm.ahead.dead_slow", "ui.combinedassault.helm.ahead.slow",
            "ui.combinedassault.helm.ahead.half", "ui.combinedassault.helm.ahead.full"};
    private static final String[] ASTERN = {
            "ui.combinedassault.helm.astern.dead_slow", "ui.combinedassault.helm.astern.slow",
            "ui.combinedassault.helm.astern.half", "ui.combinedassault.helm.astern.full"};

    private static boolean registered;

    private HudSignals() {
    }

    static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        vehicle();
        local();
        station();
        weapon(PRIMARY);
        weapon(SECONDARY);
        weapon(INDEPENDENT);
        weapon(WEAPON);
        Signals.text(SYSTEM, "label", 8, HudCache.SystemCell::label);
        Signals.num(SYSTEM, "state", HudCache.SystemCell::state);
        Signals.num(SYSTEM, "ratio", HudCache.SystemCell::ratio);
        Signals.text(SEAT, "name", 16, HudCache::seatName);
        Signals.bool(SEAT, "occupied", seat -> seat.passengerId != null && seat.passengerId >= 0);
        flight();
        ship();
        walker();
        payload();
    }

    private static void vehicle() {
        Signals.text(VEHICLE, "name", 48, HudCache::vehicleName);
        Signals.num(VEHICLE, "name_color", HudCache::nameColour);
        Signals.num(VEHICLE, "hull", v -> v.getMaxHealth() <= 0 ? 1 : Math.max(0, v.getHealth() / v.getMaxHealth()));
        Signals.num(VEHICLE, "hull_state", v -> HudCache.hullState(v).ordinal());
        Signals.num(VEHICLE, "speed", v -> v.getDeltaMovement().length() * KMH_PER_BLOCK_PER_TICK);
        Signals.num(VEHICLE, "ground_speed", v -> v.getDeltaMovement().horizontalDistance() * KMH_PER_BLOCK_PER_TICK);
        Signals.num(VEHICLE, "vspeed", v -> v.getDeltaMovement().y * 20);
        Signals.num(VEHICLE, "altitude", AbstractVehicle::getY);
        Signals.num(VEHICLE, "altitude_msl", v -> v.getY() - v.level().getSeaLevel());
        Signals.num(VEHICLE, "fuel", v -> {
            float capacity = v.energyInfo.capacityUnits();
            return capacity > 0 ? v.getEnergy() / capacity * 100 : 0;
        });
        Signals.bool(VEHICLE, "powered", v -> v.energyInfo.capacityUnits() > 0);
        Signals.num(VEHICLE, "power", AbstractVehicle::getPower);
        Signals.num(VEHICLE, "engine_speed", v -> v.getEngineSpeed() / 100);
        Signals.bool(VEHICLE, "radio", v -> v.radioVoice() != null);
        Signals.text(VEHICLE, "radio_station", 48, v -> RadioCatalog.name(v.radioStation())
                .getString().toUpperCase(Locale.ROOT));
        Signals.text(VEHICLE, "radio_key", 16, v -> HudCache.keyName(PayloadKeys.RADIO_STATION));
        Signals.text(VEHICLE, "fuel_label", 24, HudCache::fuelLabel);
        Signals.bool(VEHICLE, "cargo_door", v -> v.cargoDoor() != null);
        Signals.num(VEHICLE, "payload_pct", v -> v.overload() * 100);
        Signals.bool(VEHICLE, "payload_shown", v -> v.maxPayload > 0 && v.cargoMass() > 0);
        Signals.num(VEHICLE, "payload_t", v -> v.cargoMass() / 1000.0);
        Signals.num(VEHICLE, "payload_max_t", v -> v.maxPayload / 1000.0);
        Signals.num(VEHICLE, "fuel_seconds", v -> v.burnPerTick() <= 0 ? Double.NaN : v.getEnergy() / v.burnPerTick() / 20);
        Signals.num(VEHICLE, "pitch", v -> v.getViewXRot(partialTick()));
        Signals.num(VEHICLE, "roll", v -> v.getViewZRot(partialTick()));
        Signals.num(VEHICLE, "yaw", v -> v.getViewYRot(partialTick()));
        Signals.bool(VEHICLE, "none", v -> v instanceof NoneVehicle);
        Signals.bool(VEHICLE, "ground", v -> v instanceof GroundVehicle);
        Signals.bool(VEHICLE, "wheeled", v -> v instanceof WheeledVehicle);
        Signals.bool(VEHICLE, "manual", v -> v instanceof GroundVehicle g
                && g.transmission != null && !g.automatic());
        Signals.bool(VEHICLE, "transmission", v -> v instanceof GroundVehicle g && g.transmission != null);
        Signals.text(VEHICLE, "gear", 2, v -> v instanceof GroundVehicle g && g.transmission != null
                ? Transmission.label(g.getGear()) : "");
        Signals.bool(VEHICLE, "lights", v -> !VehicleLight.of(v).isEmpty());
        Signals.bool(VEHICLE, "engine", AbstractVehicle::isEngineOn);
        Signals.bool(VEHICLE, "handbrake", v -> v instanceof GroundVehicle g && (g.getPedals() & GroundVehicle.HANDBRAKE) != 0);
        Signals.bool(VEHICLE, "light_head", v -> (v.lightsOn() & VehicleLight.Kind.HEAD.bit()) != 0);
        Signals.bool(VEHICLE, "light_high", v -> (v.lightsOn() & VehicleLight.Kind.HIGH.bit()) != 0);
        Signals.bool(VEHICLE, "light_nav", v -> (v.lightsOn() & VehicleLight.Kind.NAV.bit()) != 0);
        Signals.bool(VEHICLE, "light_search", v -> (v.lightsOn() & VehicleLight.Kind.SEARCH.bit()) != 0);
        Signals.bool(VEHICLE, "hitches", v -> !v.towing.hitches.isEmpty());
        Signals.bool(VEHICLE, "ship", v -> v instanceof ShipVehicle);
        Signals.items(VEHICLE, "systems", HudCache::systems, SYSTEM);
        Signals.num(VEHICLE, "system_count", v -> HudCache.systems(v).size());
        Signals.bool(VEHICLE, "rotary", v -> v instanceof RotaryWingVehicle);
        Signals.items(VEHICLE, "seats", v -> v.seats, SEAT);
        Signals.num(VEHICLE, "seat_count", v -> v.seats.size());
        Signals.bool(VEHICLE, "rwr", v -> v.warningReceiver != null);
        Signals.bool(VEHICLE, "missile_incoming", v -> warned(v.warningReceiver, WarnType.MISSILE_LAUNCH));
        Signals.bool(VEHICLE, "being_locked", v -> warned(v.warningReceiver, WarnType.RADAR_LOCK));
    }

    private static boolean warned(WarningReceiver receiver, WarnType type) {
        if (receiver == null || receiver.targets.isEmpty()) {
            return false;
        }
        for (WarningReceiver.WarnTarget target : receiver.targets.values()) {
            if (target.warnType() == type) {
                return true;
            }
        }
        return false;
    }

    private static void local() {
        Signals.bool(LOCAL, "third_person", l -> l.viewType == LocalVehiclePlayer.ViewType.THIRD_PERSON);
        Signals.bool(LOCAL, "reticle", l -> l.viewType != LocalVehiclePlayer.ViewType.THIRD_PERSON
                || HudConfig.THIRD_PERSON_RETICLE.get());
        Signals.bool(LOCAL, "operator", l -> l.viewType == LocalVehiclePlayer.ViewType.OPERATOR);
        Signals.bool(LOCAL, "scope", LocalVehiclePlayer::sighted);
        Signals.bool(LOCAL, "radar_full", l -> l.vehicle != null && RadarExpanded.shown(l.vehicle));
        Signals.bool(LOCAL, "turn_out", l -> l.vehicle != null && l.seat != null && l.vehicle.turnPartner(l.seat) != null);
        Signals.bool(LOCAL, "periscope_seat", LocalVehiclePlayer::periscopeSeat);
        Signals.bool(LOCAL, "sight_screen_seat", LocalVehiclePlayer::sightScreenSeat);
        Signals.bool(LOCAL, "driver", l -> l.vehicle != null && l.getPlayer() != null
                && l.getPlayer().equals(l.vehicle.getDriver()));
        Signals.bool(LOCAL, "wheel_driver", l -> l.vehicle instanceof WheeledVehicle && l.getPlayer() != null
                && l.getPlayer().equals(l.vehicle.getDriver()));
        Signals.num(LOCAL, "wheel", l -> l.wheelShown(partialTick()));
        Signals.num(LOCAL, "wheel_alpha", l -> Mth.lerp(partialTick(), l.cockpit.wheelFadeO, l.cockpit.wheelFade));
        Signals.num(LOCAL, "g", l -> l.overload.currentG);
        Signals.bool(LOCAL, "lost_control", l -> l.overload.lostControl);
        Signals.bool(LOCAL, "overload", l -> l.overload.endureTick > 5 && (l.overload.currentG >= 2 || l.overload.currentG <= -1));
        Signals.bool(LOCAL, "homing", l -> !ClientTracking.get().missiles.isEmpty());
        Signals.num(LOCAL, "aim_distance", l -> l.aimLocationDistance);
        Signals.bool(LOCAL, "out_of_range", l -> l.outOfRangeFinding);
        Signals.text(LOCAL, "tip", 64, l -> HudTips.text());
        Signals.bool(LOCAL, "tip_shown", l -> HudTips.shown());
    }

    private static void station() {
        Signals.num(STATION, "zoom", WeaponUnit::getZoom);
        Signals.bool(STATION, "stabilizer", WeaponUnit::withStabilizer);
        Signals.bool(STATION, "focus_locked", u -> u.withFocusLocker() && u.getFocusLockPos() != null);
        Signals.bool(STATION, "focus_locker", WeaponUnit::withFocusLocker);
        Signals.bool(STATION, "flares", u -> independent(u, VehicleWeaponTypes.DECOY_FLARE));
        Signals.bool(STATION, "smoke", u -> independent(u, VehicleWeaponTypes.GRENADE));
        Signals.bool(STATION, "crt", u -> u.getOpticalSightType() == WeaponUnitData.OpticalSightType.CRT);
        Signals.bool(STATION, "optical_scope",
                u -> u.getOpticalSightType() == WeaponUnitData.OpticalSightType.OPTICAL_SCOPE);
        Signals.bool(STATION, "indirect", u -> u.indirectFire().isIndirect());
        Signals.bool(STATION, "radar", u -> !u.getRadarUnits().isEmpty());
        Signals.items(STATION, "weapons", HudCache::weapons, WEAPON);
        Signals.num(STATION, "weapon_count", u -> HudCache.weapons(u).size());
        Signals.num(STATION, "active_index", u -> {
            var list = HudCache.weapons(u);
            AbstractVehicleWeapon<?> main = u.currentWeapon();
            AbstractVehicleWeapon<?> secondary = u.currentSecondaryWeapon();
            int index = main == null ? -1 : list.indexOf(main);
            if (index < 0 && secondary != null) {
                index = list.indexOf(secondary);
            }
            return index < 0 && !list.isEmpty() ? 0 : index;
        });
    }

    private static ItemStack shownRound(AbstractVehicleWeapon<?> w) {
        return w instanceof VehicleMissile missile ? missile.currentRound()
                : w.getLoadedRound().isEmpty() ? w.getSelectedRound() : w.getLoadedRound();
    }

    private static boolean independent(WeaponUnit unit, ResourceLocation type) {
        List<AbstractVehicleWeapon<?>> weapons = unit.independentWeapons;
        for (int i = 0; i < weapons.size(); i++) {
            if (weapons.get(i) instanceof VehicleLoadedWeapon loaded && loaded.isType(type)) {
                return true;
            }
        }
        return false;
    }

    private static void weapon(Subject<AbstractVehicleWeapon<?>> subject) {
        Signals.text(subject, "name", 48, HudCache::weaponName);
        Signals.num(subject, "ammo", AbstractVehicleWeapon::getRemainAmmo);
        Signals.num(subject, "capacity", AbstractVehicleWeapon::getMaxCapacity);
        Signals.num(subject, "reload", AbstractVehicleWeapon::getReloadTime);
        Signals.num(subject, "reload_max", w -> w.getData().getReload() == null ? 0 : w.getData().getReload().getTime());
        Signals.bool(subject, "reloading", w -> w.getReloadTime() > 0);
        Signals.bool(subject, "tool", w -> w instanceof SwitchedWeapon);
        Signals.bool(subject, "working", w -> w instanceof SwitchedWeapon s && s.running());
        Signals.text(subject, "round", 24, w -> HudCache.roundLabel(shownRound(w)));
        Signals.items(subject, "round_variants", w -> HudCache.roundVariants(shownRound(w)), AmmoGlyph.VARIANT);
        Signals.num(subject, "round_variant_count", w -> HudCache.roundVariants(shownRound(w)).size());
        BarrelHud.weapon(subject);
    }

    private static void flight() {
        Signals.num(ROTARY, "rpm", AbstractVehicle::getPower);
        Signals.num(ROTARY, "collective", r -> r.getCollectivePitch());
        Signals.num(ROTARY, "flow_angle", r -> {
            flow(r);
            return Math.toDegrees(FLOW_ANGLE[0]);
        });
        Signals.num(ROTARY, "flow_length", r -> {
            flow(r);
            return FLOW_ANGLE[1];
        });
        Signals.num(FIXED, "throttle", f -> f.getThrottleLevel());
        Signals.bool(FIXED, "brake", f -> (int) f.getThrottleLevel() == 0 && f.controlUnit.backward && f.onGround());
        Signals.bool(FIXED, "can_lift_off", f -> f.getDeltaMovement().length() >= f.liftOffSpeed());
        Signals.bool(FIXED, "gear_up", FixedWingVehicle::isLandingGearUp);
        Signals.bool(FIXED, "airbrake", FixedWingVehicle::isAirbrakeOn);
        Signals.num(FIXED, "flaps", f -> f.flapUnits.isEmpty() ? Double.NaN : f.flapUnits.get(0).level(partialTick()));
        Signals.num(FIXED, "nozzle", f -> f.thrustUnit == null ? Double.NaN : f.thrustUnit.getXRot());
        Signals.num(FIXED, "bays", f -> {
            int n = 0;
            for (var unit : f.getPartUnits()) {
                n += unit instanceof WeaponBayUnit ? 1 : 0;
            }
            return n;
        });
        Signals.bool(FIXED, "bay_open", f -> {
            for (var unit : f.getPartUnits()) {
                if (unit instanceof WeaponBayUnit bay && bay.isOn()) {
                    return true;
                }
            }
            return false;
        });
    }

    private static final Quaternionf FLOW_ROTATION = new Quaternionf();
    private static final Vector3f FLOW_VELOCITY = new Vector3f();
    private static final double[] FLOW_ANGLE = new double[2];

    /** Airflow arrow: velocity in the airframe, angle atan2(-x, z), length 15 x speed / max airspeed. */
    private static void flow(RotaryWingVehicle r) {
        float pt = partialTick();
        FLOW_ROTATION.identity()
                .rotateY((float) Math.toRadians(-Mth.lerp(pt, r.yRotO, r.getYRot())))
                .rotateX((float) Math.toRadians(Mth.lerp(pt, r.xRotO, r.getXRot())))
                .rotateZ((float) Math.toRadians(Mth.lerp(pt, r.zRotO, r.getZRot())))
                .conjugate();
        var before = r.deltaMovementO;
        var now = r.getDeltaMovement();
        FLOW_VELOCITY.set(Mth.lerp(pt, before.x, now.x), Mth.lerp(pt, before.y, now.y), Mth.lerp(pt, before.z, now.z));
        float speed = FLOW_VELOCITY.length();
        FLOW_ROTATION.transform(FLOW_VELOCITY);
        FLOW_ANGLE[0] = Math.atan2(-FLOW_VELOCITY.x, FLOW_VELOCITY.z);
        FLOW_ANGLE[1] = 15.0 * speed / r.maxAirSpeed;
    }

    private static void ship() {
        Signals.num(SHIP, "throttle", ShipVehicle::throttle);
        Signals.num(SHIP, "rudder", ShipVehicle::rudder);
        Signals.num(SHIP, "knots", s -> Math.abs(s.surge()) * KNOTS_PER_BLOCK_PER_TICK);
        Signals.num(SHIP, "max_knots", s -> topSpeed(s) * KNOTS_PER_BLOCK_PER_TICK);
        Signals.num(SHIP, "ordered_knots", s -> Math.abs(s.throttle())
                * (s.throttle() < 0 ? s.params().maxSpeedBackward : topSpeed(s)) * KNOTS_PER_BLOCK_PER_TICK);
        Signals.num(SHIP, "course", s -> Mth.positiveModulo(Mth.rotLerp(partialTick(), s.yRotO, s.getYRot()) + 180.0f, 360.0f));
        Signals.num(SHIP, "keel", ShipVehicle::keelClearance);
        Signals.num(SHIP, "depth", ShipVehicle::depth);
        Signals.num(SHIP, "depth_setting", ShipVehicle::depthSetting);
        Signals.bool(SHIP, "submarine", ShipVehicle::isSubmarine);
        Signals.bool(SHIP, "afloat", ShipVehicle::afloat);
        Signals.bool(SHIP, "aground", ShipVehicle::aground);
        Signals.bool(SHIP, "shallow", ShipVehicle::shallow);
        Signals.bool(SHIP, "crush", s -> s.isSubmarine() && VehicleConfig.server().depthCaps() && s.depth() > s.params().crushDepth);
        Signals.bool(SHIP, "power", AbstractVehicle::hasPower);
        Signals.text(SHIP, "order", 32, s -> HudCache.translate(order(s.throttle())));
    }

    private static double topSpeed(ShipVehicle ship) {
        boolean submerged = ship.isSubmarine() && ship.depth() > 0.5f;
        return submerged ? ship.params().maxSpeedSubmerged : ship.params().maxSpeedForward;
    }

    private static String order(float throttle) {
        float magnitude = Math.abs(throttle);
        int step = magnitude > 0.875f ? 3 : magnitude > 0.625f ? 2 : magnitude > 0.375f ? 1 : magnitude > 0.05f ? 0 : -1;
        if (step < 0) {
            return "ui.combinedassault.helm.stop";
        }
        return throttle < 0 ? ASTERN[step] : AHEAD[step];
    }

    private static void walker() {
        Signals.num(WALKER, "speed", w -> Math.abs(w.getForwardSpeed()) * KMH_PER_BLOCK_PER_TICK);
        Signals.num(WALKER, "height", w -> w.stance(partialTick()));
        Signals.num(WALKER, "highest", WalkerVehicle::highest);
        Signals.num(WALKER, "lowest", WalkerVehicle::lowest);
        Signals.num(WALKER, "lowest_walking", WalkerVehicle::lowestWalking);
        Signals.num(WALKER, "off_balance", WalkerVehicle::offBalance);
        Signals.num(WALKER, "legs_lost", HudSignals::legsLost);
        Signals.text(WALKER, "gait", 32, w -> HudCache.translate("ui.combinedassault.walker." + gait(w)));
    }

    private static int legsLost(WalkerVehicle walker) {
        int lost = 0;
        for (var leg : walker.getSuspensionUnits()) {
            lost += leg.isDestroyed() || leg.isDetached() ? 1 : 0;
        }
        return lost;
    }

    private static String gait(WalkerVehicle walker) {
        if (walker.getDriver() == null) {
            return "parked";
        }
        if (walker.getForwardSpeed() != 0) {
            return walker.getForwardSpeed() < 0 ? "back" : walker.trotting() ? "trot" : "walk";
        }
        for (var leg : walker.getSuspensionUnits()) {
            if (leg instanceof LegUnit l && !l.planted() && !l.isDestroyed() && !l.isDetached()) {
                return "step";
            }
        }
        return "stand";
    }

    private static void payload() {
        Signals.bool(PAYLOAD, "loaded", p -> p.isLoaded());
        Signals.bool(PAYLOAD, "single", p -> p.isLoaded() && p.capacity() <= 1);
        Signals.text(PAYLOAD, "name", 48, p -> p.isLoaded() ? HudCache.payloadName(p.firstSynced()) : "");
        Signals.num(PAYLOAD, "remaining", p -> p.remaining());
        Signals.num(PAYLOAD, "capacity", p -> p.isLoaded() ? p.capacity() : 0);
        Signals.bool(PAYLOAD, "armed", p -> p.isArmed());
        Signals.bool(PAYLOAD, "live", p -> p.isLive());
        Signals.num(PAYLOAD, "arming", p -> p.armingRemaining() / 20.0);
        Signals.text(PAYLOAD, "arm_key", 16, p -> HudCache.keyName(PayloadKeys.ARM_PAYLOAD));
        Signals.text(PAYLOAD, "fire_key", 16, p -> HudCache.keyName(VehicleKeys.MAIN_WEAPON_SHOOT));
        Signals.bool(PAYLOAD, "armable", p -> p.payloadType() != PayloadTypes.SPEAKER);
        Signals.bool(PAYLOAD, "releasable", p -> p.payloadType() == PayloadTypes.WARHEAD);
        Signals.text(PAYLOAD, "release_key", 16, p -> HudCache.keyName(VehicleKeys.SECONDARY_WEAPON_SHOOT));
    }
}
