package com.wf.combinedassault.walker;

import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.world.level.Level;

public class WalkerData extends BaseVehicleData<WalkerVehicle> {

    private WalkerPojo.Attributes attributes;

    public void build(WalkerPojo pojo) {
        super.build(pojo);
        attributes = pojo.attributes;
    }

    @Override
    public AbstractVehicle fromCustom(Level level) {
        return new WalkerVehicle(WalkerContent.WALKER.get(), level);
    }

    @Override
    protected TowClass towClass() {
        return TowClass.GROUND;
    }

    @Override
    public void inject(WalkerVehicle vehicle) {
        vehicle.configure(attributes);
    }
}
