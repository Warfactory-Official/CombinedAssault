package com.wf.combinedassault.weapon.part.data;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.part.data.PartUnitPojo;
import com.wf.combinedassault.weapon.pojo.MissileSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class MissileHolderUnitPojo extends PartUnitPojo {

    /** Absent: every size class. Empty: none (holder never loads). */
    @SerializedName("accepts")
    public List<MissileSize> accepts = null;

    /** 0: = station sockets. Slots past the last station: internal (no station). */
    @SerializedName("capacity")
    public int capacity = 0;

    /** WFLib pod items it seats (item, {@code #tag}, list); set => rounds go into the pod's tubes, not stations. */
    @SerializedName("pods")
    @Nullable
    public Ingredient pods = null;

    /** Pod seated, empty, at spawn. */
    @SerializedName("default_pod")
    @Nullable
    public ResourceLocation defaultPod = null;

    /** Holders sharing this one's room: loads only while they are empty. */
    @SerializedName("excludes")
    public List<String> excludes = List.of();

    /** Refuses a WFLib round longer than the station instead of drawing it shrunk. */
    @SerializedName("true_size")
    public boolean trueSize = false;

    /** Slot i: model nodes hidden while it holds a round. */
    @SerializedName("hide_loaded")
    public List<List<String>> hideLoaded = List.of();

    /** Ticks to swap an empty pod for a loaded one from the stores. */
    @SerializedName("pod_swap_time")
    public int podSwapTime = 600;

}
