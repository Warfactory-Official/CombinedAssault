package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.dynamics.Attitude;
import com.wf.combinedassault.hud.HudConfig;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.client.ClientAssetsManager;
import com.wf.combinedassault.pack.part.PartUnitEntry;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.ICustomVehicle;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.vehicle.part.data.PartMount;
import com.wf.combinedassault.render.model.VehicleModel;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.gltf.GltfPose;
import com.wf.gemrender.iris.ShaderPacks;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.api.client.CarryLook;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.entity.PartEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static com.wf.combinedassault.vehicle.entity.ICustomVehicle.TAG_VEHICLE_ID;

/**
 * Translucent rest-pose ghost of the held vehicle spawn item where a click would put it: ground / water
 * ({@link VehicleSpawnItem#aim}) or a carrier's mount ({@link VehicleMounts#target}). Same decisions as the server's.
 * Tint multiplies the model's own texture (direct path has no flat-colour look).
 */
@OnlyIn(Dist.CLIENT)
public final class PlacementGhost {

    private static final DrawLook LOOK = DrawLook.of(true, true, -1, false);
    private static final int VALID = 0x50E8FF;
    private static final int INVALID = 0xFF4040;
    private static final float ALPHA = 0.62F;
    private static final float PULSE = 0.12F;
    private static final String STOW = "stow";

    private static final Map<CustomData, Ghost> STOWED = new WeakHashMap<>();
    private static final Matrix4f POSE = new Matrix4f();
    private static final Matrix4f PART_POSE = new Matrix4f();
    private static final Quaternionf ROTATION = new Quaternionf();
    private static final Quaternionf LOCAL = new Quaternionf();

    /** Held stack's custom data this {@link #ghost} was built from; stack components are immutable => identity is the key. */
    @Nullable
    private static CustomData key;
    @Nullable
    private static Ghost ghost;

    private PlacementGhost() {
    }

    private static final class Mount {
        final ModelCache.Handle<GemRenderGltfModel> handle;
        final String node;
        GemRenderGltfModel bound;
        int slot;
        Matrix4f[] rest;

        Mount(PartMount mount) {
            this.handle = GemRenderModels.handle(mount.model());
            this.node = mount.node();
        }
    }

    /** Placed vehicle's models at rest, or {@code stowed} (hull clip {@link #STOW} run out). */
    static final class Ghost {
        final BaseVehicleData<?> data;
        final ResourceLocation vehicleId;
        final ResourceLocation displayId;
        final List<Mount> mounts = new ArrayList<>();
        GemRenderGltfModel hull;
        Matrix4f[] rest;
        Paint paint = Paint.NONE;
        /** Of {@link #hull}; {@link CarriedHardware}. */
        @Nullable
        CarryLook.Load load;
        private final boolean stowed;

        Ghost(BaseVehicleData<?> data, ResourceLocation vehicleId, ResourceLocation displayId, boolean stowed) {
            this.stowed = stowed;
            this.data = data;
            this.vehicleId = vehicleId;
            this.displayId = displayId;
            for (PartUnitEntry<?, ?> entry : data.getParts()) {
                for (PartMount mount : entry.data().getMounts()) {
                    if (mount.kit() == null) {
                        mounts.add(new Mount(mount));
                    }
                }
            }
        }

        /** Hull model once imported (null before); rebinds paint and mount slots when it changes. */
        @Nullable
        GemRenderGltfModel hull() {
            VehicleModel model = ClientAssetsManager.INSTANCE.getVehicleDisplay(displayId)
                    .map(display -> display.getVehicleModel()).orElse(null);
            GemRenderGltfModel gltf = model instanceof GemRenderVehicleModel gem ? gem.gltf() : null;
            if (gltf != hull) {
                hull = gltf;
                load = null;
                rest = gltf == null ? null : stowed ? stowed(gltf) : RestPalettes.of(gltf);
                paint = gltf == null ? Paint.NONE : VehiclePaints.forDisplay(displayId, gltf);
                for (Mount mount : mounts) {
                    mount.bound = null;
                }
            }
            return gltf;
        }

        private static Matrix4f[] stowed(GemRenderGltfModel gltf) {
            GltfAnimation clip = gltf.animation(STOW);
            if (clip == null) {
                return RestPalettes.of(gltf);
            }
            Matrix4f[] out = gltf.newPalette();
            GltfPose.evaluate(gltf.layout(), clip, clip.duration(), out);
            return out;
        }

