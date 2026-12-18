package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.ballistics.component.ComponentDamage;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.vehicle.entity.GroundVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Representative world point of an entity. */
public final class VehicleAnchors {

    private VehicleAnchors() {
    }

    /**
     * Ground vehicle: centre of its working turret nodes, else of its working engine nodes, else bounding-box
     * centre; other entities: bounding-box centre. A node works when neither its part nor its hull pool is BROKEN.
     */
    public static Vec3 of(Entity entity) {
        if (entity instanceof GroundVehicle vehicle) {
            VehicleHits hits = vehicle.hits();
            if (hits != null) {
                HullComponents pools = vehicle.hullComponents();
                Vec3 at = working(hits, pools, ComponentKind.TURRET);
                if (at == null) {
                    at = working(hits, pools, ComponentKind.ENGINE);
                }
                if (at != null) {
                    return at;
                }
            }
        }
        return entity.getBoundingBox().getCenter();
    }

    @Nullable
    private static Vec3 working(VehicleHits hits, HullComponents pools, ComponentKind kind) {
        return hits.centre(i -> hits.model().nodes().get(i).kind() == kind && works(hits, pools, i));
    }

    private static boolean works(VehicleHits hits, HullComponents pools, int node) {
        PartUnit<?> part = hits.part(node);
        if (part != null && !ComponentDamage.state(part).isWorking()) {
            return false;
        }
        int pool = pools.indexOf(hits.model().nodes().get(node).systemId());
        return pool < 0 || pools.state(pool).isWorking();
    }
}
