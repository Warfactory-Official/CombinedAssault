package com.wf.combinedassault.rocket;

import com.wf.combinedassault.rocket.flight.Stage;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.world.level.Level;

public class RocketData extends BaseVehicleData<RocketVehicle> {

    private RocketPojo.Attributes attributes;
    private Stage stage;

    public void build(RocketPojo pojo) {
        super.build(pojo);
        attributes = pojo.attributes;
        stage = new Stage(String.valueOf(getVehicleId()), getPhysicsInfo().mass, attributes.fuel, attributes.length, attributes.radius,
                attributes.thrust, attributes.burnRate, Math.toRadians(attributes.gimbal), attributes.dragArea);
    }

    @Override
    public AbstractVehicle fromCustom(Level level) {
        return new RocketVehicle(RocketContent.ROCKET.get(), level);
    }

    @Override
    public void inject(RocketVehicle vehicle) {
        vehicle.configure(attributes, stage);
    }

    public boolean crewed() {
        return attributes.crewed;
    }
}
