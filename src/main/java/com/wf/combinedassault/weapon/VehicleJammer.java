package com.wf.combinedassault.weapon;

import com.wf.combinedassault.ballistics.component.StationSupport;
import com.wf.combinedassault.pack.sync.PartUnitSyncData;
import com.wf.combinedassault.pack.sync.SyncDataSerializers;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.data.VehicleJammerWeaponData;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.Interference;
import com.wf.wflib.recon.api.SourceIds;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * RF jammer ({@link Interference}): each press of the fire key switches it. Runs on without its operator; a jammer
 * selected on the same station takes over from the running one.
 */
public class VehicleJammer extends AbstractVehicleWeapon<VehicleJammerWeaponData> implements SwitchedWeapon {

    /** Held key repeats every tick; a gap above this is a fresh press. */
    private static final int HELD_GAP = 2;

    private record Key(UUID vehicle, int part, Interference.Scope scope) {
    }

    private int lastCall = Integer.MIN_VALUE;
    private boolean on;

    public VehicleJammer(AbstractVehicle vehicle, WeaponUnit unit, int index, VehicleJammerWeaponData data, String serializeId) {
        super(vehicle, unit, index, data, serializeId);
    }

    @Override
    public boolean hasAmmo() {
        return true;
    }

    @Override
    public boolean running() {
        return on;
    }

    /** Antenna up, station whole, power for one more tick. */
    public boolean ready() {
        return weaponUnit.supportSettled() && !weaponUnit.isDestroyed() && !vehicle.isDestroyed()
                && StationSupport.powered(weaponUnit) && (!weaponUnit.needPower || vehicle.hasPower())
                && vehicle.getEnergy() >= getData().energyPerTick;
    }

    @Override
    public boolean shoot(List<AimContext> aimContexts, LivingEntity shooter) {
        int now = vehicle.tickCount;
        boolean fresh = lastCall == Integer.MIN_VALUE || now - lastCall > HELD_GAP;
        lastCall = now;
        if (fresh) {
            boolean was = on;
            if (!toggle() && !was && !weaponUnit.supportSettled() && shooter instanceof Player player) {
                player.displayClientMessage(Component.translatable("tips.jammer.stowed"), true);
            }
        }
        return false;
    }

    /** @return false: could not start */
    public boolean toggle() {
        boolean may = on || ready();
        on = !on && may;
        return may;
    }

    @Override
    public void onClientFire() {
    }

    @Override
    public void onSwitchTo() {
        super.onSwitchTo();
        for (AbstractVehicleWeapon<?> other : weaponUnit.weapons) {
            if (other != this && other instanceof VehicleJammer jammer && jammer.on) {
                jammer.on = false;
                on = true;
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!on || !(vehicle.level() instanceof ServerLevel level)) {
            return;
        }
        if (!ready()) {
            on = false;
            return;
        }
        vehicle.setEnergy(vehicle.getEnergy() - getData().energyPerTick);
        radiate(level, Interference.Scope.TARGET);
        if (getData().directional()) {
            radiate(level, Interference.Scope.SENSOR);
        }
    }

    private void radiate(ServerLevel level, Interference.Scope scope) {
        VehicleJammerWeaponData d = getData();
        Vec3 aim = d.directional() ? weaponUnit.worldVec().normalize() : null;
        Interference.put(level, new Key(vehicle.getUUID(), weaponUnit.getIndex(), scope), new Interference.Area(
                Band.RADAR, scope, weaponUnit.aimContext().from, d.range, (float) Math.pow(d.rangeLeft, 4),
                level.getGameTime() + 2, 0, aim, Math.cos(Math.toRadians(d.angle / 2)), SourceIds.of(vehicle)));
    }

    @Override
    public void defineSyncData(PartUnitSyncData syncData) {
        super.defineSyncData(syncData);
        syncData.define(SyncDataSerializers.BOOLEAN, value -> on = value, () -> on, false);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        tag.putBoolean("On", on);
        return tag;
    }

    @Override
    public void deserializeNBT(@NotNull HolderLookup.Provider provider, @NotNull CompoundTag nbt) {
        super.deserializeNBT(provider, nbt);
        on = Nbt.getBoolean(nbt, "On");
    }
}
