package dev.rendercore.engine.flywheel;

import dev.rendercore.mixin.IrisRenderingPipelineAccessorMixin;
import dev.rendercore.logging.RenderCoreLog;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTests;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.vertices.IrisVertexFormats;
import net.minecraft.client.renderer.ShaderInstance;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Creates Iris-owned ShaderInstances for a resolved Flywheel world program.
 *
 * <p>The caller supplies the Flywheel-adapted vertex GLSL. This factory preserves
 * Iris ownership of shader compilation, framebuffer setup, uniforms, and lifecycle.</p>
 */
public final class IrisFlywheelShaderFactory {
    private static final AtomicReference<String> LAST_REPORTED_FAILURE = new AtomicReference<>();

    private IrisFlywheelShaderFactory() {
    }

    public static Optional<ShaderInstance> create(
            IrisProgramSourceResolver.ResolvedProgram resolved,
            String derivedName,
            String flywheelVertexSource) throws IOException {
        if (resolved == null) return Optional.empty();

        IrisFlywheelVertexSourcePreflight.Result preflight =
                IrisFlywheelVertexSourcePreflight.inspect(flywheelVertexSource);
        if (!preflight.accepted()) {
            warnOnce("vertex preflight rejected source: " + preflight.failure());
            return Optional.empty();
        }

        FlywheelExtendedVertexLayoutContract.Failure layoutFailure =
                IrisFlywheelExtendedVertexLayout.inspect();
        if (layoutFailure != FlywheelExtendedVertexLayoutContract.Failure.NONE) {
            warnOnce("Iris TERRAIN vertex layout mismatch: " + layoutFailure);
            return Optional.empty();
        }
        boolean embedded = !resolved.shadowPass()
                && resolved.programId() == net.irisshaders.iris.shaderpack.loading.ProgramId.Terrain;

        try {
            if (!IrisApi.getInstance().isShaderPackInUse()) return Optional.empty();
            IrisRenderingPipeline activePipeline =
                    (IrisRenderingPipeline) net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable();
            if (activePipeline != resolved.pipeline()) return Optional.empty();

            FlywheelIrisBridgeLifecycle.Snapshot current =
                    FlywheelIrisBridgeLifecycle.snapshot();
            if (current.irisPipelineGeneration() != resolved.pipelineGeneration()) {
                return Optional.empty();
            }

            Optional<ProgramSource> derived = IrisProgramSourceAdapter.withFlywheelVertexSource(
                    resolved, derivedName, flywheelVertexSource);
            if (derived.isEmpty()) return Optional.empty();

            AlphaTest fallbackAlpha = !resolved.shadowPass() && embedded
                    ? AlphaTests.ONE_TENTH_ALPHA : AlphaTest.ALWAYS;
            IrisRenderingPipelineAccessorMixin access =
                    (IrisRenderingPipelineAccessorMixin) activePipeline;

            if (resolved.shadowPass()) {
                return Optional.of(access.rendercore$createShadowShader(
                        derivedName, derived.get(), resolved.programId(), fallbackAlpha,
                        IrisVertexFormats.TERRAIN, false, false, false, false));
            }

            FogMode fogMode = embedded ? FogMode.PER_VERTEX : FogMode.OFF;
            return Optional.of(access.rendercore$createShader(
                    derivedName, derived.get(), resolved.programId(), fallbackAlpha,
                    IrisVertexFormats.TERRAIN, fogMode,
                    false, false, false, false, false));
        } catch (LinkageError | RuntimeException exception) {
            RenderCoreLog.error("FlywheelIrisShaderFactory rejected Iris shader creation", exception);
            return Optional.empty();
        }
    }

    private static void warnOnce(String message) {
        if (LAST_REPORTED_FAILURE.getAndSet(message) == null
                || !message.equals(LAST_REPORTED_FAILURE.get())) {
            RenderCoreLog.warn("FlywheelIrisShaderFactory | " + message);
        }
    }
}
