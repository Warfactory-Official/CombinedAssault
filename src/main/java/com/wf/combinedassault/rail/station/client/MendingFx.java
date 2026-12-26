package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.station.Mending;
import com.wf.combinedassault.render.fx.WorkshopFx;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Welding on the skin of the car under repair, a new place every {@link #SPOT} ticks. */
public final class MendingFx {

    private static final int SPOT = 30, BREAK = 8;
    private static final double OUT = 3;

    private MendingFx() {
    }

    /** Every client tick of the machine. */
    public static void tick(Mending.Machine machine, ClientLevel level) {
        long time = level.getGameTime();
        if (!machine.mending().working() || time % SPOT < BREAK || time % 2 == 0) {
            return;
        }
        RailCar car = Mending.car(level, machine.middle(), machine.lift());
        VehicleHits hits = car == null ? null : car.hits();
        if (hits == null) {
            return;
        }
        RandomSource random = RandomSource.create(time / SPOT * 31 + car.getId());
        Vec3 side = Vec3.atLowerCornerOf(machine.lift().getNormal()).scale(random.nextBoolean() ? 1 : -1);
        Vec3 along = Vec3.atLowerCornerOf(machine.lift().getClockWise().getNormal());
        Vec3 at = car.position().add(along.scale((random.nextDouble() - 0.5) * 0.8 * car.length())).add(0, 0.5 + 2 * random.nextDouble(), 0);
        VehicleHits.Hit hit = hits.surface(at.add(side.scale(OUT)), at);
        if (hit != null) {
            WorkshopFx.weld(level, hit.point(), side);
        }
    }
}
