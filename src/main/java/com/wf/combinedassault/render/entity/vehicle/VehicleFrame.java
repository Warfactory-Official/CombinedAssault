package com.wf.combinedassault.render.entity.vehicle;

import com.maydaymemory.mae.basic.Pose;
import com.wf.combinedassault.aircraft.RotorStrike;
import com.wf.combinedassault.aircraft.WingLoss;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.pack.IAnimationEntity;
import com.wf.combinedassault.pack.client.ClientAssetsManager;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplay;
import com.wf.combinedassault.render.animation.VehicleAnimationInstance;
import com.wf.combinedassault.render.animation.context.EntityContext;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.combinedassault.render.part.RoundStations;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static com.wf.combinedassault.render.animation.util.PoseBlenders.BLENDER;

/** Brings a vehicle's model to this frame's pose; both draw paths read the result. */
public final class VehicleFrame {

    private VehicleFrame() {
    }

    /**
     * Once per (tick, partialTick, view): a second call in the same frame must not advance the animation again.
     * Callers: render thread ({@link VehicleRender}) + Flywheel frame workers ({@code VehicleGemVisual}), concurrent
     * => locked per vehicle; unlocked => both compose, one swaps in the other's empty work array (GemRender AIOOBE).
     * @return the model instance drawn this frame, null without a display or model
     */
    @Nullable
    public static VehicleModelInstance prepare(AbstractVehicle vehicle, float partialTick) {
        VehicleDisplay<?, ?> display = ClientAssetsManager.INSTANCE.getVehicleDisplay(vehicle.getDisplayId()).orElse(null);
        if (display == null) {
            return null;
        }
        boolean cabinView = VehicleRender.isCabinView(vehicle, display);
        VehicleRenderState state = VehicleRenderState.of(vehicle);
        synchronized (state) {
            VehicleModelInstance modelInstance = cabinView ? state.cabin : state.hull;
            if (modelInstance == null || state.prepared(vehicle.tickCount, partialTick, cabinView)) {
                return modelInstance;
            }
            modelInstance.driveParts(vehicle, partialTick);
            applyDetachedPart(vehicle, modelInstance);
            applyViewHide(vehicle, modelInstance);
            applyAnimationPose(vehicle, partialTick, modelInstance, cabinView);
            RoundStations.apply(vehicle, modelInstance);
            modelInstance.publish();
            state.lastRenderTime = System.currentTimeMillis();
            return modelInstance;
        }
    }

    /** Hides the bones of parts that have fallen off, and of rotors and wings whose pool is spent ({@link RotorStrike}, {@link WingLoss}). */
    public static void applyDetachedPart(AbstractVehicle vehicle, VehicleModelInstance modelInstance) {
        for (PartUnit<?> partUnit : vehicle.getPartUnits()) {
            String renderBoneName = partUnit.getRenderBoneName();
            if (renderBoneName != null && modelInstance.boneIndex(renderBoneName) >= 0) {
                modelInstance.setBoneVisible(renderBoneName, !partUnit.isDetached());
            }
        }
        VehicleHits hits = vehicle.hits();
        // Shredded: every pool is spent at once; what the last live frame showed is what comes apart.
        if (hits == null || vehicle.shredded()) {
            return;
        }
        HullComponents pools = vehicle.hullComponents();
        List<HitModel.Node> nodes = hits.model().nodes();
        for (int i = 0; i < nodes.size(); i++) {
            HitModel.Node node = nodes.get(i);
            if (node.mesh().disc() != null && RotorStrike.rotor(node.kind())) {
                int pool = pools.indexOf(node.systemId());
                modelInstance.setBoneVisible(node.mesh().name(), pool < 0 || pools.health(pool) > 0);
            } else if (node.kind() == ComponentKind.WING && node.mesh().mesh() != null) {
                modelInstance.setBoneVisible(node.mesh().name(), !WingLoss.spent(node, pools));
            }
        }
    }

    /** Per instance: the {@code view_hide} nodes it hid last frame. */
    private static final Map<VehicleModelInstance, List<String>> VIEW_HIDDEN = new WeakHashMap<>();

    /** Nodes hidden last frame and not hidden now. */
    static List<String> revealed(List<String> before, List<String> now) {
        return before.stream().filter(node -> !now.contains(node)).toList();
    }

    /** Local rider's seat {@code view_hide} hidden while in first person (after {@link #applyDetachedPart}: wins). */
    public static void applyViewHide(AbstractVehicle vehicle, VehicleModelInstance modelInstance) {
        LocalVehiclePlayer local = LocalVehiclePlayer.instance();
        List<String> now = local.vehicle == vehicle && local.seat != null
                && local.viewType != LocalVehiclePlayer.ViewType.THIRD_PERSON
                ? local.seat.partUnit.getData().getViewHide() : List.of();
        for (String node : revealed(VIEW_HIDDEN.getOrDefault(modelInstance, List.of()), now)) {
            modelInstance.setBoneVisible(node, true);
        }
        for (String node : now) {
            modelInstance.setBoneVisible(node, false);
        }
        if (now.isEmpty()) {
            VIEW_HIDDEN.remove(modelInstance);
        } else {
            VIEW_HIDDEN.put(modelInstance, now);
        }
    }

    public static void applyAnimationPose(AbstractVehicle vehicle, float partialTick, VehicleModelInstance modelInstance, boolean isCabinView) {
        if (vehicle instanceof IAnimationEntity<?, ?> animationEntity) {
            var animationInstance = animationEntity.getAnimationInstance();
            if (animationInstance instanceof VehicleAnimationInstance<? extends EntityContext<?>> vehicleAnimationInstance) {
                if (isCabinView) {
                    animationInstance = vehicleAnimationInstance.getCabinAnimationInstance();
                }
                animationInstance.getContext().setPartialTick(partialTick);
                animationInstance.tick();
                Pose animation = animationInstance.getCurrentPose();
                modelInstance.claim(animation);
                modelInstance.applyPose(BLENDER.blend(modelInstance.bindPose(), animation));
            }
        }
    }

}
