package com.wf.combinedassault.mixin.vehicle;

import com.wf.combinedassault.vehicle.AltitudeView;
import com.wf.combinedassault.vehicle.LeadTickets;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
public abstract class ChunkMapViewMixin {

    @Inject(method = "getPlayerViewDistance", at = @At("RETURN"), cancellable = true)
    private void combinedassault$altitudeView(ServerPlayer player, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(AltitudeView.view(player, cir.getReturnValue()));
    }

    @Inject(method = "skipPlayer", at = @At("RETURN"), cancellable = true)
    private void combinedassault$ownTerrain(ServerPlayer player, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && LeadTickets.ownTerrain(player)) {
            cir.setReturnValue(true);
        }
    }
}
