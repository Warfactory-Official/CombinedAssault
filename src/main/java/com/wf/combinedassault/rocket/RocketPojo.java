package com.wf.combinedassault.rocket;

import com.wf.combinedassault.aircraft.pojo.Exhaust;
import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.data.BaseVehicleDataPojo;

import java.util.List;

/** Dry mass = {@code physics_info.mass}; joints to the parts it holds = {@code mount_points}. */
public class RocketPojo extends BaseVehicleDataPojo {

    @SerializedName("attributes")
    public Attributes attributes;

    public static class Attributes {
        /** kg, full. */
        @SerializedName("fuel")
        public double fuel;
        @SerializedName("length")
        public double length;
        @SerializedName("radius")
        public double radius;
        /** N. */
        @SerializedName("thrust")
        public double thrust;
        /** kg/s at full throttle. */
        @SerializedName("burn_rate")
        public double burnRate;
        /** Degrees the engine swings either way. */
        @SerializedName("gimbal")
        public double gimbal;
        /** m^2 x coefficient, nose first. */
        @SerializedName("drag_area")
        public double dragArea;
        /** Press of the staging control that lights the engine; 0 = never. */
        @SerializedName("ignite")
        public int ignite;
        /** Press that shuts it down. */
        @SerializedName("cutoff")
        public int cutoff = Integer.MAX_VALUE;
        /** Press that lets go of the part holding this one; 0 = never. */
        @SerializedName("separate")
        public int separate;
        /** N s between the two. */
        @SerializedName("separation_impulse")
        public double separationImpulse;
        /** Seats are inside the hull, flown from there. */
        @SerializedName("crewed")
        public boolean crewed;
        /** Nozzles; looks only. */
        @SerializedName("exhausts")
        public List<Exhaust> exhausts = List.of();
    }
}
