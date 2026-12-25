package com.wf.combinedassault.props.flag.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.flag.client.FlagHand;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;
import java.util.UUID;

/** Answer to {@link ClientFlagAsk}: opens the picker. */
public record ServerFlagPicker(boolean offHand, Optional<Own> own) implements CustomPacketPayload {
    public static final Type<ServerFlagPicker> TYPE = new Type<>(Ids.of(CombinedAssault.MOD_ID, "server_flag_picker"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ServerFlagPicker> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ServerFlagPicker::offHand, ByteBufCodecs.optional(Own.STREAM_CODEC), ServerFlagPicker::own,
            ServerFlagPicker::new);

    /** The player's faction; {@code flag} "" = none chosen. */
    public record Own(UUID id, String name, String flag) {
        static final StreamCodec<RegistryFriendlyByteBuf, Own> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Own::id, ByteBufCodecs.STRING_UTF8, Own::name, ByteBufCodecs.STRING_UTF8, Own::flag,
                Own::new);
    }

    public static void handle(ServerFlagPicker message, IPayloadContext ctx) {
        FlagHand.open(message.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, message.own.orElse(null));
    }

    @Override
    public Type<ServerFlagPicker> type() {
        return TYPE;
    }
}
