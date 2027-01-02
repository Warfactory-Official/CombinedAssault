package com.wf.combinedassault.tether;

import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.tether.client.TetherClient;
import com.wf.combinedassault.tether.gametest.TetherGameTest;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Set;

public final class TetherSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "tether";
    }

    @Override
    public Set<String> requires() {
        return Set.of("rocket");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("tether-1")
                .playToServer(TetherBoardMessage.TYPE, TetherBoardMessage.STREAM_CODEC, TetherBoardMessage::handle));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityMountEvent.class, event -> {
            if (event.isDismounting() && !event.getLevel().isClientSide() && event.getEntityMounting() instanceof Player player
                    && event.getEntityBeingMounted() instanceof RocketVehicle ship) {
                ship.seats.stream().filter(seat -> seat.passengerId == player.getId()).findFirst()
                        .ifPresent(seat -> Tether.leave(player, ship, seat.seatIndex));
            }
        });
        NeoForge.EVENT_BUS.addListener(EntityTickEvent.Post.class, event -> {
            if (event.getEntity() instanceof RocketVehicle ship && !ship.level().isClientSide()
                    && !ship.tethers().isEmpty()) {
                Tether.tick(ship);
            }
        });
        GameTestSetup.tests(modBus, TetherGameTest.class);
        if (GameTestHooks.isGametestEnabled()) {
            // Suit sources close at load; the test cannot add its own any later.
            modBus.addListener(FMLCommonSetupEvent.class, event -> TetherGameTest.fakeSuit());
        }
    }

    @Override
    public void registerClient(IEventBus modBus) {
        TetherClient.register(modBus);
    }
}
