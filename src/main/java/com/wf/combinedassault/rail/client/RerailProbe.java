package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.SystemRepair;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.car.Rerail;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeContext;
import com.wf.wflib.probe.api.ProbeElement;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class RerailProbe {

    private RerailProbe() {
    }

    public static void append(ProbeInfo info, ProbeContext ctx, AbstractVehicle vehicle) {
        if (!(vehicle instanceof RailCar car) || !Rerail.offered(car)) {
            return;
        }
        ProbeAction action = ProbeAction.of(Rerail.ACTION, 0, Component.translatable("rail.combinedassault.rerail")).timed(Rerail.TICKS);
        ItemStack tool = SystemRepair.tool(ctx.player(), ComponentKind.HULL);
        if (!tool.isEmpty()) {
            action = action.withIcon(new ProbeElement.Icon(tool, 10, false));
        }
        Component refusal = ClientRails.map() == null || ClientRails.map().nearest(car.getX(), car.getY(), car.getZ(), Rerail.REACH) == null
                ? Component.translatable("rail.combinedassault.rerail.no_track") : Rerail.refusal(ctx.player(), car);
        info.action(refusal == null ? action : action.unavailable(refusal));
    }
}
