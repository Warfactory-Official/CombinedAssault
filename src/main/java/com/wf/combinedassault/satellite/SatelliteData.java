package com.wf.combinedassault.satellite;

import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.world.level.Level;

public class SatelliteData extends BaseVehicleData<SatelliteVehicle> {

    private SatellitePojo.Attributes attributes;

    public void build(SatellitePojo pojo) {
        super.build(pojo);
        attributes = pojo.attributes;
    }

    @Override
    public AbstractVehicle fromCustom(Level level) {
        return new SatelliteVehicle(SatelliteContent.SATELLITE.get(), level);
    }

    @Override
    public void inject(SatelliteVehicle vehicle) {
        vehicle.configure(attributes);
    }
}
