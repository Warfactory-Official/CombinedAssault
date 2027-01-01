package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.pack.VehicleDataTypes;
import com.wf.combinedassault.pack.client.DisplayTypes;
import com.wf.combinedassault.pack.client.vehicle.SimpleVehicleDisplay;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplayPojo;
import com.wf.combinedassault.pack.serialize.GsonUtil;
import com.wf.combinedassault.rail.car.RailCarData;
import com.wf.combinedassault.rail.car.RailCarDataPojo;
import com.wf.combinedassault.rail.car.BuildAction;
import com.wf.combinedassault.rail.car.DoorAction;
import com.wf.combinedassault.rail.car.ErectorAction;
import com.wf.combinedassault.rail.car.Rerail;
import com.wf.combinedassault.rail.car.ScheduleAction;
import com.wf.combinedassault.rail.car.StrapAction;
import com.wf.combinedassault.rail.car.UncoupleAction;
import com.wf.combinedassault.rail.client.BedModel;
import com.wf.combinedassault.rail.client.RailHud;
import com.wf.combinedassault.rail.client.RerailProbe;
import com.wf.combinedassault.rail.client.Straps;
import com.wf.combinedassault.rail.client.TrackGhost;
import com.wf.combinedassault.rail.client.TrackRenderer;
import com.wf.combinedassault.rail.gametest.TrackGameTest;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.combinedassault.rail.station.client.StationClient;
import com.wf.combinedassault.rail.gametest.CargoFillGameTest;
import com.wf.combinedassault.rail.car.ManyTracksGameTest;
import com.wf.combinedassault.rail.gametest.MonorailGameTest;
import com.wf.combinedassault.rail.gametest.StationGameTest;
import com.wf.combinedassault.rail.gametest.TrainGameTest;
import com.wf.combinedassault.render.animation.context.AnimationContextFactory;
import com.wf.combinedassault.vehicle.VehicleTabs;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.combinedassault.vehicle.interact.InteractionTypes;
import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import com.wf.wflib.round.api.Rounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.DirectionalPayloadHandler;

import java.util.Set;

public final class RailSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "rail";
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:physics");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        RailContent.BLOCKS.register(modBus);
        RailContent.ITEMS.register(modBus);
        RailContent.BLOCK_ENTITIES.register(modBus);
        RailContent.ENTITIES.register(modBus);
        StationContent.register(modBus);
        modBus.addListener(RegisterCapabilitiesEvent.class, event -> event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,
                RailContent.POWER_ENTITY.get(), (block, side) -> block.buffer));
        VehicleTabs.addMisc(RailContent.TRACK_ITEM);
        VehicleTabs.addMisc(RailContent.MONORAIL_ITEM);
        VehicleTabs.addMisc(RailContent.OVERHEAD_WIRE);
        VehicleTabs.addMisc(RailContent.THIRD_RAIL);
        VehicleTabs.addMisc(RailContent.BUFFER_STOP);
        RailContent.BLOCK_ITEMS.forEach(VehicleTabs::addMisc);
        VehicleDataTypes.register("rail_car", json -> {
            RailCarData data = new RailCarData();
            data.build(GsonUtil.GSON.fromJson(json, RailCarDataPojo.class));
            return data;
        });
        DisplayTypes.register("rail_car", json -> new SimpleVehicleDisplay(GsonUtil.GSON.fromJson(json, VehicleDisplayPojo.class)),
                AnimationContextFactory.vehicle());
        InteractionTypes.register(CombinedAssault.modLocation("uncouple"), UncoupleAction::create);
        InteractionTypes.register(CombinedAssault.modLocation("strap"), StrapAction::create);
        InteractionTypes.register(CombinedAssault.modLocation("train_schedule"), ScheduleAction::create);
        InteractionTypes.register(CombinedAssault.modLocation("rail_doors"), DoorAction::create);
        InteractionTypes.register(CombinedAssault.modLocation("track_build"), BuildAction::create);
        InteractionTypes.register(CombinedAssault.modLocation("erector"), ErectorAction::create);
        Rerail.register();
        Rounds.addImpactSite(RailLevel::awaited);
        ServerTicks.LEVEL_POST.register(CombinedAssault.modLocation("rail"), TickOrder.RAIL, RailLevel::tick);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                RailTraffic.forget(level);
            }
        });
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("rail-2")
                .playToClient(RailMessage.TYPE, RailMessage.STREAM_CODEC, RailMessage::handle)
                .playToClient(BuildMessage.TYPE, BuildMessage.STREAM_CODEC, BuildMessage::show)
                .playToServer(BuildMessage.Set.TYPE, BuildMessage.Set.STREAM_CODEC, BuildMessage.Set::handle)
                .playToServer(CraneMessage.TYPE, CraneMessage.STREAM_CODEC, CraneMessage::handle)
                .playBidirectional(ScheduleMessage.TYPE, ScheduleMessage.STREAM_CODEC,
                        new DirectionalPayloadHandler<>(ScheduleMessage::show, ScheduleMessage::set)));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> send(event.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> send(event.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> send(event.getEntity()));
        GameTestSetup.tests(modBus, TrackGameTest.class, TrainGameTest.class, StationGameTest.class,
                CargoFillGameTest.class, MonorailGameTest.class, ManyTracksGameTest.class);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            RailHud.register();
            RerailProbe.register();
        }));
        modBus.addListener(BedModel::wrap);
        StationClient.register(modBus);
        NeoForge.EVENT_BUS.addListener(TrackRenderer::render);
        NeoForge.EVENT_BUS.addListener(TrackGhost::render);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel().isClientSide()) {
                TrackGhost.clear();
                Straps.clear();
            }
        });
    }

    private static void send(Player player) {
        if (player instanceof ServerPlayer server) {
            RailLevel.sendAll(server);
        }
    }
}
