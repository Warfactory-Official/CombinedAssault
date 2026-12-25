package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.ballistics.hit.ModelMounts;
import com.wf.combinedassault.cargo.fill.CargoSummary;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** The hold's items in the vehicle's {@code cargo_fill} boxes: one instance per box, rebuilt when the summary changes. */
// TODO shader packs that turn Flywheel off: DirectHull draws the hull, not this
@OnlyIn(Dist.CLIENT)
final class CargoFillVisual {

    /** Blocks from the camera. */
    private static final double RANGE = 128;

    private final VisualizationContext context;
    private final List<TransformedInstance> instances = new ArrayList<>();
    private CompoundTag built;
    private List<ModelMounts.Mount> areas = List.of();

    CargoFillVisual(VisualizationContext context) {
        this.context = context;
    }

    /**
     * @param palette posed node matrices of {@code gltf}
     * @param body    hull instance pose
     */
    void update(AbstractVehicle vehicle, GemRenderGltfModel gltf, Matrix4f[] palette, int joints, Matrix4f body, int light) {
        CompoundTag fill = vehicle.cargoFill();
        if (fill.isEmpty() || vehicle.isDestroyed()
                || Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(vehicle.position()) > RANGE * RANGE) {
            delete();
            return;
        }
        if (fill != built || areas != vehicle.cargoFills()) {
            delete();
            built = fill;
            areas = vehicle.cargoFills();
            ClientLevel level = (ClientLevel) vehicle.level();
            CargoSummary summary = CargoSummary.read(fill, level.registryAccess());
            for (ModelMounts.Mount area : areas) {
                TransformedInstance instance = context.instancerProvider()
                        .instancer(InstanceTypes.TRANSFORMED, CargoFillMesh.of(area.scale(), summary, level))
                        .createInstance();
                instance.colorArgb(0xFFFFFFFF);
                instances.add(instance);
            }
        }
        for (int i = 0; i < instances.size(); i++) {
            TransformedInstance instance = instances.get(i);
            ModelMounts.Mount area = areas.get(i);
            int slot = gltf.layout().nodeTable().slotOfName(area.name());
            if (slot < 0 || slot >= joints) {
                instance.setZeroTransform();
            } else {
                Vector3f size = area.scale();
                instance.pose.set(body).mul(palette[slot]).scale(1 / size.x, 1 / size.y, 1 / size.z);
                instance.light(light);
            }
            instance.setChanged();
        }
    }

    void delete() {
        instances.forEach(TransformedInstance::delete);
        instances.clear();
        built = null;
    }
}
