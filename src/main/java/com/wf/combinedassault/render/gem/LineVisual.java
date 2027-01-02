package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.rope.GemRenderRopeTypes;
import com.wf.gemrender.rope.RopeInstance;
import com.wf.gemrender.rope.RopeModels;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.List;

/** A vehicle's {@link VehicleLines} as GemRender ropes. */
@OnlyIn(Dist.CLIENT)
final class LineVisual {

    private static final int RINGS = 24;
    private static final int SIDES = 4;
    private static final float TILING = 0.5f;

    private final VisualizationContext context;
    private final Int2ObjectMap<RopeInstance> ropes = new Int2ObjectOpenHashMap<>();

    LineVisual(VisualizationContext context) {
        this.context = context;
    }

    void update(AbstractVehicle vehicle, Vec3i origin, float partialTick) {
        List<VehicleLines.Line> lines = VehicleLines.of(vehicle, partialTick);
        if (lines.isEmpty() && ropes.isEmpty()) {
            return;
        }
        ropes.int2ObjectEntrySet().removeIf(entry -> {
            boolean gone = lines.stream().noneMatch(line -> line.key() == entry.getIntKey());
            if (gone) {
                entry.getValue().delete();
            }
            return gone;
        });
        for (VehicleLines.Line line : lines) {
            RopeInstance rope = ropes.computeIfAbsent(line.key(), key -> {
                RopeInstance made = context.instancerProvider()
                        .instancer(GemRenderRopeTypes.ROPE, RopeModels.cutout(line.texture(), RINGS, SIDES))
                        .createInstance();
                made.colorArgb(0xFFFFFFFF);
                return made;
            });
            Vec3 from = line.from();
            Vec3 to = line.to();
            rope.between((float) (from.x - origin.getX()), (float) (from.y - origin.getY()), (float) (from.z - origin.getZ()),
                            (float) (to.x - origin.getX()), (float) (to.y - origin.getY()), (float) (to.z - origin.getZ()))
                    .bow(line.bow().x, line.bow().y, line.bow().z)
                    .sag(line.sag())
                    .radius(line.radius())
                    .tiling((float) (from.distanceTo(to) / TILING))
                    .lightB(light(vehicle, to))
                    .refresh();
            rope.light(light(vehicle, from));
            rope.setChanged();
        }
    }

    private static int light(AbstractVehicle vehicle, Vec3 at) {
        return LevelRenderer.getLightColor(vehicle.level(), BlockPos.containing(at));
    }

    void delete() {
        ropes.values().forEach(RopeInstance::delete);
        ropes.clear();
    }
}
