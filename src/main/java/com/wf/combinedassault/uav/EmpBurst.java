package com.wf.combinedassault.uav;

import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.cam.api.Datalink;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.explosion.api.EMPCreator;
import com.wf.wflib.recon.api.ReconConfig;
import com.wf.wflib.warhead.api.WarheadCarrier;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** EMP on bodies only: machines in reach keep running, unlike {@code wflib:emp}. */
public final class EmpBurst {

    public static final ResourceLocation ID = CombinedAssault.modLocation("emp_burst");
    private static final double RADIUS = 12;

    private EmpBurst() {
    }

    static void register() {
        Warheads.register(ID, EmpBurst::detonate);
    }

    private static void detonate(WarheadCarrier source, Vec3 pos) {
        Level level = source.level();
        if (level.isClientSide()) {
            return;
        }
        EMPCreator.composeStun(level, pos.x, pos.y, pos.z);
        Ground ground = Ground.of(level);
        for (AABB area : ground.areas(new AABB(pos, pos).inflate(RADIUS))) {
            for (Entity e : level.getEntities((Entity) null, area,
                    e -> !(e instanceof Player) && ground.distanceSq(pos, e.position()) <= RADIUS * RADIUS)) {
                Datalink.jam(e, ReconConfig.get().empTicks());
            }
        }
    }
}
