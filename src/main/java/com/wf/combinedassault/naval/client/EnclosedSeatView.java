package com.wf.combinedassault.naval.client;

import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The local player looking about from an {@code enclosed} seat: the camera is under the waterline but inside the hull, so
 * none of the underwater effects apply. Periscope, scope and chase views look at the real sea and keep them.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class EnclosedSeatView {

    /** Vanilla's field-of-view factor with the camera in water ({@code GameRenderer.getFov}). */
    private static final double WATER_FOV = 0.85714287;
    /** Block light the cabin lamps give the hull while seen from inside it. */
    private static final int CABIN_LIGHT = 11;

    private EnclosedSeatView() {
    }

    public static boolean inside() {
        LocalVehiclePlayer local = LocalVehiclePlayer.instance();
        return local.onVehicle() && local.seat != null && local.viewType == LocalVehiclePlayer.ViewType.OPERATOR
                && !local.periscope() && local.seat.partUnit.getData().isEnclosed();
    }

    /** Least block light {@code vehicle} is drawn with for the local player. */
    public static int cabinLight(AbstractVehicle vehicle) {
        return inside() && LocalVehiclePlayer.instance().vehicle == vehicle ? CABIN_LIGHT : 0;
    }

    @SubscribeEvent
    public static void onScreenEffect(RenderBlockScreenEffectEvent event) {
        if (event.getOverlayType() == RenderBlockScreenEffectEvent.OverlayType.WATER && inside()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        if (event.getType() == FogType.WATER && inside()) {
            float far = Minecraft.getInstance().gameRenderer.getRenderDistance();
            event.setNearPlaneDistance(far * 0.9f);
            event.setFarPlaneDistance(far);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (event.getCamera().getFluidInCamera() == FogType.WATER && inside()) {
            double effect = Minecraft.getInstance().options.fovEffectScale().get();
            event.setFOV(event.getFOV() / Mth.lerp(effect, 1.0, WATER_FOV));
        }
    }
}
