package com.wf.combinedassault.vehicle.part;

import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.pack.sync.SyncDataSerializers;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.data.PartUnitData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import com.wf.wflib.platform.nbt.Nbt;

public class SwitchableUnit<T extends PartUnitData> extends PartUnit<T> {

    protected boolean on;

    public SwitchableUnit(int index, AbstractVehicle vehicle, T data) {
        super(index, vehicle, data);
        this.on = defaultOpen();
        this.getSyncData().define(SyncDataSerializers.BOOLEAN, this::setOn, this::isOn, false);
    }

    public boolean onInteract(Player player, InteractionHand hand) {
        // Doors: access nodes only.
        if (!vehicle.level().isClientSide() && hand == InteractionHand.MAIN_HAND && !AccessActions.isDoor(this)) {
            if (!on) {
                this.on = true;
                return false;
            } else {
                this.on = false;
                return !player.isShiftKeyDown();
            }
        }
        return true;
    }

    public boolean isOn() {
        return on;
    }

    public void setOn(boolean on) {
        this.on = on;
    }

    /** Its clip has run out. */
    protected boolean settled() {
        PartClipTracks tracks = vehicle.clipTracks();
        PartClipTracks.Track track = tracks == null ? null : tracks.track(getId());
        return track == null || track.progress(1) == (on ? 1 : 0);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        tag.putBoolean("on", this.on);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
        super.deserializeNBT(provider, nbt);
        this.on = Nbt.getBoolean(nbt, "on");
    }

    public boolean defaultOpen() {
        return false;
    }

}
