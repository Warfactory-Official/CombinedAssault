package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.SystemRepair;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.car.Rerail;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeContext;
import com.wf.wflib.probe.api.ProbeElement;
import com.wf.wflib.probe.api.ProbeInfo;
import com.wf.wflib.probe.api.ProbeNode;
import com.wf.wflib.probe.api.ProbeProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class RerailProbe {

    private static final int COLOUR = 0xFFFFA030;

    private RerailProbe() {
    }

    public static void register() {
        ProbeProviders.addEntityNodes(CombinedAssault.modLocation("rerail_node"), entity -> entity instanceof RailCar, RerailProbe::nodes,
                ProbeProviders.CAPABILITY_PRIORITY);
    }

    private static void nodes(List<ProbeNode> out, ProbeContext ctx, Entity entity) {
        RailCar car = (RailCar) entity;
        if (!Rerail.offered(car) || ctx.player().isPassenger()) {
            return;
        }
        AABB box = car.getBoundingBox();
        // Clear of the hull node at the box's middle.
        Vec3 at = box.getCenter().add(0, box.getYsize() / 2, 0)
                .add(car.position(ctx.partialTick()).subtract(car.position()));
        out.add(new ProbeNode("rerail", at, info -> fill(info, ctx, car)).colour(COLOUR));
    }

    private static void fill(ProbeInfo info, ProbeContext ctx, RailCar car) {
        info.title(car.getDisplayName());
        ProbeAction action = ProbeAction.of(Rerail.ACTION, 0, Component.translatable("rail.combinedassault.rerail")).timed(Rerail.TICKS);
        ItemStack tool = SystemRepair.tool(ctx.player(), ComponentKind.HULL);
        if (!tool.isEmpty()) {
            action = action.withIcon(new ProbeElement.Icon(tool, 10, false));
        }
        RailMap map = ClientRails.map();
        Component refusal = map == null || map.nearest(car.getX(), car.getY(), car.getZ(), Rerail.REACH) == null
                ? Component.translatable("rail.combinedassault.rerail.no_track") : Rerail.refusal(ctx.player(), car);
        info.action(refusal == null ? action : action.unavailable(refusal));
    }
}
