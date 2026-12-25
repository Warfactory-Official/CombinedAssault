package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.combinedassault.tow.HitchInfo;
import com.wf.combinedassault.tow.TowRope;
import com.wf.combinedassault.tow.client.TowCable;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.rope.GemRenderRopeTypes;
import com.wf.gemrender.rope.RopeInstance;
import com.wf.gemrender.rope.RopeModels;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/** A loose tow rope as one GemRender rope: hitch to the holder's hand. Reads synced {@link TowRope} state only. */
@OnlyIn(Dist.CLIENT)
final class HeldRopeVisual {

    static final ResourceLocation TEXTURE = CombinedAssault.modLocation("textures/entity/tow_cable.png");
    private static final int RINGS = 16;
    private static final int SIDES = 4;
    static final float RADIUS = 0.07f;
    private static final float TILING = 0.5f;
    /** Rope length / gap: constant droop. */
    static final double SLACK = 1.05;

    private final VisualizationContext context;
    private final BlockPos.MutableBlockPos lightPos = new BlockPos.MutableBlockPos();
    @Nullable
    private RopeInstance rope;

    HeldRopeVisual(VisualizationContext context) {
        this.context = context;
    }

    /** [hitch, hand]; null: nobody holds it. */
    @Nullable
    static Vec3[] ends(AbstractVehicle vehicle, float partialTick) {
        HitchInfo hitch = TowRope.looseHitch(vehicle);
        Entity peer = hitch == null ? null : vehicle.level().getEntity(vehicle.getEntityData().get(AbstractVehicle.ROPE_HOLDER));
        return peer instanceof Player player
                ? new Vec3[] {TowCable.point(vehicle, hitch.offset, partialTick), FuelHose.hand(player, partialTick)} : null;
    }

    void update(AbstractVehicle tanker, Vec3i origin, float partialTick) {
        Vec3[] ends = ends(tanker, partialTick);
        if (ends == null) {
            delete();
            return;
        }
        if (rope == null) {
            rope = context.instancerProvider()
                    .instancer(GemRenderRopeTypes.ROPE, RopeModels.cutout(TEXTURE, RINGS, SIDES))
                    .createInstance();
            rope.colorArgb(0xFFFFFFFF);
        }
        Vec3 from = ends[0];
        Vec3 to = ends[1];
        rope.between((float) (from.x - origin.getX()), (float) (from.y - origin.getY()), (float) (from.z - origin.getZ()),
                        (float) (to.x - origin.getX()), (float) (to.y - origin.getY()), (float) (to.z - origin.getZ()))
                .sag(TowCable.sag(from, to, from.distanceTo(to) * SLACK))
                .radius(RADIUS)
                .tiling((float) (from.distanceTo(to) / TILING))
                .lightB(lightAt(tanker, to))
                .refresh();
        rope.light(lightAt(tanker, from));
        rope.setChanged();
    }

    private int lightAt(AbstractVehicle tanker, Vec3 at) {
        lightPos.set(Mth.floor(at.x), Mth.floor(at.y), Mth.floor(at.z));
        return LevelRenderer.getLightColor(tanker.level(), lightPos);
    }

    void delete() {
        if (rope != null) {
            rope.delete();
            rope = null;
        }
    }
}
