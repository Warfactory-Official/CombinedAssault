package com.wf.combinedassault.mixin.replay;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.wf.combinedassault.replay.ReplayHost;
import com.wf.combinedassault.replay.ReplaySpawnData;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** The replay server re-sends its own entities: they need the recorded spawn data before viewers track them. */
@Mixin(targets = "com.moulberry.flashback.playback.ReplayServer", remap = false)
abstract class FlashbackReplayServerMixin implements ReplayHost {

    @WrapOperation(method = "handleGamePacket", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/moulberry/flashback/playback/ReplayGamePacketHandler;flushPendingEntities()V"))
    private void combinedassault$spawnData(@Coerce Object handler, Operation<Void> flush, @Local Packet<?> packet) {
        ((ReplaySpawnData) handler).combinedassault$spawnData(packet);
        flush.call(handler);
    }
}
