package com.wf.combinedassault.mixin.vehicle;

import com.wf.combinedassault.deck.Ladders;
import com.wf.combinedassault.vehicle.entity.KnockBackModifier;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin implements KnockBackModifier {

    @Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
    private void combinedassault$climbVehicleLadder(CallbackInfoReturnable<Boolean> cir) {
        if (Ladders.climbing((LivingEntity) (Object) this)) {
            cir.setReturnValue(true);
        }
    }

    @Unique
    public double combinedassault$knockbackStrength;

    @Unique
    public void combinedassault$resetKnockBackStrength() {
        this.combinedassault$knockbackStrength = -1.0F;
    }

    @Unique
    public double combinedassault$getKnockBackStrength() {
        return this.combinedassault$knockbackStrength;
    }

    @Unique
    public void combinedassault$setKnockBackStrength(double strength) {
        this.combinedassault$knockbackStrength = strength;
    }
}