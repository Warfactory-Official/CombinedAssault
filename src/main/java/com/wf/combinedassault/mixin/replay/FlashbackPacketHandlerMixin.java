package com.wf.combinedassault.mixin.replay;

import com.wf.combinedassault.replay.ReplaySpawnData;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.payload.AdvancedAddEntityPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "com.moulberry.flashback.playback.ReplayGamePacketHandler", remap = false)
abstract class FlashbackPacketHandlerMixin implements ReplaySpawnData {

    @Shadow
    private Entity getEntityOrPending(int id) {
        throw new AssertionError();
    }

    @Override
    public void combinedassault$spawnData(Packet<?> packet) {
        if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof AdvancedAddEntityPayload spawn) {
            Entity entity = getEntityOrPending(spawn.entityId());
            if (entity instanceof IEntityWithComplexSpawn complex) {
                complex.readSpawnData(new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(spawn.customPayload()),
                        entity.registryAccess(), ConnectionType.NEOFORGE));
            }
        }
    }
}
