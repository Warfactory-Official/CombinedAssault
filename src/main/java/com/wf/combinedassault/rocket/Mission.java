package com.wf.combinedassault.rocket;

import com.wf.wflib.orbital.api.Satellite;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Who a rocket flies for, from the desk that took it.
 *
 * @param owner   faction; null = nobody
 * @param station {@link Satellite#station} of what it launches
 */
public record Mission(@Nullable UUID owner, long netId, @Nullable BlockPos station, @Nullable BlockPos desk) {

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        tag.putLong("Net", netId);
        if (station != null) {
            tag.putLong("Station", station.asLong());
        }
        if (desk != null) {
            tag.putLong("Desk", desk.asLong());
        }
        return tag;
    }

    static Mission load(CompoundTag tag) {
        return new Mission(tag.hasUUID("Owner") ? tag.getUUID("Owner") : null, tag.getLong("Net"),
                tag.contains("Station") ? BlockPos.of(tag.getLong("Station")) : null,
                tag.contains("Desk") ? BlockPos.of(tag.getLong("Desk")) : null);
    }
}
