package com.wf.combinedassault.tow;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** {@link WinchInfo} at work on a cable coupling. Server. */
public final class Winch {

    public static final int IN = -1, HOLD = 0, OUT = 1;

    /** Friction coefficient of the braked tractor while the drum turns. */
    public static final float ANCHOR = 0.9f;

    /** Load slower than this fraction of the drum => drum waits: a braked tractor is dragged to a jammed load. */
    private static final double ADVANCING = 0.25;
    private static final int STALL_TICKS = 60;

    /** Slack rope comes in this much faster. */
    private static final double SLACK_RATE = 4;
    private static final double SLACK = 0.25;

    private static final int CLICK_TICKS = 8;
    private static final double HEARD = 12;

    private Winch() {
    }

    public static boolean tooHeavy(WinchInfo winch, AbstractVehicle load) {
        return mass(load) > winch.maxMass;
    }

    private static float mass(AbstractVehicle load) {
        return load.physicsEngine.mass + TowLinks.loadBehind(load);
    }

    /** A winch of {@code tractor} is turning. */
    public static boolean turning(AbstractVehicle tractor) {
        for (HitchInfo hitch : tractor.towing.hitches) {
            if (hitch.winch != null && TowLinks.occupant(tractor, hitch.id) instanceof AbstractVehicle load
                    && load.towLink() instanceof TowLink link && link.reel() != HOLD) {
                return true;
            }
        }
        return false;
    }

    /** @return the action-bar answer */
    public static Component command(TowLink link, HitchInfo hitch, AbstractVehicle load, int direction) {
        if (direction == IN && tooHeavy(hitch.winch, load)) {
            link.reel(HOLD);
            return heavy(load, hitch.winch.maxMass);
        }
        if (direction == HOLD && link.reel() == IN) {
            brake(load);
        }
        link.reel(direction);
        return Component.translatable(switch (direction) {
            case IN -> "tips.winch.in";
            case OUT -> "tips.winch.out";
            default -> "tips.winch.hold";
        }, String.format(Locale.ROOT, "%.1f", link.cable()));
    }

    public static Component heavy(AbstractVehicle load, float limit) {
        return Component.translatable("tips.tow.too_heavy", load.getDisplayName(), tonnes(mass(load)), tonnes(limit));
    }

    private static String tonnes(float kg) {
        return String.format(Locale.ROOT, "%.1f", kg / 1000);
    }

    static void tick(AbstractVehicle tractor, AbstractVehicle load, TowLink link, HitchInfo hitch) {
        if (link.reel() == HOLD) {
            return;
        }
        load.holdAwake();
        Vec3 drum = TowLinks.hitchPoint(tractor, hitch);
        double step = hitch.winch.speed / 20;
        if (link.reel() == IN) {
            Vec3 rope = drum.subtract(TowLinks.attachPoint(load, hitch, TowMode.CABLE));
            double slack = link.cable() - rope.length();
            Vec3 pull = rope.normalize();
            double advance = link.loadMoved(load.position()).dot(pull);
            if (slack > SLACK) {
                link.stall(false);
                step = Math.min(step * SLACK_RATE, slack);
            } else {
                // Rope row alone moves both ends by mass ratio, keeps no speed.
                double lag = step - load.getDeltaMovement().dot(pull);
                if (lag > 0) {
                    load.setDeltaMovement(load.getDeltaMovement().add(pull.scale(lag)));
                }
                int stalled = link.stall(advance < step * ADVANCING);
                if (stalled > STALL_TICKS) {
                    stop(load, drum, link, Component.translatable("tips.winch.stuck", load.getDisplayName()));
                }
                if (stalled > 0) {
                    return;
                }
            }
        }
        double next = Mth.clamp(link.cable() + step * link.reel(), TowLinks.MIN_CABLE, hitch.cableLength);
        link.cable(next);
        load.setTowCable((float) next);
        if (tractor.tickCount % CLICK_TICKS == 0) {
            tractor.level().playSound(null, drum.x, drum.y, drum.z, SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.6f, 0.6f);
        }
        if (link.reel() == IN && next == TowLinks.MIN_CABLE) {
            stop(load, drum, link, Component.translatable("tips.winch.end_in"));
        } else if (link.reel() == OUT && next == hitch.cableLength) {
            stop(load, drum, link, Component.translatable("tips.winch.end_out"));
        }
    }

    /** Reeled load else rolls on into the tractor. */
    private static void brake(AbstractVehicle load) {
        load.setDeltaMovement(0, load.getDeltaMovement().y, 0);
    }

    private static void stop(AbstractVehicle load, Vec3 drum, TowLink link, Component why) {
        brake(load);
        link.reel(HOLD);
        for (Player player : load.level().players()) {
            if (player.distanceToSqr(drum) < HEARD * HEARD) {
                player.displayClientMessage(why, true);
            }
        }
    }

}
