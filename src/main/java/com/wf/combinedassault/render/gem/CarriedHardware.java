package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import com.wf.wflib.carry.api.client.CarryGrips;
import com.wf.wflib.carry.api.client.CarryLook;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/** Kits and carried vehicles at their own size in both hands (wflib carry). Render thread. */
@OnlyIn(Dist.CLIENT)
public final class CarriedHardware {
    private static final Matrix4fc IDENTITY = new Matrix4f();
    private static final Map<GemRenderGltfModel, CarryLook.Load> KITS = new WeakHashMap<>();

    private CarriedHardware() {
    }

    @Nullable
    public static CarryLook.Load kit(ItemStack stack) {
        GemRenderGltfModel model = HardwareItemClient.model(stack);
        return model == null ? null : KITS.computeIfAbsent(model, CarriedHardware::kit);
    }

    private static CarryLook.Load kit(GemRenderGltfModel model) {
        Matrix4f[] rest = RestPalettes.of(model);
        WeakReference<GemRenderGltfModel> drawn = new WeakReference<>(model);
        return CarryGrips.load(model, rest, IDENTITY, (pose, buffers, light, hand) -> DirectRenderer.submitPalette(drawn.get(), rest, null,
                pose.last().pose(), light, OverlayTexture.NO_OVERLAY, -1, pass(hand), VariantUv.NONE, TextureSlots.NONE,
                DrawLook.BODY, Paint.NONE, 0, rest));
    }

    @Nullable
    public static CarryLook.Load vehicle(ItemStack stack) {
        PlacementGhost.Ghost ghost = stack.getItem() instanceof VehicleSpawnItem ? PlacementGhost.stowed(stack) : null;
        GemRenderGltfModel hull = ghost == null ? null : ghost.hull();
        if (hull == null) {
            return null;
        }
        if (ghost.load == null) {
            ghost.load = CarryGrips.load(hull, ghost.rest, IDENTITY, (pose, buffers, light, hand) -> ghost.draw(
                    pose.last().pose(), light, -1, pass(hand), DrawLook.BODY, ghost.paint));
        }
        return ghost.load;
    }

    private static DirectPass pass(boolean hand) {
        return hand ? DirectPass.HAND : DirectPass.LEVEL;
    }
}
