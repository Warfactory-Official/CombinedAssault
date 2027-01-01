package com.wf.combinedassault.satellite;

import com.google.gson.annotations.SerializedName;
import com.wf.wflib.orbital.api.SatPayloads;
import net.minecraft.resources.ResourceLocation;
import com.wf.combinedassault.vehicle.data.BaseVehicleDataPojo;

import java.util.List;

/** The hull is the bus; the named parts carry the functions. */
public class SatellitePojo extends BaseVehicleDataPojo {

    @SerializedName("attributes")
    public Attributes attributes;

    public static class Attributes {
        /** Part ids; each lost one takes its share of the solar charge rate. */
        @SerializedName("panels")
        public List<String> panels = List.of();
        /** Part id; lost => contact only near overhead. */
        @SerializedName("dish")
        public String dish;
        /** Part id; lost => no payload. */
        @SerializedName("instrument")
        public String instrument;
        /** {@code SatPayloads} id it serves as in orbit. */
        @SerializedName("payload")
        public ResourceLocation payload = SatPayloads.RECON_RADAR;
    }
}
