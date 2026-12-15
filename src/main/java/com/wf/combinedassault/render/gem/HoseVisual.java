package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.energy.FuelHose;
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

/** Tanker's fuel hose as one GemRender rope: node to the holder's hand, or node to node when plugged. Reads synced {@link FuelHose#of} only. */
@OnlyIn(Dist.CLIENT)
final class HoseVisual {

    private static final ResourceLocation TEXTURE = CombinedAssault.modLocation("textures/entity/fuel_hose.png");
    private static final int RINGS = 16;
    private static final int SIDES = 4;
    private static final float RADIUS = 0.07f;
    private static final float TILING = 0.5f;
    /** Rope length / gap: constant droop, hose length is not synced. */
    private static final double SLACK = 1.05;

    private final VisualizationContext context;
    private final BlockPos.MutableBlockPos lightPos = new BlockPos.MutableBlockPos();
    @Nullable
    private RopeInstance rope;

    HoseVisual(VisualizationContext context) {
        this.context = context;
    }

    void update(AbstractVehicle tanker, Vec3i origin, float partialTick) {
        FuelHose.State state = FuelHose.of(tanker);
        Entity peer = state == null ? null : tanker.level().getEntity(state.peer());
        Vec3 to = peer == null ? null : state.plugged()
                ? peer instanceof AbstractVehicle receiver ? FuelHose.point(receiver, state.to(), partialTick) : null
                : peer instanceof Player player ? FuelHose.hand(player, partialTick) : null;
        if (to == null) {
            delete();
            return;
        }
        if (rope == null) {
            rope = context.instancerProvider()
                    .instancer(GemRenderRopeTypes.ROPE, RopeModels.cutout(TEXTURE, RINGS, SIDES))
                    .createInstance();
            rope.colorArgb(0xFFFFFFFF);
        }
        Vec3 from = FuelHose.point(tanker, state.from(), partialTick);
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
