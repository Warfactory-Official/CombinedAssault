package com.wf.combinedassault.radar.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.ClientTracking;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.RemoteTickEntity;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import com.wf.wflib.platform.ids.Ids;

public class ServerBroadcastEntities implements CustomPacketPayload {

    public static final StreamCodec<FriendlyByteBuf, ServerBroadcastEntities> STREAM_CODEC = StreamCodec.of((buf, msg) -> encode(msg, buf), ServerBroadcastEntities::decode);
    public static final CustomPacketPayload.Type<ServerBroadcastEntities> TYPE = new CustomPacketPayload.Type<>(Ids.of(CombinedAssault.MOD_ID, "broadcast_entities"));
    public List<BroadcastEntity> entities;

    /** @param reach share of a radar's range the target is seen at, countermeasures counted */
    public record BroadcastEntity(int entityId, ResourceLocation entityType, Vec3 entityPosition, Vec3 entityVelocity, float reach, CompoundTag data) {

        /** For a viewer whose radar keeps {@code share} of its range. */
        public BroadcastEntity reaching(float share) {
            return new BroadcastEntity(entityId, entityType, entityPosition, entityVelocity, reach * share, data);
        }
    }

    public ServerBroadcastEntities() {}

    public static void encode(ServerBroadcastEntities message, FriendlyByteBuf buf) {
        int size = message.entities.size();
        buf.writeInt(size);
        for (int index = 0; index < size; index++) {
            buf.writeInt(message.entities.get(index).entityId);
            buf.writeResourceLocation(message.entities.get(index).entityType);
            buf.writeDouble(message.entities.get(index).entityPosition.x);
            buf.writeDouble(message.entities.get(index).entityPosition.y);
            buf.writeDouble(message.entities.get(index).entityPosition.z);
            buf.writeDouble(message.entities.get(index).entityVelocity.x);
            buf.writeDouble(message.entities.get(index).entityVelocity.y);
            buf.writeDouble(message.entities.get(index).entityVelocity.z);
            buf.writeDouble(message.entities.get(index).reach);
            buf.writeNbt(message.entities.get(index).data);
        }
    }

    public static ServerBroadcastEntities decode(FriendlyByteBuf buf) {
        ServerBroadcastEntities message = new ServerBroadcastEntities();
        message.entities = new ArrayList<>();
        int size = buf.readInt();
        for (int index = 0; index < size; index++) {
            BroadcastEntity broadcastEntity = new BroadcastEntity(buf.readInt(),
                    buf.readResourceLocation(),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                    (float) buf.readDouble(),
                    buf.readNbt());
            message.entities.add(broadcastEntity);
        }
        return message;
    }

    public static void handle(ServerBroadcastEntities message, IPayloadContext ctx) {
        ctx.enqueueWork(() -> handle(message));
    }

    @OnlyIn(Dist.CLIENT)
    private static void handle(ServerBroadcastEntities message) {
        if (!LocalVehiclePlayer.instance().onVehicle()) {
            return;
        }
        WeaponUnit weaponUnit = LocalVehiclePlayer.instance().getWeaponUnit();
        if (weaponUnit == null) {
            return;
        }
        Level level = Minecraft.getInstance().level;
        for (BroadcastEntity broadcastEntity : message.entities) {
            ConcurrentHashMap<Integer, ClientTracking.ServerEntity> serverEntities = ClientTracking.get().serverEntities;
            ClientTracking.ServerEntity serverEntity = serverEntities.get(broadcastEntity.entityId);
            if (serverEntity == null) {
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(broadcastEntity.entityType);
                Entity entity = type.create(level);
                if (entity != null) {
                    entity.setId(broadcastEntity.entityId);
                    entity.xo = broadcastEntity.entityPosition.x;
                    entity.yo = broadcastEntity.entityPosition.y;
                    entity.zo = broadcastEntity.entityPosition.z;
                    entity.setPos(broadcastEntity.entityPosition);
                    entity.setDeltaMovement(broadcastEntity.entityVelocity);
                    serverEntity = new ClientTracking.ServerEntity();
                    serverEntity.entity = entity;
                    serverEntity.updateTick = LocalVehiclePlayer.instance().getPlayer().tickCount;
                    if (entity instanceof AbstractVehicle vehicle) {
                        vehicle.remote = true;
                    }
                    if (entity instanceof RemoteTickEntity remoteTickEntity) {
                        remoteTickEntity.readData(broadcastEntity.data);
                    }
                    serverEntities.put(broadcastEntity.entityId, serverEntity);
                }
            } else {
                Entity entity = serverEntity.entity;
                entity.xo = broadcastEntity.entityPosition.x;
                entity.yo = broadcastEntity.entityPosition.y;
                entity.zo = broadcastEntity.entityPosition.z;
                entity.setPos(broadcastEntity.entityPosition);
                entity.setDeltaMovement(broadcastEntity.entityVelocity);
                if (entity instanceof RemoteTickEntity remoteTickEntity) {
                    remoteTickEntity.readData(broadcastEntity.data);
                }
                serverEntity.updateTick = LocalVehiclePlayer.instance().getPlayer().tickCount;
            }
            if (serverEntity != null) {
                serverEntity.reach = broadcastEntity.reach;
            }
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

}
