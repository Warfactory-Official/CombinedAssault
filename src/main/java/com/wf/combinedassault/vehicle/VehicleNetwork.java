package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.radar.RadarConfig;
import com.wf.combinedassault.radar.ReconBridge;
import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.pojo.NetworkNodeInfo;
import com.wf.wflib.recon.api.ReconLink;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Vehicle on the WFLib network, server side. Passive: joins an own or allied network while in reach of one of its
 * nodes, never carries it further. Provider ({@link NetworkNodeInfo}): a node itself while parked and powered. No
 * link => a network of its own, so its sensors keep working for its crew alone.
 */
public final class VehicleNetwork {

    private static final int REFRESH = 20;
    private static final double STILL_SQR = 0.02 * 0.02;

    private record Node(BlockPos pos, long netId) {
    }

    /** Nodes of unloaded providers, kept relaying by WFLib. Not saved, as the grid. */
    private static final Map<UUID, Node> UNLOADED = new HashMap<>();

    private final AbstractVehicle vehicle;
    @Nullable
    private NetworkNodeInfo info;
    @Nullable
    private SwitchableUnit<?> mast;
    @Nullable
    private Node node;
    private long netId;
    private boolean linked;
    private long nextLook = Long.MIN_VALUE;
    private int still;
    @Nullable
    private Vec3 last;

    public VehicleNetwork(AbstractVehicle vehicle) {
        this.vehicle = vehicle;
    }

    public static void clear() {
        UNLOADED.clear();
    }

    public void configure(@Nullable NetworkNodeInfo info) {
        this.info = info;
        this.mast = null;
        if (info != null && info.needsOn != null) {
            if (!(vehicle.getPartUnit(info.needsOn).orElse(null) instanceof SwitchableUnit<?> part)) {
                throw new IllegalArgumentException(vehicle.getVehicleId() + ": network_node.needs_on " + info.needsOn + " is not a switchable part");
            }
            this.mast = part;
        }
    }

    /** Network this vehicle's sensors feed and its crew reads. */
    public long netId() {
        look();
        return netId;
    }

    /** On a network others are on too. */
    public boolean linked() {
        look();
        return linked;
    }

    public boolean relaying() {
        return node != null;
    }

    /** 0 folded .. 1 up. */
    private float raised() {
        PartClipTracks clips = vehicle.clipTracks();
        PartClipTracks.Track track = clips == null ? null : clips.track(mast.getId());
        return track == null ? mast.isOn() ? 1 : 0 : track.progress(1);
    }

    private boolean up() {
        return mast == null || mast.isOn() && !mast.isDestroyed() && raised() == 1;
    }

    /** Most the vehicle may drive now, blocks per tick; 0: antenna not folded. Shot-up antenna: free, it folds no more. */
    public float speedLimit() {
        return mast == null || mast.isDestroyed() || !mast.isOn() && raised() == 0 ? Float.MAX_VALUE : 0;
    }

    /** Why {@code part} may not be switched now; null: it may, or is not the antenna. */
    @Nullable
    public Component refusal(PartUnit<?> part) {
        if (mast == null || part != mast) {
            return null;
        }
        if (vehicle.getDeltaMovement().horizontalDistanceSqr() > STILL_SQR) {
            return Component.translatable("vehicle.combinedassault.mast.moving");
        }
        return mast.isOn() || vehicle.hasPower() ? null : Component.translatable("vehicle.combinedassault.mast.no_power");
    }

    private void look() {
        if (!(vehicle.level() instanceof ServerLevel level) || level.getLevelData().getGameTime() < nextLook) {
            return;
        }
        nextLook = level.getLevelData().getGameTime() + REFRESH;
        if (node != null) {
            netId = node.netId;
            linked = true;
            return;
        }
        ReconLink.Access access = ReconLink.join(level, ReconOwners.owningEntity(vehicle), antenna(), null);
        linked = access != null;
        netId = linked ? access.netId() : ReconNet.netId(vehicle.getUUID());
    }

    private Vec3 antenna() {
        return vehicle.position().add(0, info != null ? info.mast : vehicle.getBbHeight(), 0);
    }

    public void tick(ServerLevel level) {
        if (speedLimit() == 0 && (vehicle.controlUnit.forward || vehicle.controlUnit.backward)
                && level.getLevelData().getGameTime() % REFRESH == 0 && vehicle.getDriver() instanceof Player driver) {
            driver.displayClientMessage(Component.translatable("vehicle.combinedassault.mast.raised"), true);
        }
        if (info == null) {
            return;
        }
        Vec3 at = vehicle.position();
        still = last != null && at.subtract(last).horizontalDistanceSqr() < STILL_SQR ? still + 1 : 0;
        last = at;
        Node left = UNLOADED.remove(vehicle.getUUID());
        if (left != null) {
            node = left;
            still = RadarConfig.get().relayParkedTicks();
        }
        if (still < RadarConfig.get().relayParkedTicks() || !up() || !vehicle.hasPower() || vehicle.isDestroyed()
                || ReconBridge.inWater(level, antenna())) {
            drop(level);
            return;
        }
        BlockPos pos = vehicle.blockPosition();
        if (node == null || !node.pos.equals(pos) || level.getLevelData().getGameTime() % REFRESH == 0) {
            UUID side = ReconOwners.owningEntity(vehicle);
            Node next = new Node(pos, ReconNet.netId(side));
            if (!next.equals(node)) {
                drop(level);
                node = next;
                nextLook = Long.MIN_VALUE;
            }
        }
        ReconNet.registerNode(level, node.pos, node.netId, info.linkRange * RadarConfig.get().relayRangeScale(),
                info.mast, true, vehicle.getDisplayName().getString());
    }

    private void drop(ServerLevel level) {
        if (node != null) {
            ReconNet.unregisterNode(level, node.pos, node.netId);
            node = null;
            nextLook = Long.MIN_VALUE;
        }
    }

    /** @param unloaded saved with its chunk, still standing there */
    public void removed(ServerLevel level, boolean unloaded) {
        if (node == null) {
            return;
        }
        if (unloaded) {
            ReconNet.holdNode(level, node.pos, node.netId);
            UNLOADED.put(vehicle.getUUID(), node);
        } else {
            drop(level);
        }
    }
}
