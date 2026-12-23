package com.wf.combinedassault.mixin.rail;

import com.wf.combinedassault.rail.client.TrackRenderer;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.irisshaders.iris.mixin.LevelRendererAccessor;

/** Level stage events do not fire in a shadow pass. */
@Mixin(value = ShadowRenderer.class, remap = false)
abstract class IrisShadowRendererMixin {

    @Inject(method = "renderShadows", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private void combinedassault$track(LevelRendererAccessor level, Camera camera, CallbackInfo ci) {
        TrackRenderer.draw(camera.getPosition(), ShadowRenderer.FRUSTUM, ShadowRenderer.MODELVIEW);
    }
}
