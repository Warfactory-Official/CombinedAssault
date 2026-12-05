package com.wf.combinedassault.vehicle.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.crew.CrewRole;
import com.wf.combinedassault.vehicle.crew.CrewRules;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ClientVehicleCommand(int vehicleEntityId, VehicleCommand command) implements CustomPacketPayload {

    public static final StreamCodec<FriendlyByteBuf, ClientVehicleCommand> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> {
                buf.writeInt(msg.vehicleEntityId);
                VehicleCommand.write(buf, msg.command);
            },
            buf -> new ClientVehicleCommand(buf.readInt(), VehicleCommand.read(buf)));
    public static final CustomPacketPayload.Type<ClientVehicleCommand> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(CombinedAssault.MOD_ID, "vehicle_command"));

    public static void send(AbstractVehicle vehicle, VehicleCommand command) {
        PacketDistributor.sendToServer(new ClientVehicleCommand(vehicle.getId(), command));
    }

    public static void handle(ClientVehicleCommand message, IPayloadContext ctx) {
        Player player = ctx.player();
        if (!(player.level().getEntity(message.vehicleEntityId) instanceof AbstractVehicle vehicle) || !vehicle.aboard(player)) {
            return;
        }
        if (message.command.driverOnly() && !CrewRules.has(vehicle, player, CrewRole.DRIVER)) {
            player.displayClientMessage(Component.translatable("tips.crew.driver_only"), true);
            return;
        }
        vehicle.onCommand(message.command, player);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
