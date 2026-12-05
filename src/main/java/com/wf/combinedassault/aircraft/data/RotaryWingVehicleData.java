package com.wf.combinedassault.aircraft.data;

import com.google.gson.JsonObject;
import com.wf.combinedassault.aircraft.AcroFlight;
import com.wf.combinedassault.aircraft.AircraftContent;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.dynamics.part.LandingGearUnit;
import com.wf.combinedassault.uav.multirotor.MultirotorFlight;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.RopeUnit;
import com.wf.combinedassault.vehicle.part.data.RopeUnitData;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.Map;

public class RotaryWingVehicleData extends BaseVehicleData<RotaryWingVehicle> {

    public float mainRotorForce = 13720f;
    public float ceiling = 256;
    public float ceilingHard;
    public float xRotSpeedAcceleration = 1f;
    public float xRotSpeedMax = 4;
    public float yRotSpeedAcceleration = 1;
    public float yRotSpeedMax = 4;
    public float zRotSpeedAcceleration = 1;
    public float zRotSpeedMax = 4;
    public float maxAirSpeed = 1f;
    public JsonObject acro;
    public JsonObject multirotor;
    public boolean fastRoping;
    public String fastRopingDoorId;
    public String landingGearPartId;

    @Override
    public AbstractVehicle fromCustom(Level level) {
       return new RotaryWingVehicle(AircraftContent.ROTARY_WING_VEHICLE.get(), level);
    }

    @Override
    public PartUnitsAndSeats createPartUnits(AbstractVehicle vehicle) {
        if (vehicle instanceof RotaryWingVehicle rotaryWingVehicle) {
            PartUnitsAndSeats result = super.createPartUnits(vehicle);
            PartUnit<?> landingGearUnit = result.partUnitMap().get(this.landingGearPartId);
            if (landingGearUnit instanceof LandingGearUnit switchableUnit) {
                rotaryWingVehicle.landingGear = switchableUnit;
            }
            Map<String, PartUnit<?>> partUnitMap = new LinkedHashMap<>(result.partUnitMap());
            if (fastRoping) {
                RopeUnit ropeUnit = new RopeUnit(partUnitMap.size(), vehicle, RopeUnitData.create("fast_roping_rope", 32));
                partUnitMap.put(ropeUnit.getId(), ropeUnit);
                ropeUnit.retract();
                rotaryWingVehicle.fastRopingRope = ropeUnit;
            }
            RopeUnit cargoRope = new RopeUnit(partUnitMap.size(), vehicle, RopeUnitData.create("cargo_rope", 8));
            partUnitMap.put(cargoRope.getId(), cargoRope);
            cargoRope.retract();
            rotaryWingVehicle.cargoRope = cargoRope;
            return new PartUnitsAndSeats(partUnitMap, result.seats(), result.groups());
        }
        return null;
    }

    public void build(RotaryWingVehicleDataPojo pojo) {
        super.build(pojo);
        this.mainRotorForce = pojo.attributes.mainRotorForce;
        this.ceiling = pojo.attributes.ceiling;
        this.ceilingHard = pojo.attributes.ceilingHard;
        this.xRotSpeedAcceleration = pojo.attributes.xRotSpeedAcceleration;
        this.xRotSpeedMax = pojo.attributes.xRotSpeedMax;
        this.yRotSpeedAcceleration = pojo.attributes.yRotSpeedAcceleration;
        this.yRotSpeedMax = pojo.attributes.yRotSpeedMax;
        this.zRotSpeedAcceleration = pojo.attributes.zRotSpeedAcceleration;
        this.zRotSpeedMax = pojo.attributes.zRotSpeedMax;
        this.maxAirSpeed = pojo.attributes.maxAirSpeed;
        this.acro = pojo.attributes.acro;
        this.multirotor = pojo.attributes.multirotor;
        this.fastRoping = pojo.attributes.fastRoping;
        this.fastRopingDoorId = pojo.attributes.fastRopingDoorId;
        this.landingGearPartId = pojo.landingGearPartId;
    }

    @Override
    protected TowClass towClass() {
        return TowClass.AIRCRAFT;
    }

    public void inject(RotaryWingVehicle vehicle) {
        vehicle.mainRotorForce = this.mainRotorForce;
        vehicle.ceiling = this.ceiling;
        vehicle.ceilingHard = this.ceilingHard;
        vehicle.xRotSpeedAcceleration = this.xRotSpeedAcceleration;
        vehicle.xRotSpeedMax = this.xRotSpeedMax;
        vehicle.yRotSpeedAcceleration = this.yRotSpeedAcceleration;
        vehicle.yRotSpeedMax = this.yRotSpeedMax;
        vehicle.zRotSpeedAcceleration = this.zRotSpeedAcceleration;
        vehicle.zRotSpeedMax = this.zRotSpeedMax;
        vehicle.maxAirSpeed = this.maxAirSpeed;
        vehicle.fpvFlight = AcroFlight.of(this.acro);
        vehicle.multirotor = MultirotorFlight.of(this.multirotor);
        vehicle.fastRoping = this.fastRoping;
        vehicle.fastRopingDoorId = this.fastRopingDoorId;
        vehicle.landingGearPartId = this.landingGearPartId;
    }

}
