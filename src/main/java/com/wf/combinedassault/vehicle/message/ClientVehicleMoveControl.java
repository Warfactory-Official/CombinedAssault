package com.wf.combinedassault.vehicle.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.control.ControlUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public class ClientVehicleMoveControl implements CustomPacketPayload {

    public static final StreamCodec<FriendlyByteBuf, ClientVehicleMoveControl> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> {
                buf.writeInt(msg.vehicleEntityId);
                msg.input.write(buf);
            },
            buf -> new ClientVehicleMoveControl(buf.readInt(), ControlUnit.read(buf)));

    public static final CustomPacketPayload.Type<ClientVehicleMoveControl> TYPE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CombinedAssault.MOD_ID, "vehicle_move_control"));

    public final int vehicleEntityId;
    public final ControlUnit input;

    /** Copies {@code input}: the packet is encoded after the caller's object may have moved on. */
    public static ClientVehicleMoveControl of(int vehicleEntityId, ControlUnit input) {
        ControlUnit sent = new ControlUnit();
        sent.copyFrom(input);
        return new ClientVehicleMoveControl(vehicleEntityId, sent);
    }

    private ClientVehicleMoveControl(int vehicleEntityId, ControlUnit input) {
        this.vehicleEntityId = vehicleEntityId;
        this.input = input;
    }

    public static void handle(ClientVehicleMoveControl message, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player().level().getEntity(message.vehicleEntityId) instanceof AbstractVehicle vehicle) {
                vehicle.operatorChannel.receive(ctx.player(), message.input);
            }
        });
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
