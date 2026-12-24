package com.wf.combinedassault.deck;

import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.physics.api.DeckAttachment;
import com.wf.wflib.physics.api.VehicleParenting;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/** Climb zones of a vehicle: {@code ladder} colliders. */
public final class Ladders {

    private Ladders() {
    }

    /** Feet inside a climb zone of the hull it is near; keeps the hull's carry while it holds. */
    public static boolean climbing(LivingEntity entity) {
        DeckAttachment attachment = VehicleParenting.attachmentOf(entity);
        if (attachment == null || entity.isSpectator() || entity.isPassenger()
                || !(attachment.vehicle() instanceof AbstractVehicle vehicle)
                || !vehicle.hasLadders() || !VehicleParenting.isUsable(attachment, entity)) {
            return false;
        }
        float reach = entity.getBbWidth() * 0.5F;
        for (VehicleCubeOBB piece : vehicle.getVehicleCubeOBBs()) {
            if (piece.ladder() && holds(piece.obb(), entity, reach)) {
                attachment.forceGrip();
                return true;
            }
        }
        return false;
    }

    private static boolean holds(OBB zone, LivingEntity entity, float reach) {
        Vector3f feet = new Vector3f((float) (entity.getX() - zone.centerX()), (float) (entity.getY() - zone.centerY()),
                (float) (entity.getZ() - zone.centerZ()));
        zone.rotation().transformInverse(feet);
        Vector3f half = zone.extents();
        return Math.abs(feet.x) <= half.x + reach && Math.abs(feet.y) <= half.y && Math.abs(feet.z) <= half.z + reach;
    }
}
