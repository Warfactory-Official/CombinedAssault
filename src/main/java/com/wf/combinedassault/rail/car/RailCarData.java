package com.wf.combinedassault.rail.car;

import java.util.Arrays;
import com.wf.combinedassault.rail.RailContent;
import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.audio.api.SoundSpec;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public class RailCarData extends BaseVehicleData<RailCar> {

    private static final double GAUGE = 1.435;
    /** Side pull that tears a hanging car off its girder, g. */
    private static final double HANGS_ON = 0.5;

    private CarSpec spec;
    private TrackKind kind;
    private Supply collector;
    private boolean steam;
    private boolean drill;
    private int drones;
    private float wireElevation;
    private double[][] fluidPorts;
    private double @Nullable [] chargeContact;
    @Nullable
    private SoundSpec horn;
    private double @Nullable [] boomHinge;

    public void build(RailCarDataPojo pojo) {
        super.build(pojo);
        RailCarDataPojo.Attributes a = pojo.attributes;
        double mass = getPhysicsInfo().mass;
        collector = a.collector == null ? null : Supply.valueOf(a.collector.toUpperCase(Locale.ROOT));
        steam = a.steam;
        kind = TrackKind.valueOf(a.track.toUpperCase(Locale.ROOT));
        drill = a.drill;
        drones = a.drones;
        wireElevation = a.wireElevation == null ? 90 : a.wireElevation;
        fluidPorts = a.fluidPorts;
        chargeContact = a.chargeContact;
        boomHinge = a.boomHinge;
        horn = a.horn == null ? null : SoundSpec.fromJson(a.horn);
        spec = new CarSpec(a.length, mass, a.comHeight, kind == TrackKind.RAILS ? GAUGE + (a.tracks - 1) * CarSpec.SPACING : a.comHeight * 2 * HANGS_ON, a.brakeForce, a.startTraction, a.enginePower * 1000,
                a.maxSpeed * 20, a.startTraction > 0 ? mass : 0,
                a.bogies != null ? a.bogies : a.length * kind.bogies, a.tracks);
    }

    public CarSpec spec() {
        return spec;
    }

    @Override
    public AbstractVehicle fromCustom(Level level) {
        return new RailCar(RailContent.RAIL_CAR.get(), level);
    }

    /** A car set down by hand goes on the track it is set down on. */
    @Override
    public AbstractVehicle construct(Level level, Vec3 position, float xRot, float yRot) {
        AbstractVehicle vehicle = super.construct(level, position, xRot, yRot);
        ((RailCar) vehicle).seekTrack();
        return vehicle;
    }

    @Override
    public void inject(RailCar car) {
        car.spec = spec;
        car.kind = kind;
        car.collector = collector;
        car.drill = drill;
        car.flat = getInteractions().stream().anyMatch(i -> i.actions().stream().anyMatch(StrapAction.class::isInstance));
        car.drones = drones;
        car.wireElevation = wireElevation;
        car.horn = horn;
        car.fluidPorts = Arrays.stream(fluidPorts).map(at -> new Vec3(at[0], at[1], at[2])).toList();
        car.chargeContact = chargeContact == null ? null : new Vec3(chargeContact[0], chargeContact[1], chargeContact[2]);
        car.boiler = steam ? new Boiler() : null;
        car.erector = boomHinge == null ? null : new Erector(car, new Vec3(boomHinge[0], boomHinge[1], boomHinge[2]));
    }
}
