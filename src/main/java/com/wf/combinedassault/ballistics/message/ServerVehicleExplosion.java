package com.wf.combinedassault.ballistics.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.client.VehicleExplosionFx;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.wf.wflib.platform.ids.Ids;

public record ServerVehicleExplosion(
        int sourceEntityId,
        double x,
        double y,
        double z,
        float radius,
        boolean ammunition
) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ServerVehicleExplosion> TYPE = new CustomPacketPayload.Type<>(Ids.of(CombinedAssault.MOD_ID, "server_vehicle_explosion"));
    public static final StreamCodec<FriendlyByteBuf, ServerVehicleExplosion> STREAM_CODEC = StreamCodec.of((buf, msg) -> encode(msg, buf), ServerVehicleExplosion::decode);

    public static void encode(ServerVehicleExplosion msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.sourceEntityId);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeFloat(msg.radius);
        buf.writeBoolean(msg.ammunition);
    }

    public static ServerVehicleExplosion decode(FriendlyByteBuf buf) {
        return new ServerVehicleExplosion(
                buf.readInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat(),
                buf.readBoolean()
        );
    }

    public static void handle(ServerVehicleExplosion msg, IPayloadContext ctxSupplier) {
        ctxSupplier.enqueueWork(() -> VehicleExplosionFx.play(msg));
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

}
