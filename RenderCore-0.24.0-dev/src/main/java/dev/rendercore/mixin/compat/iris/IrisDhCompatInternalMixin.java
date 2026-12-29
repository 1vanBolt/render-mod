package dev.rendercore.mixin.compat.iris;

import dev.rendercore.compat.iris.IrisDepthAttachmentCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.compat.dh.DHCompatInternal", remap = false)
public abstract class IrisDhCompatInternalMixin {
    @Shadow
    private int storedDepthTex;

    @Inject(method = "reconnectDHTextures", at = @At("HEAD"), require = 0, remap = false)
    private void rendercore$restoreDhDepthAfterIrisReattach(int depthTextureId, CallbackInfo callbackInfo) {
        if (IrisDepthAttachmentCompat.beforeDhReconnect()) {
            // Iris' RenderTargets reattachment loop also touches DH-owned
            // framebuffers. Make Iris' existing DH reconnect path rebind the
            // current DH texture even when its GL texture ID did not change.
            storedDepthTex = -1;
        }
    }

    @Inject(method = "reconnectDHTextures", at = @At("RETURN"), require = 0, remap = false)
    private void rendercore$confirmDhDepthRestored(int depthTextureId, CallbackInfo callbackInfo) {
        IrisDepthAttachmentCompat.afterDhReconnect();
    }
}