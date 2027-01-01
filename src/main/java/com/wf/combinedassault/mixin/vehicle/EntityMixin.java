package com.wf.combinedassault.mixin.vehicle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Entity.class)
public abstract class EntityMixin {

    /** Loads and waits for the chunk moved into; a body aloft and its riders need none. */
    @WrapOperation(method = "setPosRaw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk combinedassault$aloftLoadsNothing(Level level, int x, int z, Operation<LevelChunk> load) {
        Entity self = (Entity) (Object) this;
        return (self instanceof AbstractVehicle ? self : self.getVehicle()) instanceof AbstractVehicle body && body.isAlwaysTicking()
                ? null : load.call(level, x, z);
    }
}
