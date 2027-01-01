package com.wf.combinedassault.uav;

import com.wf.combinedassault.ballistics.component.StationSupport;
import com.wf.combinedassault.uav.autonomy.VehicleDrone;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.pojo.RemoteInfo;
import com.wf.combinedassault.vehicle.remote.RemoteRole;
import com.wf.combinedassault.weapon.kit.Loadouts;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.wflib.cam.api.Datalink;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.drone.api.ControllableDrone;
import com.wf.wflib.drone.api.DroneState;
import com.wf.wflib.drone.api.DroneTracker;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.recon.api.Telemetry;
import com.wf.wflib.recon.api.TelemetryKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

/** Operated from the parked body of whoever flew it last, over a datalink; flies its own program when it has one. */
public final class UavRole implements RemoteRole {

    private static final float LINK_QUANTUM = 1f / 64f;

    private final AbstractVehicle vehicle;
    private final RemoteInfo info;
    @Nullable
    private final VehicleDrone drone;
    /** Last player to fly it: its datalink keeps reporting to them while it flies itself. */
    @Nullable
    private UUID operator;

    public UavRole(AbstractVehicle vehicle, RemoteInfo info) {
        this.vehicle = vehicle;
        this.info = info;
        this.drone = info.autonomy == null ? null : new VehicleDrone(vehicle, info.autonomy);
    }

    public RemoteInfo info() {
        return info;
    }

    public double range() {
        return UavConfig.get().range(info.linkRange);
    }

    public double netKg() {
        return UavConfig.get().netKg(info.netMaxKg);
    }

    @Override
    public boolean operated() {
        return !info.crewed || vehicle.isDetachedBodyActive();
    }

    @Override
    public boolean linkable() {
        return true;
    }

    @Override
    @Nullable
    public ControllableDrone drone() {
        return drone;
    }

    @Nullable
    public VehicleDrone vehicleDrone() {
        return drone;
    }

    @Override
    public void tick() {
        if (info.crewed && vehicle.isDetachedBodyActive() && vehicle.getDetachedOperators().isEmpty()) {
            vehicle.clearDetachedBodyAnchors();
        }
        tickLink();
        if (stunned()) {
            vehicle.setPower(0);
            if (drone != null) {
                drone.flight().setState(DroneState.IDLE);
            }
        }
        if (drone != null) {
            drone.tick();
        }
    }

    /** Remote pilot's link from their parked body to the camera seat. */
    private void tickLink() {
        float link = StationSupport.link(vehicle);
        Entity driver = vehicle.getDriver();
        if (operated() && driver != null && vehicle.seats.size() > info.cameraSeat) {
            UavCamera camera = new UavCamera(vehicle, this);
            link = Math.min(link, Datalink.quality((ServerLevel) vehicle.level(), camera.spec(),
                    Datalink.operatorAt(driver), vehicle, camera.eye(), ReconOwners.owningEntity(driver)));
        }
        float before = vehicle.link();
        if (Math.abs(link - before) >= LINK_QUANTUM || link == 1f && before != 1f) {
            vehicle.getEntityData().set(AbstractVehicle.LINK, link);
        }
    }

    @Override
    public boolean linkLost() {
        return operated() && !Datalink.usable(vehicle.link());
    }

    /** EMP'd and light enough for a drone net; heavier => link only. */
    @Override
    public boolean stunned() {
        return vehicle.level() instanceof ServerLevel level && Datalink.jammed(level, vehicle)
                && vehicle.physicsEngine.mass <= netKg();
    }

    @Override
    @Nullable
    public Telemetry telemetry() {
        if (vehicle.isDestroyed() || drone != null && drone.orders().isClassified()) {
            return null;
        }
        return new Telemetry(TelemetryKind.DRONE, vehicle.getVehicleId().getPath(), side(), operator);
    }

    @Override
    @Nullable
    public UUID side() {
        UUID team = ReconOwners.owningEntity(vehicle);
        if (team == null && operator != null) {
            team = WarforgeCompat.factionOfPlayer(operator);
        }
        return team;
    }

    @Override
    public boolean engageable() {
        return operated() && !vehicle.isDestroyed() && !vehicle.isRemoved();
    }

    @Override
    public ContactClass interceptClass() {
        return drone != null ? ContactClass.DRONE : ContactClass.VEHICLE;
    }

    /** Never boarded by hand; still armed by hand. */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!vehicle.level().isClientSide() && hand == InteractionHand.MAIN_HAND
                && (MissileHolderUnit.tryLoad(vehicle, player.getItemInHand(hand))
                || Loadouts.strap(player, vehicle, player.getItemInHand(hand)))) {
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    /** Ride is always remote: the real position is recorded before tick 1, or a fresh drone has no anchor to return them to. */
    @Override
    public void entered(LivingEntity rider) {
        if (operated() && rider instanceof ServerPlayer player) {
            vehicle.setDetachedBodyAnchor(player, player.position());
            operator = player.getUUID();
        }
    }

    @Override
    public void added() {
        if (drone != null) {
            DroneTracker.track(drone);
        }
    }

    @Override
    public void removed() {
        if (drone != null) {
            DroneTracker.untrack(drone);
            drone.release();
        }
    }

    @Override
    @Nullable
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (operator != null) {
            Nbt.putUUID(tag, "Operator", operator);
        }
        if (drone != null) {
            tag.put("Drone", drone.save());
        }
        return tag;
    }

    @Override
    public void load(CompoundTag tag) {
        operator = Nbt.hasUUID(tag, "Operator") ? Nbt.getUUID(tag, "Operator") : null;
        if (drone != null && Nbt.contains(tag, "Drone")) {
            drone.load(Nbt.getCompound(tag, "Drone"));
        }
    }

    @Override
    public void crossed(Turn turn) {
        if (this.drone != null) {
            this.drone.crossed(turn);
        }
    }
}
