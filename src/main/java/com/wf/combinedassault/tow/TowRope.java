package com.wf.combinedassault.tow;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.probe.api.ProbeActions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Hand-pulled cable tow. Rear hitch ({@link HitchInfo} with CABLE) pays a loose rope into a player's hand; the
 * towed vehicle's front eye ({@link TowableInfo#offset}) takes it => {@link TowLinks#couple}. Loose end =
 * synced {@link AbstractVehicle#ROPE_HOLDER} / {@link AbstractVehicle#ROPE_HITCH} on the tractor; nothing saved.
 * Rigid hitch and sling stay on {@link TowCoupler}.
 */
public final class TowRope {

    public static final ResourceLocation ACTION = CombinedAssault.modLocation("tow_rope");

    /** Player eye -> node, blocks. */
    public static final double REACH = 4.5;

    /** Loose rope parts at {@code cable_length} + this from the hand. */
    private static final double SLACK = 2;

    public static final int PULL = 0;
    public static final int DROP = 1;
    public static final int ATTACH = 2;
    public static final int DETACH = 3;
    /** Tractor side: its cable-towed vehicle's rope into the hand. */
    public static final int RECALL = 4;

    /** Winch hitch ({@link HitchInfo#winch}) with a load on. */
    public static final int REEL_IN = 5;
    public static final int PAY_OUT = 6;
    public static final int HOLD = 7;

    private TowRope() {
    }

    public static void register() {
        ProbeActions.registerEntity(ACTION, (player, entity, arg) -> entity instanceof AbstractVehicle vehicle
                && perform(player, vehicle, arg));
    }

    /** arg = op | hitch index << 4; index unused on the towed side. */
    public static int arg(int op, int hitch) {
        return op | hitch << 4;
    }

    // ---------------------------------------------------------------- state

    public static boolean loose(AbstractVehicle tractor) {
        return tractor.getEntityData().get(AbstractVehicle.ROPE_HOLDER) >= 0;
    }

    /** Hitch of the loose rope, null = none. */
    @Nullable
    public static HitchInfo looseHitch(AbstractVehicle tractor) {
        int index = tractor.getEntityData().get(AbstractVehicle.ROPE_HITCH);
        return loose(tractor) && index >= 0 && index < tractor.towing.hitches.size() ? tractor.towing.hitches.get(index) : null;
    }

    /** The vehicle whose loose rope this player holds. Client + server. */
    @Nullable
    public static AbstractVehicle held(Player player) {
        return player.level().getEntitiesOfClass(AbstractVehicle.class, player.getBoundingBox().inflate(FuelHose.SEARCH),
                v -> v.getEntityData().get(AbstractVehicle.ROPE_HOLDER) == player.getId()).stream().findFirst().orElse(null);
    }

    /** Hitches that pay a rope: CABLE mode. */
    public static boolean ropeHitch(HitchInfo hitch) {
        return hitch.supports(TowMode.CABLE);
    }

    /** Front eye takes a rope. */
    public static boolean eye(AbstractVehicle vehicle) {
        return vehicle.towing.towable.supports(TowMode.CABLE) && vehicle.towing.towable.cable;
    }

    /** The cable coupling this vehicle hangs on, null = none. */
    @Nullable
    public static TowLink cableLink(AbstractVehicle towed) {
        TowLink link = towed.towLink();
        return link != null && link.mode() == TowMode.CABLE ? link : null;
    }

    /** {@link #cableLink} != null from synced state. */
    public static boolean roped(AbstractVehicle towed) {
        int packed = towed.getTowHitch();
        return packed >= 0 && packed % TowMode.COUNT == TowMode.CABLE.ordinal();
    }

    /** Vehicle on the rope of hitch {@code index}, from synced state. */
    @Nullable
    public static AbstractVehicle load(AbstractVehicle tractor, int index) {
        double length = tractor.towing.hitches.get(index).cableLength + TowSolver.BREAK_MARGIN;
        return tractor.level().getEntitiesOfClass(AbstractVehicle.class, tractor.getBoundingBox().inflate(length),
                v -> v.getTowTractorId() == tractor.getId() && v.getTowHitch() == index * TowMode.COUNT + TowMode.CABLE.ordinal())
                .stream().findFirst().orElse(null);
    }

    /** Why {@code held}'s rope will not take {@code towed}; null = it will. Pure, client + server. */
    @Nullable
    public static Component refusal(AbstractVehicle tractor, HitchInfo hitch, AbstractVehicle towed) {
        if (tractor == towed) {
            return Component.translatable("tips.tow.rope.self");
        }
        TowLinks.Refusal refusal = TowLinks.check(tractor, towed, hitch, TowMode.CABLE, false);
        if (refusal == TowLinks.Refusal.NONE) {
            double gap = TowLinks.hitchPoint(tractor, hitch).distanceTo(TowLinks.attachPoint(towed, TowMode.CABLE));
            return gap > hitch.cableLength ? Component.translatable("tips.tow.rope.short") : null;
        }
        return switch (refusal) {
            case NOT_STOWED -> Component.translatable("tips.tow.not_stowed", towed.getDisplayName());
            case ALREADY_TOWED -> Component.translatable("tips.tow.rope.taken");
            case WOULD_LOOP -> Component.translatable("tips.tow.rope.loop");
            case TOO_HEAVY -> Winch.heavy(towed, hitch.maxMass);
            default -> Component.translatable("tips.tow.refused", towed.getDisplayName());
        };
    }

    // ---------------------------------------------------------------- server ops

    /** Server path of {@link #ACTION}: reach, then the op; each re-validates. */
    public static boolean perform(ServerPlayer player, AbstractVehicle vehicle, int arg) {
        int op = arg & 0xF;
        int index = arg >>> 4;
        if (vehicle.isDestroyed() && op != ATTACH && op != DETACH) {
            return false;
        }
        return switch (op) {
            case PULL -> index < vehicle.towing.hitches.size() && near(player, TowLinks.hitchPoint(vehicle, vehicle.towing.hitches.get(index)))
                    && pull(vehicle, index, player);
            case DROP -> index < vehicle.towing.hitches.size() && near(player, TowLinks.hitchPoint(vehicle, vehicle.towing.hitches.get(index)))
                    && drop(vehicle, player);
            case ATTACH -> near(player, TowLinks.couplingPoint(vehicle)) && attach(vehicle, player);
            case DETACH -> near(player, TowLinks.couplingPoint(vehicle)) && detach(vehicle, player);
            case RECALL -> index < vehicle.towing.hitches.size()
                    && near(player, TowLinks.hitchPoint(vehicle, vehicle.towing.hitches.get(index)))
                    && TowLinks.occupant(vehicle, vehicle.towing.hitches.get(index).id) instanceof AbstractVehicle towed
                    && detach(towed, player);
            case REEL_IN -> winch(player, vehicle, index, Winch.IN);
            case PAY_OUT -> winch(player, vehicle, index, Winch.OUT);
            case HOLD -> winch(player, vehicle, index, Winch.HOLD);
            default -> false;
        };
    }

    private static boolean winch(ServerPlayer player, AbstractVehicle tractor, int index, int direction) {
        if (index >= tractor.towing.hitches.size()) {
            return false;
        }
        HitchInfo hitch = tractor.towing.hitches.get(index);
        AbstractVehicle load = hitch.winch == null || !near(player, TowLinks.hitchPoint(tractor, hitch)) ? null
                : TowLinks.occupant(tractor, hitch.id);
        TowLink link = load == null ? null : cableLink(load);
        if (link == null) {
            return false;
        }
        tell(player, Winch.command(link, hitch, load, direction));
        return link.reel() == direction;
    }

    private static boolean near(Player player, Vec3 node) {
        return player.getEyePosition().distanceTo(node) <= REACH + 1;
    }

    /** Pays a loose rope from the tractor's hitch into the player's hand. */
    public static boolean pull(AbstractVehicle tractor, int index, Player player) {
        HitchInfo hitch = tractor.towing.hitches.get(index);
        if (!ropeHitch(hitch)) {
            return false;
        }
        if (held(player) != null || FuelHose.heldTanker(player) != null) {
            tell(player, Component.translatable("tips.tow.rope.holding"));
        } else if (loose(tractor)) {
            tell(player, Component.translatable("tips.tow.rope.loose"));
        } else if (TowLinks.occupant(tractor, hitch.id) != null) {
            tell(player, Component.translatable("tips.tow.rope.occupied"));
        } else {
            tractor.getEntityData().set(AbstractVehicle.ROPE_HITCH, index);
            tractor.getEntityData().set(AbstractVehicle.ROPE_HOLDER, player.getId());
            return true;
        }
        return false;
    }

    /** Loose rope back onto its hitch. */
    public static boolean drop(AbstractVehicle tractor, Player player) {
        if (!loose(tractor)) {
            return false;
        }
        release(tractor);
        return true;
    }

    /** The rope in this player's hand goes onto {@code towed}'s front eye. */
    public static boolean attach(AbstractVehicle towed, Player player) {
        AbstractVehicle tractor = held(player);
        HitchInfo hitch = tractor == null ? null : looseHitch(tractor);
        if (hitch == null) {
            return false;
        }
        Component refusal = refusal(tractor, hitch, towed);
        if (refusal != null) {
            tell(player, refusal);
            return false;
        }
        if (!TowLinks.couple(tractor, towed, hitch, TowMode.CABLE)) {
            return false;
        }
        release(tractor);
        tell(player, Component.translatable("tips.tow.on_cable", towed.getDisplayName(), TowCoupler.hitchName(tractor, hitch.id)));
        return true;
    }

    /** Cable off the front eye, its end into the player's hand (hand busy => rope drops). */
    public static boolean detach(AbstractVehicle towed, Player player) {
        TowLink link = cableLink(towed);
        if (link == null) {
            return false;
        }
        AbstractVehicle tractor = link.tractor();
        int index = tractor.towing.hitches.indexOf(link.hitch());
        TowLinks.uncouple(towed);
        tell(player, Component.translatable("tips.tow.uncoupled", towed.getDisplayName(),
                TowCoupler.hitchName(tractor, link.hitchId())));
        if (index >= 0 && !loose(tractor) && held(player) == null && FuelHose.heldTanker(player) == null) {
            tractor.getEntityData().set(AbstractVehicle.ROPE_HITCH, index);
            tractor.getEntityData().set(AbstractVehicle.ROPE_HOLDER, player.getId());
        }
        return true;
    }

    public static void release(AbstractVehicle tractor) {
        tractor.getEntityData().set(AbstractVehicle.ROPE_HOLDER, -1);
        tractor.getEntityData().set(AbstractVehicle.ROPE_HITCH, -1);
    }

    /** Server, every vehicle tick: the holder keeps the rope while alive and within its length. */
    public static void tick(AbstractVehicle tractor) {
        if (!loose(tractor)) {
            return;
        }
        HitchInfo hitch = looseHitch(tractor);
        if (hitch == null || !(tractor.level().getEntity(tractor.getEntityData().get(AbstractVehicle.ROPE_HOLDER)) instanceof Player player)
                || !player.isAlive() || player.level() != tractor.level()
                || FuelHose.hand(player, 1).distanceTo(TowLinks.hitchPoint(tractor, hitch)) > hitch.cableLength + SLACK
                || TowLinks.occupant(tractor, hitch.id) != null) {
            release(tractor);
        }
    }

    private static void tell(Player player, Component message) {
        if (player instanceof ServerPlayer sp) {
            sp.displayClientMessage(message, true);
        }
    }

}
