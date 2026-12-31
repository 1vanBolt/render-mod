package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tracks Iris pipeline replacement so cached Flywheel programs cannot outlive their shaderpack. */
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
public abstract class IrisRenderingPipelineLifecycleMixin {
    @Inject(method = "<init>(Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;)V",
            at = @At("TAIL"), remap = false)
    private void rendercore$afterPipelineCreated(ProgramSet programSet, CallbackInfo ci) {
        FlywheelIrisBridgeLifecycle.onIrisPipelineCreated();
    }

    @Inject(method = "destroy()V", at = @At("HEAD"), remap = false)
    private void rendercore$beforePipelineDestroyed(CallbackInfo ci) {
        FlywheelIrisBridgeLifecycle.onIrisPipelineInvalidated();
    }
}
