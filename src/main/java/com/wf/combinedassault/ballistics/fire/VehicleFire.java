package com.wf.combinedassault.ballistics.fire;

import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.ComponentState;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.ballistics.VehicleExplosion;
import com.wf.combinedassault.ballistics.spall.Spall;
import com.wf.combinedassault.vehicle.VehicleConfig;
import com.wf.combinedassault.vehicle.VehicleDamageTypes;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.wflib.armor.api.hull.HullFace;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.FireSounds;
import com.wf.wflib.fire.api.FireType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Fire aboard. Outside flame => {@link #heat}; past {@link #threshold} it burns: {@link #burn} grows and eats engine,
 * then fuel, tyres, ammunition ({@link Stage}), and the hull. Hull gone => burnt out, unless armoured
 * ({@link #ARMOURED_HULL}): that one dies only when its shells cook off. Server state; clients see {@code BURN}.
 */
public final class VehicleFire {

    /** Seconds alight until {@code kind} starts to burn, share of its health a second at full blaze. */
    private record Stage(ComponentKind kind, int after, float rate) {
    }

    private static final List<Stage> STAGES = List.of(new Stage(ComponentKind.ENGINE, 0, 0.035f),
            new Stage(ComponentKind.FUEL, 12, 0.03f), new Stage(ComponentKind.WHEEL, 18, 0.025f),
            new Stage(ComponentKind.AMMO, 40, 0.025f));
    /** Ticks in plain burning fuel that light a vehicle of {@link #REFERENCE_KG}. */
    private static final float IGNITE_TICKS = 80;
    private static final float REFERENCE_KG = 6000;
    /** Steel shell round the combustibles, unless the flame is on the engine or fuel. */
    private static final float ARMOURED = 4;
    /** Side plate; thinner (jeeps, carriers, aircraft skin) burns out like a truck. */
    private static final float ARMOURED_MM = 20;
    private static final double SOFT_SPOT = 1.6;
    private static final float COOL = 0.25f;
    private static final float MAX_CONTACT = 3;
    private static final float GROWTH = 1 / (20 * 20f);
    private static final float KINDLED = 0.15f;
    private static final float HULL_RATE = 0.012f;
    static final float ARMOURED_HULL = 0.4f;
    /** Engine and fuel both burnt out: the fire starves in this many ticks. */
    private static final float STARVE = 1 / (20 * 20f);
    private static final float RAIN = 1 / (20 * 45f);
    private static final float DOUSE = 0.02f;
    /** Wet or smothered: will not catch again. */
    private static final int QUENCHED_TICKS = 10 * 20;
    private static final int SUPPRESS_TICKS = 2 * 20;
    private static final float CREW_RADIUS = 1.6f, CREW_HEAT = 2;

    private final AbstractVehicle vehicle;
    private float heat;
    private float burn;
    private int alight;
    private int quenched;
    private int spent;
    private boolean ownOxygen;
    private boolean engineBroken, fuelBroken;
    @Nullable
    private UUID lighter;
    private int heatedTick;
    private float heatedNow;

    public VehicleFire(AbstractVehicle vehicle) {
        this.vehicle = vehicle;
    }

    public boolean burning() {
        return burn > 0;
    }

    /** Outside heat taken so far. */
    public float heat() {
        return heat;
    }

    /** 0..1. */
    public float burn() {
        return burn;
    }

    /** Automatic extinguisher charges left. */
    public int charges() {
        return Math.max(0, vehicle.fireSuppression - spent);
    }

    /** @return a spent charge was replaced */
    public boolean recharge() {
        if (spent == 0 || burning()) {
            return false;
        }
        spent = 0;
        return true;
    }

    public static boolean armoured(AbstractVehicle vehicle) {
        return vehicle.armorProfile != null && vehicle.armorProfile.hullDefined()
                && vehicle.armorProfile.nominal(HullFace.SIDE) >= ARMOURED_MM;
    }

    /** Bulk slows a fire: 1 at {@link #REFERENCE_KG}, 4.6 at 60 t. */
    private float bulk() {
        return Math.max(0.5f, (float) Math.cbrt(Math.pow(vehicle.unladenMass() / REFERENCE_KG, 2)));
    }

    private float threshold(@Nullable Vec3 at) {
        return IGNITE_TICKS * bulk() * (armoured(vehicle) && !(at != null && softSpot(at)) ? ARMOURED : 1);
    }

    private boolean softSpot(Vec3 at) {
        for (VehicleSystems.Cell cell : VehicleSystems.cells(vehicle)) {
            if (cell.kind() == ComponentKind.ENGINE || cell.kind() == ComponentKind.FUEL) {
                for (VehicleSystems.Member member : cell.members()) {
                    Vec3 anchor = member.anchor(vehicle);
                    if (anchor != null && anchor.distanceToSqr(at) < SOFT_SPOT * SOFT_SPOT) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Flame of {@code kelvin} on the hull at {@code at}. */
    public void heat(FireType type, Vec3 at, float ticks, @Nullable Entity source) {
        if (!enabled() || vehicle.isDestroyed() || quenched > 0 && !type.survivesWater) {
            return;
        }
        if (heatedTick != vehicle.tickCount) {
            heatedTick = vehicle.tickCount;
            heatedNow = 0;
        }
        float add = Math.min(ticks * type.heat / FireType.NORMAL.heat, MAX_CONTACT - heatedNow);
        if (add <= 0) {
            return;
        }
        heatedNow += add;
        heat += add;
        if (!burning() && heat >= IGNITE_TICKS * bulk() && heat >= threshold(at)) {
            ignite(type, source);
        }
    }

    public void ignite(FireType type, @Nullable Entity source) {
        if (!enabled() || burning() || vehicle.isDestroyed()) {
            return;
        }
        burn = KINDLED;
        alight = 0;
        ownOxygen = type.survivesWater;
        lighter = source == null ? null : source.getUUID();
        tellCrew("message.combinedassault.fire.burning", ChatFormatting.RED);
        vehicle.playSound(VehicleSoundEvents.FIRE_IGNITE.get(), 2.5f, 1);
        sync();
    }

    /** @param smothers foam: thermite too; water: it burns on */
    public void douse(float amount, boolean smothers) {
        if (ownOxygen && !smothers && burning()) {
            return;
        }
        heat = 0;
        if (burning()) {
            burn -= amount;
            if (burn <= 0) {
                out();
            }
        }
    }

    public void out() {
        burn = 0;
        heat = 0;
        alight = 0;
        ownOxygen = false;
        quenched = QUENCHED_TICKS;
        vehicle.playSound(FireSounds.QUENCH.get(), 1.5f, 1);
        tellCrew("message.combinedassault.fire.out", ChatFormatting.GREEN);
        sync();
    }

    public void tick(ServerLevel level) {
        if (vehicle.isDestroyed()) {
            if (burning()) {
                burn = 0;
                sync();
            }
            return;
        }
        if (quenched > 0) {
            quenched--;
        }
        if (vehicle.tickCount % 20 == 0) {
            breaks();
        }
        if (!burning()) {
            if (heat > 0 && heatedTick != vehicle.tickCount) {
                heat = Math.max(0, heat - COOL);
            }
            return;
        }
        alight++;
        if (ownOxygen && alight > FireType.THERMITE.burnTicks) {
            ownOxygen = false;
        }
        if (charges() > 0 && alight >= SUPPRESS_TICKS && !ownOxygen) {
            spent++;
            out();
            return;
        }
        Vec3 seat = site(ComponentKind.ENGINE);
        if (!ownOxygen && vehicle.isInWater() && !level.getFluidState(BlockPos.containing(seat)).isEmpty()) {
            out();
            return;
        }
        boolean starved = broken(ComponentKind.ENGINE) && (broken(ComponentKind.FUEL) || vehicle.getEnergy() <= 0);
        burn += starved ? -STARVE : GROWTH;
        if (!ownOxygen && level.isRainingAt(BlockPos.containing(vehicle.getX(), vehicle.getBoundingBox().maxY + 1, vehicle.getZ()))) {
            burn -= RAIN + GROWTH;
        }
        burn = Math.min(1, burn);
        if (burn <= 0) {
            out();
            return;
        }
        drip(level);
        if (alight % 20 == 0) {
            second(level, seat);
        }
    }

    private void second(ServerLevel level, Vec3 seat) {
        sync();
        float pace = burn / Math.max(1, Mth.sqrt(bulk()));
        boolean cookOff = false;
        for (VehicleSystems.Cell cell : VehicleSystems.cells(vehicle)) {
            for (Stage stage : STAGES) {
                if (stage.kind != cell.kind() || alight < stage.after * 20) {
                    continue;
                }
                boolean before = cell.failed();
                for (VehicleSystems.Member member : cell.members()) {
                    member.setHealth(Math.max(0, member.health() - member.maxHealth() * stage.rate * pace));
                }
                cookOff |= cell.kind() == ComponentKind.AMMO && !before && cell.failed() && VehicleExplosion.shellsAboard(vehicle);
            }
        }
        Entity source = lighter == null ? null : level.getEntity(lighter);
        Spall.exposeCrew(vehicle, seat, CREW_RADIUS, CREW_HEAT * burn, source);
        boolean armoured = armoured(vehicle);
        float floor = armoured ? vehicle.getMaxHealth() * ARMOURED_HULL : 0;
        if (vehicle.getHealth() > floor) {
            vehicle.setHealth(Math.max(floor, vehicle.getHealth() - vehicle.getMaxHealth() * HULL_RATE * pace));
        }
        if (cookOff) {
            vehicle.hullComponents().cookOff();
        } else if (armoured || vehicle.getHealth() > 0) {
            return;
        } else {
            for (VehicleSystems.Cell cell : VehicleSystems.cells(vehicle)) {
                cell.members().forEach(member -> member.setHealth(0));
            }
        }
        vehicle.hurt(VehicleDamageTypes.Sources.thermite(level.registryAccess(), vehicle, source, seat), 1);
    }

    /** Burning fuel runs out: one falling flame, more often the fiercer the fire and the worse the leak. */
    private void drip(ServerLevel level) {
        if (vehicle.isElectric() || vehicle.getEnergy() <= 0) {
            return;
        }
        int every = Math.round((broken(ComponentKind.FUEL) ? 10 : 30) / Math.max(burn, 0.25f));
        if (alight % every != 0) {
            return;
        }
        Vec3 at = site(ComponentKind.FUEL);
        double spread = vehicle.getBbWidth() * 0.15;
        FireLingeringEntity.spawn(level, at.x + vehicle.getRandom().nextGaussian() * spread, vehicle.getY() + 0.4,
                at.z + vehicle.getRandom().nextGaussian() * spread, 0.5f + 0.4f * burn, 0.8f,
                80 + vehicle.getRandom().nextInt(60), FireType.NORMAL).shedBy(vehicle);
    }

    /** A running engine or a full tank shot to pieces catches fire. */
    private void breaks() {
        boolean engine = broken(ComponentKind.ENGINE), fuel = broken(ComponentKind.FUEL);
        boolean first = vehicle.tickCount <= 20;
        if (!first && !vehicle.isElectric() && vehicle.getEnergy() > 0 && quenched == 0
                && (engine && !engineBroken && vehicle.getPower() > 0 || fuel && !fuelBroken)) {
            ignite(FireType.NORMAL, null);
        }
        engineBroken = engine;
        fuelBroken = fuel;
    }

    private boolean broken(ComponentKind kind) {
        boolean any = false;
        for (VehicleSystems.Cell cell : VehicleSystems.cells(vehicle)) {
            if (cell.kind() == kind) {
                any = true;
                if (cell.state() != ComponentState.BROKEN) {
                    return false;
                }
            }
        }
        return any;
    }

    private Vec3 site(ComponentKind kind) {
        for (VehicleSystems.Cell cell : VehicleSystems.cells(vehicle)) {
            if (cell.kind() == kind) {
                for (VehicleSystems.Member member : cell.members()) {
                    Vec3 at = member.anchor(vehicle);
                    if (at != null) {
                        return at;
                    }
                }
            }
        }
        return vehicle.getBoundingBox().getCenter();
    }

    private void tellCrew(String key, ChatFormatting colour) {
        for (Entity rider : vehicle.getPassengers()) {
            if (rider instanceof Player player) {
                player.displayClientMessage(Component.translatable(key).withStyle(colour), true);
            }
        }
    }

    private void sync() {
        vehicle.getEntityData().set(AbstractVehicle.BURN, burn);
    }

    private static boolean enabled() {
        return VehicleConfig.fire();
    }

    public void save(CompoundTag tag) {
        CompoundTag fire = new CompoundTag();
        fire.putFloat("burn", burn);
        fire.putInt("alight", alight);
        fire.putInt("spent", spent);
        tag.put("Fire", fire);
    }

    public void load(CompoundTag tag) {
        CompoundTag fire = tag.getCompound("Fire");
        burn = fire.getFloat("burn");
        alight = fire.getInt("alight");
        spent = fire.getInt("spent");
        sync();
    }
}
