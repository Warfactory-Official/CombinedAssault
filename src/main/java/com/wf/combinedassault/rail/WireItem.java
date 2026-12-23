package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.Supply;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Click a piece of track to electrify it or take that down again; sneak-click for all the track joined to it. */
public class WireItem extends Item {

    private static final double REACH = 2;

    private final Supply supply;

    public WireItem(Supply supply, Properties properties) {
        super(properties);
        this.supply = supply;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() instanceof ServerPlayer player) {
            Vec3 at = context.getClickLocation();
            boolean all = player.isSecondaryUseActive();
            level.getServer().execute(() -> player.displayClientMessage(click(RailLevel.get(level), at, all), true));
        }
        return InteractionResult.SUCCESS;
    }

    private Component click(RailLevel rail, Vec3 at, boolean all) {
        RailMap map = rail.map();
        RailMap.Hit hit = map.nearest(at.x, at.y, at.z, REACH);
        if (hit == null) {
            return Component.translatable("rail.combinedassault.no_track");
        }
        boolean on = !map.supplied(hit.edge(), supply);
        double metres = 0;
        Component refusal = null;
        for (int edge : all ? map.connected(hit.edge()) : Set.of(hit.edge())) {
            if (map.supplied(edge, supply) != on) {
                Component why = rail.electrify(edge, supply, on);
                metres += why == null ? map.path(edge).length() : 0;
                refusal = why == null ? refusal : why;
            }
        }
        return refusal != null ? refusal : Component.translatable("rail.combinedassault." + (on ? "electrified" : "cut_off"), Math.round(metres));
    }
}
