package com.wf.combinedassault.satellite;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.VehicleDataTypes;
import com.wf.combinedassault.pack.client.DisplayTypes;
import com.wf.combinedassault.pack.client.vehicle.SimpleVehicleDisplay;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplayPojo;
import com.wf.combinedassault.pack.serialize.GsonUtil;
import com.wf.combinedassault.render.animation.context.AnimationContextFactory;
import com.wf.combinedassault.satellite.gametest.SatelliteGameTest;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.wflib.orbital.api.SatBody;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

import java.util.Set;

/** Bodies of WFLib satellites whose record names a {@code combinedassault:satellite} pack vehicle. */
public final class SatelliteSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "satellite";
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:physics", "wflib:orbital");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        SatelliteContent.ENTITIES.register(modBus);
        VehicleDataTypes.register("satellite", json -> {
            SatelliteData data = new SatelliteData();
            data.build(GsonUtil.GSON.fromJson(json, SatellitePojo.class));
            return data;
        });
        DisplayTypes.register("satellite", json -> new SimpleVehicleDisplay(GsonUtil.GSON.fromJson(json, VehicleDisplayPojo.class)),
                AnimationContextFactory.vehicle());
        SatBody.PROVIDERS.register(CombinedAssault.modLocation("satellite"), 0, (level, body) -> {
            BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(body).orElse(null);
            if (!(data instanceof SatelliteData)
                    || !(data.construct(level, Vec3.ZERO, 0, 0) instanceof SatelliteVehicle satellite)) {
                return null;
            }
            satellite.setDisplayId(body);
            return satellite;
        });
        GameTestSetup.tests(modBus, SatelliteGameTest.class);
    }
}
