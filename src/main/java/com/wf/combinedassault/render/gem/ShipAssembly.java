package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.systems.RenderSystem;
import com.wf.combinedassault.naval.ShipBerth;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.render.entity.vehicle.VehicleFrame;
import com.wf.combinedassault.render.gem.ship.ShipCut;
import com.wf.combinedassault.render.gem.ship.ShipMotion;
import com.wf.combinedassault.render.gem.ship.SlotMesh;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMaterial;
import com.wf.gemrender.texture.Paint;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * A ship under construction in a floating dock, a pure function of progress 0..1; dock and cranes included.
 * Coordinates in and out: world axes, the ship's place afloat at 0. Render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class ShipAssembly {

    /** Sheets, one tile a block. */
    public record Look(ResourceLocation steel, ResourceLocation dock, ResourceLocation crane) {
    }

    private final AbstractVehicle ghost;
    private final int ticks;
    private final float reach;
    private final Look look;
    private final Matrix4f frame = new Matrix4f();
    private final Map<ResourceLocation, PrimerSheet> primers = new HashMap<>();

    private GemRenderGltfModel gltf;
    private Paint paint = Paint.NONE;
    private @Nullable CompletableFuture<ShipCut> cutting;
    private @Nullable ShipCut cut;
    /** Primed pieces, fitted ones in their colours, slices painted and primed, dock. */
    private SlotMesh.Dressed raw;
    private SlotMesh.Dressed fitted;
    private SlotMesh.Dressed painted;
    private SlotMesh.Dressed primed;
    private SlotMesh.Dressed dock;
    private boolean ready;
    private boolean released;

    private ShipAssembly(AbstractVehicle ghost, int ticks, float reach, Look look) {
        this.ghost = ghost;
        this.ticks = ticks;
        this.reach = reach;
        this.look = look;
        Vec3 c = ghost.centerOffset;
        frame.translate((float) c.x, (float) c.y, (float) c.z).rotate(ghost.rotYXZ(1)).translate((float) -c.x, (float) -c.y, (float) -c.z);
    }

    /**
     * @param origin world, of the ship afloat
     * @param ticks  the build takes: short => fewer, larger lifts
     * @param reach  of the arms that work on it at their own size, blocks
     * @return null for an unknown vehicle
     */
    @SuppressWarnings("rawtypes")
    public static @Nullable ShipAssembly open(ResourceLocation ship, ClientLevel level, Vec3 origin, float yaw, int ticks, float reach,
                                              Look look) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(ship);
        if (data.isEmpty()) {
            return null;
        }
        AbstractVehicle ghost = data.get().construct(level, origin, 0, yaw);
        ghost.setDisplayId(ship);
        ghost.initData();
        ghost.initDisplayData();
        VehicleAssembly.unlist(ghost);
        return new ShipAssembly(ghost, ticks, reach, look);
    }

    /** The real ship lies there and its model is posed: drawn if in view. */
    public static boolean afloat(ClientLevel level, Vec3 origin, AABB hull) {
        return ShipBerth.lying(level, origin, hull).stream().anyMatch(ship -> posed(VehicleRenderState.of(ship).hull));
    }

    private static boolean posed(@Nullable VehicleModelInstance model) {
        return model instanceof GemRenderModelInstance gem && ((GemRenderVehicleModel) gem.model()).gltf() != null && gem.snapshot() != null;
    }

    /** Advances loading; true once everything else works. */
    public boolean ready(Executor background) {
        if (ready || released) {
            return ready;
        }
        if (cutting == null) {
            // One pose per tick: posed before its model is loaded => empty until the next tick.
            ghost.tickCount++;
            VehicleModelInstance instance = VehicleFrame.prepare(ghost, 1);
            if (!posed(instance)) {
                return false;
            }
            GemRenderModelInstance gem = (GemRenderModelInstance) instance;
            GemRenderGltfModel model = ((GemRenderVehicleModel) gem.model()).gltf();
            gltf = model;
            paint = VehiclePaints.forVehicle(ghost, model);
            Matrix4f[] pose = Arrays.stream(gem.snapshot().palette()).limit(model.jointCount()).map(Matrix4f::new).toArray(Matrix4f[]::new);
            float waterline = (float) ((ShipVehicle) ghost).params().waterline;
            cutting = CompletableFuture.supplyAsync(() -> ShipCut.of(model, pose, ticks, waterline, reach), background);
            return false;
        }
        if (!cutting.isDone()) {
            return false;
        }
        if (cut == null) {
            ShipCut done = cutting.join();
            // One sheet a call: each is a full-size GPU copy.
            for (Material material : done.materials()) {
                if (material.transparency() == Transparency.OPAQUE && !primers.containsKey(material.texture())) {
                    primers.put(material.texture(), PrimerSheet.of(material.texture(), GltfMaterial.bands(material)));
                    return false;
                }
            }
            cut = done;
            raw = cut.pieces.dress(gltf, skin -> skin == ShipCut.STEEL ? List.of(plain(look.steel)) : primed(skin));
            fitted = cut.fitted.dress(gltf, cut::materials);
            painted = cut.slices.dress(gltf, cut::materials);
            primed = cut.slices.dress(gltf, skin -> cut.paintwork(skin) ? List.of() : primed(skin));
            dock = cut.dock.dress(gltf, skin -> List.of(plain(skin == ShipCut.DOCK ? look.dock : look.crane)));
        }
        ready = raw.ready() & fitted.ready() & painted.ready() & primed.ready() & dock.ready();
        return ready;
    }

    private static Material plain(ResourceLocation sheet) {
        return new GltfMaterial(sheet, GltfMaterial.AlphaMode.OPAQUE, 0, false).toFlywheel();
    }

    private List<Material> primed(int skin) {
        return cut.materials(skin).stream().map(material -> material.transparency() != Transparency.OPAQUE ? material
                : (Material) SimpleMaterial.builderOf(material).texture(primers.get(material.texture()).id).build()).toList();
    }

    /** Null until {@link #ready}. */
    public @Nullable ShipMotion motion() {
        return ready ? cut.motion : null;
    }

    /** All it ever takes up. */
    public AABB bounds() {
        Vector3f[] corners = cut.motion.extent();
        frame.transformPosition(corners[0]);
        frame.transformPosition(corners[1]);
        return new AABB(corners[0].x, corners[0].y, corners[0].z, corners[1].x, corners[1].y, corners[1].z);
    }

    /** Ship axes ({@link ShipMotion}) -> these coordinates. @param sunk 0..1, dock on its way down from under the launched ship */
    public Matrix4f axes(float progress, float sunk) {
        return new Matrix4f(frame).translate(0, cut.motion.raise(progress) - ShipMotion.ease(sunk) * cut.motion.depth(), 0);
    }

    /**
     * @param sunk as {@link #axes}
     * @param ship false = dock only
     * @param at   world axes, the ship's place -> pass space
     */
    public void draw(float progress, float sunk, boolean ship, Matrix4f at, int light) {
        Matrix4f pose = new Matrix4f(at).mul(axes(progress, sunk));
        ShipMotion motion = cut.motion;
        dock.draw((slot, out) -> cut.place(slot, progress, out), pose, light, Paint.NONE);
        if (!ship) {
            return;
        }
        fitted.draw((piece, out) -> motion.place(piece, progress, out), pose, light, paint);
        if (progress < cut.built()) {
            raw.draw((piece, out) -> motion.place(piece, progress, out), pose, light, Paint.NONE);
            return;
        }
        painted.draw((slice, out) -> shown(cut.painted(slice, progress), out), pose, light, paint);
        if (progress < cut.dry()) {
            primed.draw((slice, out) -> shown(!cut.painted(slice, progress), out), pose, light, Paint.NONE);
        }
    }

    private static boolean shown(boolean shown, Matrix4f out) {
        out.identity();
        return shown;
    }

    public void release() {
        if (released) {
            return;
        }
        released = true;
        ready = false;
        RenderSystem.assertOnRenderThread();
        if (cut != null) {
            for (SlotMesh.Dressed mesh : List.of(raw, fitted, painted, primed, dock)) {
                mesh.release();
            }
        }
        primers.values().forEach(PrimerSheet::release);
        primers.clear();
    }
}
