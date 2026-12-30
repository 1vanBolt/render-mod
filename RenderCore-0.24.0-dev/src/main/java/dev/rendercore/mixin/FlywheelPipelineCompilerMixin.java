package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional Flywheel hook; enabled only when both Flywheel and Iris are present. */
@Mixin(targets = "dev.engine_room.flywheel.backend.compile.PipelineCompiler", remap = false)
public abstract class FlywheelPipelineCompilerMixin {
    @Inject(method = "deleteAll()V", at = @At("TAIL"), remap = false)
    private static void rendercore$afterPipelineCompilerInvalidation(CallbackInfo ci) {
        FlywheelIrisBridgeLifecycle.onCompilerInvalidated();
    }
}
