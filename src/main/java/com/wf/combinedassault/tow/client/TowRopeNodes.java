package com.wf.combinedassault.tow.client;

import com.wf.combinedassault.tow.HitchInfo;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowRope;
import com.wf.combinedassault.tow.Winch;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeInfo;
import com.wf.wflib.probe.api.ProbeNode;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.List;
import java.util.Locale;

/** Probe nodes of {@link TowRope}: rear rope hitches (pull / drop / recall), front eye (attach held rope / detach). */
@OnlyIn(Dist.CLIENT)
public final class TowRopeNodes {

    private static final String KEY = "access.combinedassault.rope_";
    private static final int COLOUR = 0xFFC8A064;

    private TowRopeNodes() {
    }

    /** {@code drift}: interpolation shift of the hull, as the other vehicle nodes. */
    public static void add(List<ProbeNode> out, AbstractVehicle vehicle, Player player, Vec3 drift) {
        if (vehicle.towing.hitches.isEmpty() && !vehicle.towing.towable.enabled) {
            return;
        }
        List<HitchInfo> hitches = vehicle.towing.hitches;
        for (int i = 0; i < hitches.size(); i++) {
            HitchInfo hitch = hitches.get(i);
            if (!TowRope.ropeHitch(hitch)) {
                continue;
            }
            int index = i;
            out.add(new ProbeNode("tow_hitch:" + i, TowLinks.hitchPoint(vehicle, hitch).add(drift),
                    info -> hitchPanel(info, vehicle, player, hitch, index)).colour(COLOUR).reach(TowRope.REACH));
        }
        eye(out, vehicle, player, drift);
    }

    /** All a wreck has. */
    public static void eye(List<ProbeNode> out, AbstractVehicle vehicle, Player player, Vec3 drift) {
        if (TowRope.eye(vehicle)) {
            AbstractVehicle tractor = TowRope.held(player);
            if (TowRope.roped(vehicle) || tractor != null && tractor != vehicle) {
                out.add(new ProbeNode("tow_eye", TowLinks.couplingPoint(vehicle).add(drift),
                        info -> eyePanel(info, vehicle, tractor)).colour(COLOUR).reach(TowRope.REACH));
            }
        }
    }

    private static void hitchPanel(ProbeInfo info, AbstractVehicle vehicle, Player player, HitchInfo hitch, int index) {
        info.title(Component.translatable("probe.combinedassault.tow_hitch"));
        AbstractVehicle load = TowRope.load(vehicle, index);
        if (TowRope.looseHitch(vehicle) == hitch) {
            ProbeAction drop = ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.DROP, index), Component.translatable(KEY + "drop"));
            info.action(vehicle.getEntityData().get(AbstractVehicle.ROPE_HOLDER) == player.getId() ? drop
                    : drop.unavailable(Component.translatable("tips.tow.rope.loose")));
        } else if (load != null) {
            if (hitch.winch != null) {
                ProbeAction in = ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.REEL_IN, index), Component.translatable("access.combinedassault.winch_in"));
                info.text(Component.translatable("probe.combinedassault.winch_rope", String.format(Locale.ROOT, "%.1f", load.getTowCable())));
                info.action(Winch.tooHeavy(hitch.winch, load) ? in.unavailable(Winch.heavy(load, hitch.winch.maxMass)) : in);
                info.action(ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.PAY_OUT, index), Component.translatable("access.combinedassault.winch_out")));
                info.action(ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.HOLD, index), Component.translatable("access.combinedassault.winch_hold")));
            }
            info.action(ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.RECALL, index), Component.translatable(KEY + "detach")));
        } else {
            ProbeAction pull = ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.PULL, index), Component.translatable(KEY + "pull"));
            info.action(TowRope.loose(vehicle) ? pull.unavailable(Component.translatable("tips.tow.rope.loose"))
                    : TowRope.held(player) != null ? pull.unavailable(Component.translatable("tips.tow.rope.holding")) : pull);
        }
    }

    private static void eyePanel(ProbeInfo info, AbstractVehicle vehicle, AbstractVehicle tractor) {
        info.title(Component.translatable("probe.combinedassault.tow_eye"));
        if (TowRope.roped(vehicle)) {
            info.action(ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.DETACH, 0), Component.translatable(KEY + "detach")));
            return;
        }
        HitchInfo hitch = TowRope.looseHitch(tractor);
        ProbeAction attach = ProbeAction.of(TowRope.ACTION, TowRope.arg(TowRope.ATTACH, 0), Component.translatable(KEY + "attach"));
        Component refusal = hitch == null ? Component.translatable("tips.tow.refused", vehicle.getDisplayName())
                : TowRope.refusal(tractor, hitch, vehicle);
        info.action(refusal == null ? attach : attach.unavailable(refusal));
    }

}
