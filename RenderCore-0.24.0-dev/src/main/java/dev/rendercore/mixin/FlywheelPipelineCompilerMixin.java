package dev.rendercore.mixin;

import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.compile.core.Compile;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import dev.rendercore.engine.flywheel.FlywheelIrisVertexSourcePipeline;
import dev.rendercore.engine.flywheel.FlywheelInstancingKeyPolicy;
import dev.rendercore.engine.flywheel.IrisIntermediateCompilationHarness;
import dev.rendercore.engine.flywheel.IrisIntermediateProgramLinker;
import dev.rendercore.engine.flywheel.IrisIntermediateShaderInstanceFactory;
import dev.rendercore.engine.flywheel.IrisProgramSourceResolver;

import java.util.Locale;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Optional Flywheel hooks. Only instancing is routed through the key-aware Iris
 * adapter; unsupported programs are compiled by the original Flywheel harness.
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
                FlywheelPipelineCompilerMixin::rendercore$factoryForKey,
                stock);
    }

    private static IrisIntermediateProgramLinker.ShaderInstanceFactory rendercore$factoryForKey(
            PipelineProgramKey key) {
        try {
            FlywheelInstancingKeyPolicy.Decision decision =
                    FlywheelInstancingKeyPolicy.inspect(key, false);
            if (!decision.accepted()) {
                return ignored -> Optional.empty();
            }

            Optional<IrisProgramSourceResolver.ResolvedProgram> resolved =
                    IrisProgramSourceResolver.resolve(decision.role(), false);
            if (resolved.isEmpty()) {
                return ignored -> Optional.empty();
            }

            String name = "rendercore_flywheel_instancing_"
                    + decision.role().name().toLowerCase(Locale.ROOT);
            return IrisIntermediateShaderInstanceFactory.forResolvedProgram(
                    resolved.get(), name,
                    new FlywheelIrisVertexSourcePipeline.Options(false, false));
        } catch (LinkageError | RuntimeException unavailable) {
            return ignored -> Optional.empty();
        }
    }

    @Inject(method = "deleteAll()V", at = @At("TAIL"), remap = false)
    private static void rendercore$afterPipelineCompilerInvalidation(CallbackInfo ci) {
        FlywheelIrisBridgeLifecycle.onCompilerInvalidated();
    }
}
