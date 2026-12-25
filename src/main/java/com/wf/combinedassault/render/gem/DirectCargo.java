package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.ballistics.hit.ModelMounts;
import com.wf.combinedassault.cargo.fill.CargoSummary;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** {@link CargoFillVisual} of one vehicle where Flywheel is off ({@link DirectHull}). */
@OnlyIn(Dist.CLIENT)
public final class DirectCargo {

    private static final Matrix4f POSE = new Matrix4f();

    private final List<Model> models = new ArrayList<>();
    private CompoundTag built;
    private List<ModelMounts.Mount> areas = List.of();
    /** New after every resource reload. */
    private BakedModel bake;

    void draw(AbstractVehicle vehicle, GemRenderGltfModel gltf, Matrix4f[] palette, int joints, Matrix4f pose, int light) {
        CompoundTag fill = vehicle.cargoFill();
        Minecraft minecraft = Minecraft.getInstance();
        if (fill.isEmpty() || vehicle.isDestroyed()
                || minecraft.gameRenderer.getMainCamera().getPosition().distanceToSqr(vehicle.position())
                > CargoFillVisual.RANGE * CargoFillVisual.RANGE) {
            return;
        }
        BakedModel baked = minecraft.getModelManager().getMissingModel();
        if (fill != built || areas != vehicle.cargoFills() || bake != baked) {
            built = fill;
            areas = vehicle.cargoFills();
            bake = baked;
            models.clear();
            ClientLevel level = (ClientLevel) vehicle.level();
            CargoSummary summary = CargoSummary.read(fill, level.registryAccess());
            for (ModelMounts.Mount area : areas) {
                models.add(CargoFillMesh.of(area.scale(), summary, level));
            }
        }
        for (int i = 0; i < models.size(); i++) {
            ModelMounts.Mount area = areas.get(i);
            int slot = gltf.layout().nodeTable().slotOfName(area.name());
            if (slot < 0 || slot >= joints) {
                continue;
            }
            Vector3f size = area.scale();
            POSE.set(pose).mul(palette[slot]).scale(1 / size.x, 1 / size.y, 1 / size.z);
            DirectMesh.submit(models.get(i), POSE, light, -1);
        }
    }
}
