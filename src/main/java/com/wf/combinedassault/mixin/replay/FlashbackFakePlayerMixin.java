package com.wf.combinedassault.mixin.replay;

import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;

/** Recorded players negotiated no mod channels: a payload to one throws, from any mod's login or tick code. */
@Mixin(targets = "com.moulberry.flashback.playback.FlashbackFakePlayerPacketListener", remap = false)
abstract class FlashbackFakePlayerMixin extends ServerGamePacketListenerImpl {

    private FlashbackFakePlayerMixin(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
        super(server, connection, player, cookie);
    }

    @Override
    public void send(Packet<?> packet, PacketSendListener listener) {
        if (!(packet instanceof ClientboundCustomPayloadPacket)) {
            super.send(packet, listener);
        }
    }
}