        /** {@link #hull} non-null. */
        void draw(Matrix4f pose, int light, int argb, DirectPass pass, DrawLook look, Paint coat) {
            DirectRenderer.submitPalette(hull, rest, null, pose, light, OverlayTexture.NO_OVERLAY, argb, pass, VariantUv.NONE,
                    TextureSlots.NONE, look, coat, hull.paintReference(), rest);
            for (Mount mount : mounts) {
                GemRenderGltfModel model = mount.handle.get();
                if (model == null) {
                    continue;
                }
                if (mount.bound != model) {
                    mount.bound = model;
                    mount.slot = hull.layout().nodeTable().slotOfName(mount.node);
                    mount.rest = RestPalettes.of(model);
                }
                if (mount.slot < 0 || mount.slot >= rest.length) {
                    continue;
                }
                DirectRenderer.submitPalette(model, mount.rest, null, PART_POSE.set(pose).mul(rest[mount.slot]), light,
                        OverlayTexture.NO_OVERLAY, argb, pass, VariantUv.NONE, TextureSlots.NONE, look,
                        model.paintable() ? coat : Paint.NONE, model.paintReference(), mount.rest);
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !HudConfig.placementHologram()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || player.isSpectator() || LocalVehiclePlayer.instance().vehicle != null) {
            return;
        }
        ItemStack stack = player.getMainHandItem().getItem() instanceof VehicleSpawnItem ? player.getMainHandItem()
                : player.getOffhandItem().getItem() instanceof VehicleSpawnItem ? player.getOffhandItem()
                : Carry.carried(player).getItem() instanceof VehicleSpawnItem ? Carry.carried(player) : null;
        if (stack == null) {
            return;
        }
        Ghost current = ghostOf(stack);
        GemRenderGltfModel hull = current == null ? null : current.hull();
        if (hull == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 at;
        boolean valid;
        HitResult hit = minecraft.hitResult;
        Entity aimed = hit instanceof EntityHitResult entityHit
                ? entityHit.getEntity() instanceof PartEntity<?> part ? part.getParent() : entityHit.getEntity() : null;
        if (aimed instanceof AbstractVehicle carrier) {
            // Server: any vehicle takes the click; only a carrier with points turns it into a mount.
            if (!VehicleMounts.accepts(carrier)) {
                return;
            }
            VehicleMounts.Target target = VehicleMounts.target(carrier, player, current.data, current.vehicleId);
            valid = target.point() != null;
            if (valid) {
                at = VehicleMounts.worldPositionOf(carrier, target.point(), partialTick);
                LOCAL.set(carrier.rotYXZ(partialTick)).mul(Attitude.compose(target.point().yaw, target.point().pitch, target.point().roll, ROTATION));
                ROTATION.set(LOCAL);
            } else {
                at = hit.getLocation();
                Attitude.compose(player.getYRot(), 0, 0, ROTATION);
            }
        } else {
            VehicleSpawnItem.Aim aim = VehicleSpawnItem.aim(minecraft.level, player, current.data);
            valid = aim.fate() == VehicleSpawnItem.Fate.PLACE;
            at = aim.position();
            Attitude.compose(player.getYRot(), 0, 0, ROTATION);
        }

        Vec3 camera = event.getCamera().getPosition();
        Vec3 centre = current.data.getCenterOffset();
        POSE.translation((float) (at.x - camera.x), (float) (at.y - camera.y), (float) (at.z - camera.z))
                .translate((float) centre.x, (float) centre.y, (float) centre.z)
                .rotate(ROTATION)
                .translate((float) -centre.x, (float) -centre.y, (float) -centre.z);
        float pulse = (float) Math.sin((minecraft.level.getGameTime() + partialTick) * 0.25F);
        int argb = Math.round((ALPHA + PULSE * pulse) * 255F) << 24 | (valid ? VALID : INVALID);
        Paint paint = ShaderPacks.inUse() ? Paint.NONE : current.paint;
        current.draw(POSE, LightTexture.FULL_BRIGHT, argb, DirectPass.LEVEL, LOOK, paint);
    }

    @Nullable
    private static Ghost ghostOf(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != key) {
            key = data;
            ghost = data == null ? null : build(data.copyTag(), false);
        }
        return ghost;
    }

    @Nullable
    static Ghost stowed(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : STOWED.computeIfAbsent(data, d -> build(d.copyTag(), true));
    }

    @Nullable
    private static Ghost build(CompoundTag tag, boolean stowed) {
        if (!Nbt.contains(tag, TAG_VEHICLE_ID)) {
            return null;
        }
        ResourceLocation id = Ids.tryParse(Nbt.getString(tag, TAG_VEHICLE_ID));
        BaseVehicleData<?> data = id == null ? null : CommonAssetsManager.vehicleDataManager()
                .getVehicleData(id).orElse(null);
        if (data == null) {
            return null;
        }
        ResourceLocation display = id;
        if (Nbt.contains(tag, VehicleSpawnItem.TAG_STATE, Tag.TAG_COMPOUND)) {
            CompoundTag state = Nbt.getCompound(tag, VehicleSpawnItem.TAG_STATE);
            ResourceLocation saved = Nbt.contains(state, ICustomVehicle.TAG_VEHICLE_DISPLAY_ID, Tag.TAG_STRING)
                    ? Ids.tryParse(Nbt.getString(state, ICustomVehicle.TAG_VEHICLE_DISPLAY_ID)) : null;
            if (saved != null) {
                display = saved;
            }
        }
        return new Ghost(data, id, display, stowed);
    }
}
