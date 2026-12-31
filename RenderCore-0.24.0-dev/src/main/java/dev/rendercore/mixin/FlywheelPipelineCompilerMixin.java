package dev.rendercore.mixin;

import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.compile.core.Compile;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.rendercore.engine.flywheel.IrisIntermediateCompilationHarness;
import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Optional Flywheel hooks. The harness redirect is a no-op fallback until the
 * key-aware Iris program factory is proven by the downstream routing layer.
 */
@Mixin(targets = "dev.engine_room.flywheel.backend.compile.PipelineCompiler", remap = false)
public abstract class FlywheelPipelineCompilerMixin {
    @Redirect(
            method = "create(Ldev/engine_room/flywheel/backend/glsl/ShaderSources;"
                    + "Ldev/engine_room/flywheel/backend/compile/Pipeline;"
                    + "Ljava/util/List;Ljava/util/List;Ljava/util/Collection;)"
                    + "Ldev/engine_room/flywheel/backend/compile/PipelineCompiler;",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/engine_room/flywheel/backend/compile/core/Compile$ProgramStitcher;"
                            + "harness(Ljava/lang/String;Ldev/engine_room/flywheel/backend/glsl/ShaderSources;)"
                            + "Ldev/engine_room/flywheel/backend/compile/core/CompilationHarness;"),
            remap = false)
    private static CompilationHarness<PipelineProgramKey> rendercore$routeInstancingHarness(
            Compile.ProgramStitcher<PipelineProgramKey> stitcher,
            String marker,
            ShaderSources sources) {
        if (!"instancing".equals(marker)) {
            return stitcher.harness(marker, sources);
        }

        // Keep a fully functional stock Flywheel harness beside the optional
        // Iris harness. Until the downstream key/fragment gates accept a program,
        // the adapter returns its unavailable sentinel and this fallback is used.
        CompilationHarness<PipelineProgramKey> stock = stitcher.harness(marker, sources);
        return new IrisIntermediateCompilationHarness<>(
                marker,
                sources,
                stitcher,
                ignored -> intermediateSources -> java.util.Optional.empty(),
                stock);
    }

    @Inject(method = "deleteAll()V", at = @At("TAIL"), remap = false)
    private static void rendercore$afterPipelineCompilerInvalidation(CallbackInfo ci) {
        FlywheelIrisBridgeLifecycle.onCompilerInvalidated();
    }
}
