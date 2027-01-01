package com.wf.combinedassault.rail.car;

import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.data.BaseVehicleDataPojo;

public class RailCarDataPojo extends BaseVehicleDataPojo {

    @SerializedName("attributes")
    public Attributes attributes;

    public static class Attributes {

        /** {@code rails} | {@code monorail}. */
        @SerializedName("track")
        public String track = "rails";

        /** Over the couplers, m. */
        @SerializedName("length")
        public double length;

        /** Bogie centres from the middle, m; null => a share of the length. */
        @SerializedName("bogies")
        public Double bogies;

        /** Runs on this many side by side, {@code rails} only, 1..16. */
        @SerializedName("tracks")
        public int tracks = 1;

        /** Empty car, above the rails, m; hanging: below the running surface. */
        @SerializedName("com_height")
        public double comHeight;

        /** N. */
        @SerializedName("brake_force")
        public double brakeForce;

        /** N; 0 => no locomotive. */
        @SerializedName("start_traction")
        public double startTraction;

        /** kW at the wheels. */
        @SerializedName("engine_power")
        public double enginePower;

        /** Raises its own steam: energy = pressure in bar, fuel in {@code storage}, water in {@code cargo_tank}. */
        @SerializedName("steam")
        public boolean steam;

        /** Builds track from its rear end. */
        @SerializedName("drill")
        public boolean drill;

        /** Construction drones aboard; 0 => none. */
        @SerializedName("drones")
        public int drones;

        /** Takes power from track with this supply; null => none. */
        @SerializedName("collector")
        public String collector;

        /** Under an overhead wire weapons rise no further, degrees; null => they clear it anyway. */
        @SerializedName("wire_elevation")
        public Float wireElevation;

        /** Sound spec; null => none. */
        @SerializedName("horn")
        public JsonElement horn;

        /** Where a filling station's hose couples, vehicle frame. */
        @SerializedName("fluid_ports")
        public double[][] fluidPorts = {};

        /** Between the roof rails a charging station's arm lands on, vehicle frame. */
        @SerializedName("charge_contact")
        public double[] chargeContact;

        /** Hinge of a boom that raises what is mounted at {@code rocket}, vehicle frame; null => none. */
        @SerializedName("boom_hinge")
        public double[] boomHinge;

        /** Blocks/tick. */
        @SerializedName("max_speed")
        public double maxSpeed;
    }
}
