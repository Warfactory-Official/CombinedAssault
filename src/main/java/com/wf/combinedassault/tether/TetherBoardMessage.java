package com.wf.combinedassault.tether;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rocket.RocketVehicle;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Reeled up to the hatch of {@code ship}. */
public record TetherBoardMessage(int ship) implements CustomPacketPayload {

    public static final Type<TetherBoardMessage> TYPE = new Type<>(CombinedAssault.modLocation("tether_board"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TetherBoardMessage> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, TetherBoardMessage::ship, TetherBoardMessage::new);

    @Override
    public Type<TetherBoardMessage> type() {
        return TYPE;
    }

    static void handle(TetherBoardMessage message, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player
                && player.level().getEntity(message.ship) instanceof RocketVehicle ship) {
            Tether.board(player, ship);
        }
    }
}
