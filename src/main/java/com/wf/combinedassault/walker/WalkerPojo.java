package com.wf.combinedassault.walker;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.data.BaseVehicleDataPojo;

public class WalkerPojo extends BaseVehicleDataPojo {

    @SerializedName("attributes")
    public Attributes attributes;

    public static class Attributes {
        @SerializedName("acceleration")
        public float acceleration;
        @SerializedName("brake_acceleration")
        public float brakeAcceleration;
        @SerializedName("max_speed_forward")
        public float maxSpeedForward;
        @SerializedName("max_speed_backward")
        public float maxSpeedBackward;
        @SerializedName("turn_acceleration")
        public float turnAcceleration;
        @SerializedName("max_turn")
        public float maxTurn;
        @SerializedName("trot_speed")
        public double trotSpeed;
        @SerializedName("stride")
        public double stride;
        @SerializedName("extent")
        public double extent;
        @SerializedName("climb")
        public double climb;
        @SerializedName("clearance")
        public double clearance;
        @SerializedName("foot_radius")
        public double footRadius;
        @SerializedName("min_step_ticks")
        public double minStepTicks;
        @SerializedName("max_step_ticks")
        public double maxStepTicks;
        /** Highest and lowest the body goes from its standing height, blocks. */
        @SerializedName("raise")
        public double raise;
        @SerializedName("crouch")
        public double crouch;
        @SerializedName("park")
        public double park;
        /** How much lower it goes on a steep slope. */
        @SerializedName("stoop")
        public double stoop;
        /** Highest a foot tucks up from standing; 0: {@link #park}. */
        @SerializedName("tuck")
        public double tuck;
        /** Share of the ground's slope the body takes; the legs level the rest. */
        @SerializedName("body_slope")
        public double bodySlope = 0.75;
    }
}
