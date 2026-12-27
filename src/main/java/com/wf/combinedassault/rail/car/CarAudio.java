package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.rail.RailSounds;
import com.wf.combinedassault.vehicle.audio.HullLoop;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.api.client.Emitter;
import com.wf.wflib.audio.api.client.Sounds;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.concurrent.ThreadLocalRandom;

/** Wheels, brakes, couplers, horn and drill head of one car, from what it is synced; engine = display {@code engine}. */
@OnlyIn(Dist.CLIENT)
final class CarAudio {

    /** Rail length, m. */
    private static final double RAIL = 25;
    /** Bogie from the middle, share of the car's length. */
    private static final double BOGIE = 0.33;
    /** Curves tighter than this squeal, 1/m. */
    private static final double TIGHT = 1.0 / 150;
    /** Brake pressure that counts as on. */
    private static final float ON = 0.1F;

    private final RailCar car;
    private final HullLoop roll = loop(RailSounds.ROLL);
    private final HullLoop curve = loop(RailSounds.CURVE_SQUEAL);
    private final HullLoop squeal = loop(RailSounds.BRAKE_SQUEAL);
    private final HullLoop drill = loop(RailSounds.DRILL);
    private Emitter horn;
    private boolean heard;
    private boolean railed;
    private boolean braked;
    private boolean blown;
    private boolean open;
    private boolean front;
    private boolean rear;
    private float yaw;
    private float speed;
    private long frontJoint;
    private long rearJoint;

    CarAudio(RailCar car) {
        this.car = car;
    }

    private static HullLoop loop(SoundSpec spec) {
        return new HullLoop(spec, AudioCategory.VEHICLES, 0.1F);
    }

    void tick() {
        double end = car.spec().length() / 2;
        double bogie = car.spec().length() * BOGIE;
        float before = speed;
        boolean onTrack = car.isRailed();
        speed = onTrack ? Math.abs(car.railSpeed()) : 0;
        boolean moving = speed > 0.3F;

        roll.tick(car, Vec3.ZERO, moving ? Math.min(1, Mth.sqrt(speed / 25)) : 0, 0.75F + 0.45F * Math.min(1, speed / 40));
        double bend = moving ? Math.toRadians(Math.abs(Mth.wrapDegrees(car.getYRot() - yaw))) / (speed / 20) : 0;
        curve.tick(car, Vec3.ZERO, (float) Math.clamp((bend / TIGHT - 1) * Math.min(1, speed / 6), 0, 1), 1);
        yaw = car.getYRot();
        float brake = onTrack ? car.brakePressure() : 0;
        squeal.tick(car, Vec3.ZERO, moving && brake > ON ? brake * Math.min(1, 8 / speed) : 0, 0.95F + 0.1F * Math.min(1, speed / 20));
        drill.tick(car, new Vec3(0, 2, end), car.isDigging() ? 1 : 0, 1);

        long atFront = Mth.lfloor((car.rolled(1) + bogie) / RAIL);
        long atRear = Mth.lfloor((car.rolled(1) - bogie) / RAIL);
        boolean nowBraked = brake > ON;
        boolean nowOpen = car.doorsOpen();
        boolean nowFront = car.coupled(true);
        boolean nowRear = car.coupled(false);
        if (heard) {
            float level = 0.3F + 0.7F * Math.min(1, speed / 20);
            if (moving && atFront != frontJoint) {
                once(RailSounds.JOINT, bogie, level);
            }
            if (moving && atRear != rearJoint) {
                once(RailSounds.JOINT, -bogie, level);
            }
            if (onTrack && nowBraked != braked) {
                once(nowBraked ? RailSounds.BRAKE_APPLY : RailSounds.BRAKE_RELEASE, 0, 1);
            }
            if (nowOpen != open && car.hasDoors()) {
                once(nowOpen ? RailSounds.DOOR_OPEN : RailSounds.DOOR_CLOSE, 0, 1);
            }
            if (onTrack && railed) {
                couplers(nowFront, front, end);
                couplers(nowRear, rear, -end);
            }
            if (railed && !onTrack && before > 2) {
                once(RailSounds.DERAIL, 0, 1);
            }
        }
        if (car.blowsHorn() && !blown && car.horn != null && (horn == null || horn.isStopped())) {
            horn = Emitter.tracking(car.horn, AudioCategory.VEHICLES, () -> car.isRemoved() ? null : along(end), false);
            Minecraft.getInstance().getSoundManager().play(horn);
        }
        blown = car.blowsHorn();
        frontJoint = atFront;
        rearJoint = atRear;
        braked = nowBraked;
        open = nowOpen;
        front = nowFront;
        rear = nowRear;
        railed = onTrack;
        heard = true;
    }

    private void couplers(boolean now, boolean before, double at) {
        if (now != before) {
            once(now ? RailSounds.COUPLE : RailSounds.UNCOUPLE, at, 1);
        }
    }

    private void once(SoundSpec spec, double along, float level) {
        Vec3 at = along(along);
        Sounds.at(spec.withVolume(spec.volume() * level), at.x, at.y, at.z, AudioCategory.VEHICLES, ThreadLocalRandom.current().nextLong());
    }

    private Vec3 along(double z) {
        return car.position().add(car.relativeRotDirection(new Vec3(0, 1, z), false));
    }
}
