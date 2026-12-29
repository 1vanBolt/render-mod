package dev.rendercore.mixin.compat.iris;

import dev.rendercore.compat.iris.IrisDepthAttachmentCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Optional bridge into Iris 1.21.1's private RenderTargets implementation.
 * The target is absent when Iris is not installed; no Iris classes are linked
 * from RenderCore's normal class path.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.targets.RenderTargets", remap = false)
public abstract class IrisRenderTargetsMixin {
    @Inject(method = "resizeIfNeeded", at = @At("HEAD"), require = 0, remap = false)
    private void rendercore$syncDepthTextureIdentity(
            int newDepthBufferVersion,
            int newDepthTextureId,
            int newWidth,
            int newHeight,
            @Coerce Object newDepthFormat,
            @Coerce Object packDirectives,
            CallbackInfoReturnable<Boolean> callbackInfo) {
        IrisDepthAttachmentCompat.onRenderTargetsResize(this,
                newDepthBufferVersion, newDepthTextureId);
    }

    @Inject(method = "resizeIfNeeded", at = @At("RETURN"), require = 0, remap = false)
    private void rendercore$confirmDepthAttachmentResize(
            int newDepthBufferVersion,
            int newDepthTextureId,
            int newWidth,
            int newHeight,
            @Coerce Object newDepthFormat,
            @Coerce Object packDirectives,
            CallbackInfoReturnable<Boolean> callbackInfo) {
        IrisDepthAttachmentCompat.afterRenderTargetsResize();
    }
}
