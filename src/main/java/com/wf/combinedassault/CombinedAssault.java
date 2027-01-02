package com.wf.combinedassault;

import com.wf.combinedassault.aircraft.AircraftSystem;
import com.wf.combinedassault.airdefense.AirDefenseSystem;
import com.wf.combinedassault.ballistics.BallisticsSystem;
import com.wf.combinedassault.camo.CamoSystem;
import com.wf.combinedassault.cargo.CargoSystem;
import com.wf.combinedassault.crane.CraneSystem;
import com.wf.combinedassault.deck.DeckSystem;
import com.wf.combinedassault.dynamics.DynamicsSystem;
import com.wf.combinedassault.energy.EnergySystem;
import com.wf.combinedassault.hud.HudSystem;
import com.wf.combinedassault.indirect.IndirectSystem;
import com.wf.combinedassault.labs.LabsSystem;
import com.wf.combinedassault.naval.NavalSystem;
import com.wf.combinedassault.pack.PackSystem;
import com.wf.combinedassault.props.PropsSystem;
import com.wf.combinedassault.radar.RadarSystem;
import com.wf.combinedassault.rail.RailSystem;
import com.wf.combinedassault.render.RenderSystem;
import com.wf.combinedassault.tow.TowSystem;
import com.wf.combinedassault.uav.UavSystem;
import com.wf.combinedassault.vehicle.VehicleSystem;
import com.wf.combinedassault.rocket.RocketSystem;
import com.wf.combinedassault.tether.TetherSystem;
import com.wf.combinedassault.satellite.SatelliteSystem;
import com.wf.combinedassault.walker.WalkerSystem;
import com.wf.combinedassault.weapon.WeaponSystem;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.packs.api.PackHost;
import com.wf.wflib.packs.api.PackHosts;
import com.wf.wflib.packs.api.PackSpec;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import com.wf.wflib.platform.ids.Ids;

@Mod(CombinedAssault.MOD_ID)
public class CombinedAssault {

    public static final String MOD_ID = "combinedassault";
    public static final Logger LOGGER = LogManager.getLogger(CombinedAssault.class);
    public static final List<CombinedAssaultSystem> SYSTEMS = List.of(
            new CamoSystem(),
            new EnergySystem(),
            new CargoSystem(),
            new PropsSystem(),
            new RenderSystem(),
            new HudSystem(),
            new IndirectSystem(),
            new UavSystem(),
            new WeaponSystem(),
            new BallisticsSystem(),
            new RadarSystem(),
            new AirDefenseSystem(),
            new TowSystem(),
            new CraneSystem(),
            new RailSystem(),
            new WalkerSystem(),
            new RocketSystem(),
            new TetherSystem(),
            new SatelliteSystem(),
            new NavalSystem(),
            new AircraftSystem(),
            new DeckSystem(),
            new DynamicsSystem(),
            new VehicleSystem(),
            new PackSystem(),
            new LabsSystem());

    private static PackHost packs;

    public static PackHost packs() {
        return packs;
    }

    /** Hash set: everything under {@code combinedassault/}, model files under {@code assets/}. */
    static boolean hashed(String path) {
        return path.startsWith(MOD_ID + "/") || path.startsWith("assets/")
                && (path.endsWith(".gltf") || path.endsWith(".glb") || path.endsWith(".bin"));
    }

    public CombinedAssault(IEventBus modEventBus, ModContainer modContainer) {
        packs = PackHosts.register(PackSpec.builder(MOD_ID, "CombinedAssault").keys("license", "authors")
                .hashed(CombinedAssault::hashed).holdArchives().createGameDir().clientResources().serverData().build());
        packs.rescan();
        WFSystems.define(MOD_ID, modEventBus, modContainer, SYSTEMS);
    }

    public static ResourceLocation modLocation(String name) {
        return Ids.of(MOD_ID, name);
    }

    public static ResourceLocation resourceLocation(String location) {
        return Ids.parse(location);
    }

}
