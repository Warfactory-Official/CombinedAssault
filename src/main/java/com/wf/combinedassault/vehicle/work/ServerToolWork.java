package com.wf.combinedassault.vehicle.work;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.work.client.ToolWorkers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Player {@code player} started ({@code on}) or stopped timed probe action {@code action} on {@code target}. */
public record ServerToolWork(int player, int target, ResourceLocation action, int arg, boolean on) implements CustomPacketPayload {

    public static final Type<ServerToolWork> TYPE = new Type<>(CombinedAssault.modLocation("server_tool_work"));
    public static final StreamCodec<FriendlyByteBuf, ServerToolWork> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ServerToolWork::player,
            ByteBufCodecs.VAR_INT, ServerToolWork::target,
            ResourceLocation.STREAM_CODEC, ServerToolWork::action,
            ByteBufCodecs.VAR_INT, ServerToolWork::arg,
            ByteBufCodecs.BOOL, ServerToolWork::on,
            ServerToolWork::new);

    ServerToolWork ended() {
        return new ServerToolWork(player, target, action, arg, false);
    }

    public static void handle(ServerToolWork message, IPayloadContext context) {
        ToolWorkers.accept(message);
    }

    @Override
    public Type<ServerToolWork> type() {
        return TYPE;
    }
}
