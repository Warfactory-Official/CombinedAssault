package com.wf.combinedassault.props.flag;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.flag.api.BannerMotion;
import com.wf.wflib.flag.api.Breeze;
import com.wf.wflib.flag.api.ClothMotion;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.api.FlagSize;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.props.flag.client.VehicleFlagRenderer;
import com.wf.combinedassault.props.flag.message.ServerFlagSync;
import com.wf.combinedassault.props.part.DecorationUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.data.PartUnitData;
import com.wf.combinedassault.vehicle.part.data.PartUnitPojo;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.TickTask;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Flag in the frame of the hit-mesh node it was put on ({@code baseBoneName}, {@code offsetFromBone}), so clip-driven
 * doors carry it. Quaternion facing: the base class's Euler angles degenerate on a roof.
 */
public final class FlagUnit extends DecorationUnit {
    private static final String TAG = "Flag";
    private static final float POLE_GRIP = 0.12f;
    private static final float PAINT_GRIP = 0.06f;
    private static final int FACTION_POLL = 20;

    public boolean painted;
    /** Cloth without a pole, hung by its top edge: node frame +Y up, +Z out of the picture. */
    public boolean hanging;
    public FlagChoice choice = FlagDefaults.PLAIN;
    /** Node frame; cloth: +Y pole; paint: +Z out of the hull, +Y picture up. */
    public final Quaternionf facing = new Quaternionf();
    /** Paint: room on the hull. Cloth: unused. */
    public float roomWidth;
    public float roomHeight;
    /** Picture width / height when placed. */
    public float aspect = 1.5f;
    /** WarForge flag id of a {@link FlagImage.Faction}; server-resolved, "" = none. */
    public String factionFlag = "";

    public final ClothMotion cloth = new ClothMotion();
    public final BannerMotion banner = new BannerMotion();
    @Nullable
    private Vec3 lastPosition;

    public FlagUnit(String id, AbstractVehicle vehicle) {
        super(id.hashCode(), vehicle, new PartUnitData(pojo(id)));
        offsetFromBone = Vec3.ZERO;
    }

    private static PartUnitPojo pojo(String id) {
        PartUnitPojo pojo = new PartUnitPojo();
        pojo.id = id;
        return pojo;
    }

    public static boolean isFlag(CompoundTag tag) {
        return tag.contains(TAG);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        CompoundTag flag = new CompoundTag();
        flag.putBoolean("Painted", painted);
        flag.putBoolean("Hanging", hanging);
        flag.putString("Image", choice.image().toString());
        flag.putString("Size", choice.size().getSerializedName());
        flag.putBoolean("Banner", choice.banner());
        flag.putFloat("Aspect", aspect);
        flag.putFloat("X", facing.x);
        flag.putFloat("Y", facing.y);
        flag.putFloat("Z", facing.z);
        flag.putFloat("W", facing.w);
        flag.putFloat("RoomWidth", roomWidth);
        flag.putFloat("RoomHeight", roomHeight);
        flag.putString("FactionFlag", factionFlag);
        tag.put(TAG, flag);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        super.deserializeNBT(provider, tag);
        CompoundTag flag = Nbt.getCompound(tag, TAG);
        painted = Nbt.getBoolean(flag, "Painted");
        hanging = Nbt.getBoolean(flag, "Hanging");
        FlagImage image = FlagImage.parse(Nbt.getString(flag, "Image"));
        choice = new FlagChoice(image == null ? new FlagImage.Resource(FlagDefaults.WHITE) : image,
                FlagSize.byName(Nbt.getString(flag, "Size")), Nbt.getBoolean(flag, "Banner"));
        aspect = Nbt.getFloat(flag, "Aspect");
        facing.set(Nbt.getFloat(flag, "X"), Nbt.getFloat(flag, "Y"), Nbt.getFloat(flag, "Z"), Nbt.getFloat(flag, "W"));
        roomWidth = Nbt.getFloat(flag, "RoomWidth");
        roomHeight = Nbt.getFloat(flag, "RoomHeight");
        factionFlag = Nbt.getString(flag, "FactionFlag");
    }

    public ItemStack item() {
        return FlagContent.stack(painted, choice, factionFlag);
    }

    /** Flag frame -> world, relative to {@code view}; null: no such node. */
    @Nullable
    public Matrix4f pose(Vec3 view, Matrix4f out) {
        VehicleHits hits = vehicle.hits();
        int node = hits == null ? -1 : hits.model().indexOf(baseBoneName);
        return node < 0 ? null : hits.pose(node, view, out)
                .translate((float) offsetFromBone.x, (float) offsetFromBone.y, (float) offsetFromBone.z).rotate(facing);
    }

