package com.wf.combinedassault.rocket.desk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Keeps the last launch's report. */
public final class ControlDeskBlockEntity extends BlockEntity {

    private Component report = Component.empty();

    public ControlDeskBlockEntity(BlockPos pos, BlockState state) {
        super(DeskContent.DESK_ENTITY.get(), pos, state);
    }

    public Component report() {
        return report;
    }

    public void report(Component report) {
        this.report = report;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Report", Component.Serializer.toJson(report, registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Report")) {
            report = Component.Serializer.fromJson(tag.getString("Report"), registries);
        }
    }
}
