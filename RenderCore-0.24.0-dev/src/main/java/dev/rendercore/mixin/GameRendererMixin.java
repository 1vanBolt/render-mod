package dev.rendercore.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.rendercore.engine.WorldRenderScaler;
import dev.rendercore.client.RenderCoreClientEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Wraps only the world-render portion; GUI/HUD composition continues at native size. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /**
     * Wrap the complete method rather than injecting at RETURN: the finally block
     * restores RenderCore's temporary main-target swap even when a renderer throws.
     * This also runs after nested TAIL injections (including Iris finalization).
     */
    @WrapMethod(method = "renderLevel")
    private void rendercore$wrapWorldPass(DeltaTracker deltaTracker, Operation<Void> original) {
        boolean completed = false;
        try {
            WorldRenderScaler.beginWorldPass();
            original.call(deltaTracker);
            completed = true;
        } finally {
            if (completed) {
                WorldRenderScaler.endWorldPass();
            } else {
                WorldRenderScaler.abortWorldPass();
            }
        }
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void rendercore$bindWorldTargetBeforeHand(Camera camera, float tickDelta, Matrix4f matrix,
                                                       CallbackInfo callbackInfo) {
        WorldRenderScaler.bindWorldTargetForHand();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void rendercore$releaseWorldTarget(CallbackInfo callbackInfo) {
        RenderCoreClientEvents.close();
        WorldRenderScaler.close();
    }
}