    /** Fraction along {@code from -> to} of the pole or the painted area, or NaN. */
    public double clip(Vec3 from, Vec3 to) {
        Matrix4f pose = pose(from, new Matrix4f());
        if (pose == null) {
            return Double.NaN;
        }
        pose.invert();
        Vector3f start = pose.transformPosition(new Vector3f());
        Vector3f end = pose.transformPosition(to.subtract(from).toVector3f());
        float height = choice.size().height;
        float top = ClothMotion.POLE * height;
        AABB box = painted
                ? new AABB(-roomWidth / 2, -roomHeight / 2, -PAINT_GRIP, roomWidth / 2, roomHeight / 2, PAINT_GRIP)
                : hanging ? new AABB(-choice.edge(aspect) / 2, -choice.drop(aspect), -POLE_GRIP, choice.edge(aspect) / 2, 0, POLE_GRIP)
                : new AABB(-POLE_GRIP, 0, -POLE_GRIP, POLE_GRIP, top, POLE_GRIP);
        Vec3 a = new Vec3(start);
        Vec3 b = new Vec3(end);
        return box.contains(a) ? 0 : box.clip(a, b).map(at -> at.distanceTo(a) / b.distanceTo(a)).orElse(Double.NaN);
    }

    /** Base class's box would swallow part clicks along the whole view ray. */
    @Override
    public List<OBB> getOBBs() {
        return List.of();
    }

    @Override
    public boolean onInteract(Player player, InteractionHand hand) {
        return true;
    }

    @Override
    public void tick() {
        if (vehicle.level().isClientSide()) {
            if (!painted) {
                tickCloth();
            }
            return;
        }
        VehicleHits hits = vehicle.hits();
        int node = hits == null ? -1 : hits.model().indexOf(baseBoneName);
        PartUnit<?> part = node < 0 ? null : hits.part(node);
        if (part != null && part.isDetached()) {
            // Not now: the decoration map is being iterated.
            vehicle.getServer().tell(new TickTask(vehicle.getServer().getTickCount(), this::drop));
            return;
        }
        if (choice.image() instanceof FlagImage.Faction && (vehicle.tickCount + getIndex()) % FACTION_POLL == 0) {
            pollFaction();
        }
    }

    private void drop() {
        if (vehicle.getDecorationUnits().remove(getId(), this)) {
            Vec3 at = vehicle.position();
            vehicle.level().addFreshEntity(new ItemEntity(vehicle.level(), at.x, at.y + 1, at.z, item()));
            PacketDistributor.sendToPlayersTrackingEntity(vehicle, ServerFlagSync.removed(this));
        }
    }

    public void pollFaction() {
        String now = choice.image() instanceof FlagImage.Faction faction ? WarforgeCompat.factionFlag(faction.id()) : "";
        if (!now.equals(factionFlag)) {
            factionFlag = now;
            PacketDistributor.sendToPlayersTrackingEntity(vehicle, ServerFlagSync.of(this));
        }
    }

    private void tickCloth() {
        Vec3 at = vehicle.position();
        Vec3 travel = lastPosition == null ? Vec3.ZERO : at.subtract(lastPosition);
        lastPosition = at;
        Matrix4f pose = pose(at, new Matrix4f());
        if (pose == null) {
            return;
        }
        Vector3f wind = Breeze.at(vehicle.level().getGameTime()).sub(travel.toVector3f());
        if (hanging) {
            Vec3 edge = at.add(new Vec3(pose.getTranslation(new Vector3f())));
            float height = choice.drop(aspect);
            var ground = vehicle.level().clip(new ClipContext(edge, edge.subtract(0, height, 0), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, vehicle));
            pose.invert();
            banner.tick(pose.transformDirection(new Vector3f(0, -1, 0)), pose.transformDirection(wind),
                    (float) (edge.y - ground.getLocation().y) / height);
            return;
        }
        cloth.tick(pose.invert().transformDirection(wind), vehicle.isDestroyed());
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void render(PoseStack poseStack, MultiBufferSource buffers, int packedLight, float partialTick) {
        VehicleFlagRenderer.draw(this, poseStack.last().pose(), packedLight, partialTick);
    }

    @Override
    public void crossed(Turn turn) {
        if (lastPosition != null) {
            lastPosition = turn.point(lastPosition);
        }
    }
}
