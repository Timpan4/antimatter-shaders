package ee.vance.amshaders.mixin;

import ee.vance.amshaders.render.ShadowEntities;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Redirects direct {@code mc.renderBuffers().bufferSource()} calls during shadow caster rendering to the shadow pass's
 * own buffer source so pending world batches (such as {@code AFTER_SKY} hooks) are never flushed before the camera view
 * matrix is applied or dropped under {@code Draw.SHADOW}.
 */
@Mixin(RenderBuffers.class)
abstract class RenderBuffersShadersMixin {
    @Inject(method = "bufferSource", at = @At("HEAD"), cancellable = true)
    private void antimatterShaders$shadowBuffer(CallbackInfoReturnable<MultiBufferSource.BufferSource> cir) {
        MultiBufferSource.BufferSource shadow = ShadowEntities.activeBuffer();
        if (shadow != null) {
            cir.setReturnValue(shadow);
        }
    }
}
