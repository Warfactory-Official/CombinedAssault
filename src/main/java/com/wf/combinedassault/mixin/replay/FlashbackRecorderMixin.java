package com.wf.combinedassault.mixin.replay;

import com.wf.combinedassault.rail.RailMessage;
import com.wf.combinedassault.rail.client.ClientRails;
import com.wf.combinedassault.rail.map.RailChange;
import com.wf.combinedassault.rail.map.RailMap;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.network.payload.AdvancedAddEntityPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.ArrayList;
import java.util.List;

/** A snapshot holds vanilla state only: adds NeoForge spawn data, and track, sent on login alone. */
@Mixin(targets = "com.moulberry.flashback.record.Recorder", remap = false)
abstract class FlashbackRecorderMixin {

    @ModifyArg(method = "writeSnapshot", index = 1, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/moulberry/flashback/io/AsyncReplaySaver;writeGamePackets(Lnet/minecraft/network/codec/StreamCodec;Ljava/util/List;)V"))
    private List<Packet<? super ClientGamePacketListener>> combinedassault$modState(List<Packet<? super ClientGamePacketListener>> packets) {
        List<Packet<? super ClientGamePacketListener>> all = new ArrayList<>(packets.size());
        for (Packet<? super ClientGamePacketListener> packet : packets) {
            all.add(packet);
            if (packet instanceof ClientboundAddEntityPacket add) {
                Entity entity = Minecraft.getInstance().level.getEntity(add.getId());
                if (entity instanceof IEntityWithComplexSpawn) {
                    all.add(new ClientboundCustomPayloadPacket(new AdvancedAddEntityPayload(entity)));
                }
            }
        }
        RailMap map = ClientRails.map();
        if (map != null) {
            all.add(new ClientboundCustomPayloadPacket(new RailMessage(RailChange.all(map))));
        }
        return all;
    }
}
