package com.wf.combinedassault.props;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.wf.wflib.platform.nbt.Nbt;

import static com.wf.combinedassault.props.FigureBoxItem.ENTITY_DATA;
import static com.wf.combinedassault.props.FigureBoxItem.ENTITY_TYPE;

public class FigureBoxBlockEntity extends BlockEntity {

    private Entity entity;
    private String entityType;
    private CompoundTag entityData;
    public boolean open;
    public float scale = 1f;
    public float xShift;
    public float yShift;
    public float zShift;
    public float xRot;
    public float yRot;
    public float zRot;

    public FigureBoxBlockEntity(BlockPos pos, BlockState state) {
        super(PropsContent.FIGURE_BOX_BLOCK_ENTITY.get(), pos, state);
    }

    public Entity getEntity() {
        return entity;
    }

    public void setEntity(Entity entity) {
        this.entity = entity;
        if (level != null) {
            if (level.isClientSide()) {
                if (entity instanceof AbstractVehicle vehicle) {
                    vehicle.initDisplayData();
                }
            } else {
                setChanged();
                level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
            }
        }
    }

    private void updateEntity() {
        if (level != null && entityType != null && entityData != null) {
            if (entity != null && entityType.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString())) {
                return;
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(CombinedAssault.resourceLocation(entityType));
            if (type != null) {
                Entity entity = type.create(level);
                entity.load(entityData);
                setEntity(entity);
                if (entity instanceof AbstractVehicle vehicle) {
                    vehicle.initData();
                }
            }
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (entity != null) {
            CompoundTag entityData = new CompoundTag();
            entity.saveWithoutId(entityData);
            tag.putString(ENTITY_TYPE, EntityType.getKey(entity.getType()).toString());
            tag.put(ENTITY_DATA, entityData);
        }
        tag.putBoolean("open", open);
        tag.putFloat("scale", scale);
        tag.putFloat("xShift", xShift);
        tag.putFloat("yShift", yShift);
        tag.putFloat("zShift", zShift);
        tag.putFloat("xRot", xRot);
        tag.putFloat("yRot", yRot);
        tag.putFloat("zRot", zRot);
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (Nbt.contains(tag, ENTITY_TYPE) && Nbt.contains(tag, ENTITY_DATA)) {
            entityType = Nbt.getString(tag, ENTITY_TYPE);
            entityData = Nbt.getCompound(tag, ENTITY_DATA);
        }
        open = Nbt.getBoolean(tag, "open");
        scale = Nbt.getFloat(tag, "scale");
        xShift = Nbt.getFloat(tag, "xShift");
        yShift = Nbt.getFloat(tag, "yShift");
        zShift = Nbt.getFloat(tag, "zShift");
        xRot = Nbt.getFloat(tag, "xRot");
        yRot = Nbt.getFloat(tag, "yRot");
        zRot = Nbt.getFloat(tag, "zRot");
        updateEntity();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        updateEntity();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        loadAdditional(tag, registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        handleUpdateTag(packet.getTag(), registries);
    }

}
