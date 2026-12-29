package dev.rendercore.mixin;

import dev.rendercore.engine.WorldRenderScaler;
import dev.rendercore.client.RenderCoreClientEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Wraps only the world-render portion; GUI/HUD composition continues at native size. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void rendercore$beginWorldPass(CallbackInfo callbackInfo) {
        WorldRenderScaler.beginWorldPass();
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void rendercore$bindWorldTargetBeforeHand(Camera camera, float tickDelta, Matrix4f matrix,
                                                       CallbackInfo callbackInfo) {
        WorldRenderScaler.bindWorldTargetForHand();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void rendercore$endWorldPass(CallbackInfo callbackInfo) {
        WorldRenderScaler.endWorldPass();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void rendercore$releaseWorldTarget(CallbackInfo callbackInfo) {
        RenderCoreClientEvents.close();
        WorldRenderScaler.close();
    }
}
