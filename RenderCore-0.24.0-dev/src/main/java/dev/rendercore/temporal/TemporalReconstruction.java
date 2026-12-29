package dev.rendercore.temporal;

import dev.rendercore.engine.GlResourceCleanup;

import dev.rendercore.engine.GlStateRestore;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.rendercore.RenderCore;
import dev.rendercore.config.MotionVectorDebugMode;
import dev.rendercore.engine.GpuPassTimer;
import dev.rendercore.logging.RenderCoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.system.MemoryStack;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashSet;
import java.util.Set;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Experimental camera-only temporal reconstruction for static world geometry.
 * It reprojects previous color through current/previous view-projection matrices,
 * rejects history when previous depth disagrees, and clamps history to the current
 * 3x3 neighborhood. It is not FSR 2/3 and has no per-object motion vectors or jitter.
 */
public final class TemporalReconstruction {
    private static final String VERTEX_SHADER = """
            #version 330 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;
    private static final Set<String> LOGGED_ACTIVE = new HashSet<>();

    private static int program;
    private static int vertexArray;
    private static int colorSampler;
    private static int depthSampler;
    private static boolean initialized;
    private static boolean failed;
    private static String lastStatus = "waiting for first temporal frame";

    private TemporalReconstruction() { }

    /**
     * Writes a camera-reprojected temporal result into the already-bound native output target.
     * Returns false when required history or valid camera matrices are unavailable.
     */
    public static boolean blit(RenderTarget input, RenderTarget output,
                               TemporalFrameTracker.Snapshot snapshot,
                               int previousColorTexture, int previousDepthTexture,
                               int historyWeightPercent, int depthThresholdSetting, boolean stabilityGuardEnabled,
                               MotionVectorDebugMode motionVectorDebugMode, boolean opticalFlowEnabled) {
        if (input == null || output == null) return reject("render target unavailable");
        if (failed) return reject("temporal shader failed; spatial fallback active");
        if (snapshot == null || input.width <= 0 || input.height <= 0 || output.width <= 0 || output.height <= 0)
            return reject("waiting for valid frame metadata/targets");
        MotionVectorDebugMode requestedDebugMode = motionVectorDebugMode == null ? MotionVectorDebugMode.OFF : motionVectorDebugMode;
        boolean debugOnly = requestedDebugMode != MotionVectorDebugMode.OFF;
        boolean opticalFlowRequested = opticalFlowEnabled
                || requestedDebugMode == MotionVectorDebugMode.OPTICAL_FLOW
                || requestedDebugMode == MotionVectorDebugMode.FLOW_CONFIDENCE
                || requestedDebugMode == MotionVectorDebugMode.CONSISTENCY;
        if (input.getDepthTextureId() <= 0) return reject("current depth texture unavailable");
        if (!debugOnly && (previousColorTexture <= 0 || previousDepthTexture <= 0))
            return reject("waiting for previous color+depth history");
        if (historyWeightPercent <= 0 && !debugOnly)
            return reject("history blend is 0%; spatial fallback active");
        if (!debugOnly && !snapshot.metadataHistoryValid())
            return reject("camera history reset: " + snapshot.resetReason());
        TemporalMatrixUtils.Bundle matrices = debugOnly
                ? TemporalMatrixUtils.buildForDebug(snapshot)
                : TemporalMatrixUtils.build(snapshot);
        if (matrices == null) return reject("camera matrices unsupported or invalid; conventional OpenGL depth is required");

        RenderSystem.assertOnRenderThread();
        TemporalGlErrors.logAndClearPending("temporal reconstruction");
        int currentColor = input.getColorTextureId();
        int currentDepth = input.getDepthTextureId();
        if (currentColor <= 0 || currentDepth <= 0) return reject("current color/depth texture unavailable");
        if (currentColor == previousColorTexture || currentDepth == previousDepthTexture)
            return reject("history feedback hazard detected");
        if (!CameraMotionVectorPass.render(currentDepth, input.width, input.height, matrices))
            return reject("camera motion-vector pass unavailable; spatial fallback active");
        int motionVectorTexture = CameraMotionVectorPass.textureId();
        if (motionVectorTexture <= 0) return reject("camera motion-vector texture unavailable");

        if (!opticalFlowRequested && (OpticalFlowPass.isReady() || OpticalFlowPass.isFailed())) OpticalFlowPass.close();
        boolean opticalFlowReady = opticalFlowRequested && previousColorTexture > 0
                && OpticalFlowPass.render(currentColor, previousColorTexture, motionVectorTexture, input.width, input.height);
        int opticalFlowTexture = opticalFlowReady ? OpticalFlowPass.textureId() : motionVectorTexture;

        MotionVectorDebugMode debugMode = requestedDebugMode;
        int weight = Math.max(0, Math.min(95, historyWeightPercent));
        int thresholdSetting = Math.max(1, Math.min(50, depthThresholdSetting));
        float depthThreshold = thresholdSetting * 0.0005f;
        String signature = input.width + "x" + input.height + "->" + output.width + "x" + output.height
                + "@history=" + weight + "%:depth=" + thresholdSetting
                + ":stability-guard=" + (stabilityGuardEnabled ? "on" : "off")
                + ":optical-flow=" + (opticalFlowReady ? "on" : "off")
                + ":vectors=" + debugMode.name();
        GpuPassTimer.updatePipeline("TEMPORAL CAMERA REPROJECTION | " + signature);

        try {
            try (GlState ignored = new GlState()) {
                initialize();
                disableConflictingState();
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, output.frameBufferId);
                // RenderTarget draw-buffer selection is persistent FBO state. Preserve
                // the output FBO's own selection as well as the previously bound FBO.
                ignored.captureDrawBufferForCurrentFramebuffer();
                glDrawBuffer(GL_COLOR_ATTACHMENT0);
                int outputStatus = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
                if (outputStatus != GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("Temporal output framebuffer incomplete: 0x"
                            + Integer.toHexString(outputStatus));
                }
                glViewport(0, 0, output.width, output.height);
                glBindVertexArray(vertexArray);
                glUseProgram(program);

                bindTexture(0, currentColor, colorSampler);
                bindTexture(1, currentDepth, depthSampler);
                bindTexture(2, previousColorTexture, colorSampler);
                bindTexture(3, previousDepthTexture, depthSampler);
                bindTexture(4, motionVectorTexture, colorSampler);
                bindTexture(5, opticalFlowTexture, colorSampler);

                uniform1i("CurrentColor", 0);
                uniform1i("CurrentDepth", 1);
                uniform1i("PreviousColor", 2);
                uniform1i("PreviousDepth", 3);
                uniform1i("MotionVectors", 4);
                uniform1i("OpticalFlowVectors", 5);
                uniform1i("UseOpticalFlowVectors", opticalFlowReady ? 1 : 0);
                uniform1i("OpticalFlowBlockScale", 4);
                uniform1i("MotionVectorDebugMode", debugMode.ordinal());
                uniform2f("OutputSize", output.width, output.height);
                uniform1f("HistoryWeight", weight / 100.0f);
                uniform1f("DepthRejectThreshold", depthThreshold);
                uniform1i("StabilityGuardEnabled", stabilityGuardEnabled ? 1 : 0);
                uniform1f("MotionRejectStartPixels", 8.0f);
                uniform1f("MotionRejectEndPixels", 64.0f);
                uniform1f("ColorRejectStart", 0.08f);
                uniform1f("ColorRejectEnd", 0.35f);
                uniform1i("HistoryValid", !debugOnly && snapshot.metadataHistoryValid()
                        && previousColorTexture > 0 && previousDepthTexture > 0 ? 1 : 0);
                TemporalGlErrors.check("temporal composite setup");

                boolean timed = GpuPassTimer.begin(GpuPassTimer.Pass.TEMPORAL_RESOLVE);
                try {
                    glDrawArrays(GL_TRIANGLES, 0, 3);
                } finally {
                    if (timed) GpuPassTimer.end();
                }
                TemporalGlErrors.check("temporal fullscreen composite draw/timer end");
            }
            TemporalGlErrors.check("temporal composite state restore");

            lastStatus = "active camera reprojection";
            if (LOGGED_ACTIVE.add(signature)) {
                RenderCoreLog.info("Temporal reconstruction composited into native output target | " + signature
                        + " | camera-motion-texture=RGBA16F | optical-flow=" + (opticalFlowReady ? OpticalFlowPass.statusLine() : "off/fallback")
                        + " | debug=" + debugMode
                        + " | flow-validation=forward-backward-consistency | depth-rejection=on-for-camera-vectors | neighborhood-clamp=3x3"
                        + " | adaptive-motion-rejection=8..64px | adaptive-color-rejection=0.08..0.35luma"
                        + " | stability-guard=" + (stabilityGuardEnabled ? "on" : "off")
                        + " | jitter=off | native-object-vectors=missing | provider=RenderCore-experimental-not-FSR2/3");
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            failed = true;
            lastStatus = "temporal shader/runtime failure; spatial fallback active";
            try {
                closeGlResources();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            try {
                CameraMotionVectorPass.close();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            try {
                OpticalFlowPass.close();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            RenderCore.LOGGER.error("RenderCore temporal reconstruction failed; falling back to spatial upscaling.", exception);
            RenderCoreLog.error("Temporal reconstruction failed; spatial upscaler fallback selected.", exception);
            return false;
        }
    }

    private static boolean reject(String reason) {
        if (!reason.equals(lastStatus)) {
            lastStatus = reason;
            RenderCoreLog.info("Temporal reconstruction fallback | " + reason);
        }
        return false;
    }

    public static String statusLine() {
        String compact;
        if ("active camera reprojection".equals(lastStatus)) compact = "active";
        else if (lastStatus.startsWith("waiting for previous") || lastStatus.startsWith("waiting for valid")) compact = "warming";
        else if (lastStatus.startsWith("camera history reset")) compact = "reset";
        else if (lastStatus.startsWith("camera matrices unsupported")) compact = "matrix mismatch";
        else if (lastStatus.startsWith("history blend is 0%")) compact = "off";
        else if (lastStatus.startsWith("temporal shader/runtime failure") || lastStatus.startsWith("temporal shader failed")) compact = "failed";
        else if (lastStatus.startsWith("history feedback")) compact = "feedback hazard";
        else compact = "fallback";
        return "resolve=" + compact;
    }

    private static void initialize() throws IOException {
        if (initialized) return;
        vertexArray = glGenVertexArrays();
        colorSampler = glGenSamplers();
        depthSampler = glGenSamplers();
        if (vertexArray == 0 || colorSampler == 0 || depthSampler == 0) {
            throw new IllegalStateException("Could not allocate temporal reconstruction GL objects");
        }
        configureSampler(colorSampler, GL_LINEAR);
        configureSampler(depthSampler, GL_NEAREST);
        program = createProgram("shaders/upscale/temporal_reproject.fsh", "camera temporal reconstruction");
        initialized = true;
        RenderCoreLog.info("Temporal reconstruction shader initialized | GL=" + glGetString(GL_VERSION)
                + " | renderer=" + glGetString(GL_RENDERER));
    }

    private static void configureSampler(int sampler, int filter) {
        glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, filter);
        glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, filter);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    }

    private static void bindTexture(int unit, int texture, int sampler) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, texture);
        glBindSampler(unit, sampler);
    }

    private static void uniform1i(String name, int value) {
        int location = glGetUniformLocation(program, name);
        if (location >= 0) glUniform1i(location, value);
    }

    private static void uniform1f(String name, float value) {
        int location = glGetUniformLocation(program, name);
        if (location >= 0) glUniform1f(location, value);
    }

    private static void uniform2f(String name, float x, float y) {
        int location = glGetUniformLocation(program, name);
        if (location >= 0) glUniform2f(location, x, y);
    }

    private static void uniformMatrix(String name, float[] value) {
        int location = glGetUniformLocation(program, name);
        if (location >= 0) glUniformMatrix4fv(location, false, value);
    }

    private static int createProgram(String resourcePath, String label) throws IOException {
        String fragmentSource = readShader(resourcePath);
        int vertex = compileShader(GL_VERTEX_SHADER, VERTEX_SHADER, label + " vertex");
        int fragment = 0;
        int linkedProgram = glCreateProgram();
        if (linkedProgram == 0) {
            glDeleteShader(vertex);
            throw new IllegalStateException(label + " program allocation returned id 0");
        }
        try {
            fragment = compileShader(GL_FRAGMENT_SHADER, fragmentSource, label + " fragment");
            glAttachShader(linkedProgram, vertex);
            glAttachShader(linkedProgram, fragment);
            glLinkProgram(linkedProgram);
            if (glGetProgrami(linkedProgram, GL_LINK_STATUS) == GL_FALSE) {
                throw new IllegalStateException(label + " program link failed: " + glGetProgramInfoLog(linkedProgram));
            }
            return linkedProgram;
        } catch (RuntimeException exception) {
            glDeleteProgram(linkedProgram);
            throw exception;
        } finally {
            glDeleteShader(vertex);
            if (fragment != 0) glDeleteShader(fragment);
        }
    }

    private static int compileShader(int type, String source, String label) {
        int shader = glCreateShader(type);
        if (shader == 0) {
            throw new IllegalStateException(label + " shader allocation returned id 0");
        }
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String log = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(label + " shader compile failed: " + log);
        }
        return shader;
    }

    private static String readShader(String path) throws IOException {
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath(RenderCore.MOD_ID, path);
        var resource = Minecraft.getInstance().getResourceManager().getResourceOrThrow(location);
        StringBuilder source = new StringBuilder(12_000);
        try (BufferedReader reader = resource.openAsReader()) {
            for (String line; (line = reader.readLine()) != null; ) source.append(line).append('\n');
        }
        return source.toString();
    }

    private static void disableConflictingState() {
        glDisable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glDisable(GL_RASTERIZER_DISCARD);
        glDisable(GL_POLYGON_OFFSET_FILL);
        // Fullscreen outputs must not inherit sample masks/coverage from another pass.
        glDisable(GL_SAMPLE_ALPHA_TO_COVERAGE);
        glDisable(GL_SAMPLE_COVERAGE);
        glDisable(GL_SAMPLE_MASK);
        glDepthMask(false);
        glColorMask(true, true, true, true);
    }

    public static void close() {
        RuntimeException failure = null;
        if (program != 0 || vertexArray != 0 || colorSampler != 0 || depthSampler != 0) {
            try {
                RenderSystem.assertOnRenderThread();
                closeGlResources();
            } catch (RuntimeException exception) {
                failure = exception;
            }
        } else {
            initialized = false;
            failed = false;
            lastStatus = "waiting for first temporal frame";
        }
        try {
            CameraMotionVectorPass.close();
        } catch (RuntimeException exception) {
            if (failure == null) failure = exception;
            else if (failure != exception) failure.addSuppressed(exception);
        }
        try {
            OpticalFlowPass.close();
        } catch (RuntimeException exception) {
            if (failure == null) failure = exception;
            else if (failure != exception) failure.addSuppressed(exception);
        }
        initialized = false;
        failed = false;
        lastStatus = "waiting for first temporal frame";
        LOGGED_ACTIVE.clear();
        if (failure != null) throw failure;
    }

    private static void closeGlResources() {
        int oldProgram = program;
        int oldVertexArray = vertexArray;
        int oldColorSampler = colorSampler;
        int oldDepthSampler = depthSampler;
        program = vertexArray = colorSampler = depthSampler = 0;
        initialized = false;

        GlResourceCleanup cleanup = new GlResourceCleanup();
        if (oldProgram != 0) cleanup.attempt(() -> glDeleteProgram(oldProgram));
        if (oldVertexArray != 0) cleanup.attempt(() -> glDeleteVertexArrays(oldVertexArray));
        if (oldColorSampler != 0) cleanup.attempt(() -> glDeleteSamplers(oldColorSampler));
        if (oldDepthSampler != 0) cleanup.attempt(() -> glDeleteSamplers(oldDepthSampler));
        cleanup.finish();
    }

    private static final class GlState implements AutoCloseable {
        private static final int[] TEXTURE_UNITS = {GL_TEXTURE0, GL_TEXTURE1, GL_TEXTURE2, GL_TEXTURE3, GL_TEXTURE4, GL_TEXTURE5};
        private static final int[] CAPABILITIES = {
                GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST,
                GL_STENCIL_TEST, GL_FRAMEBUFFER_SRGB, GL_RASTERIZER_DISCARD,
                GL_POLYGON_OFFSET_FILL, GL_SAMPLE_ALPHA_TO_COVERAGE,
                GL_SAMPLE_COVERAGE, GL_SAMPLE_MASK
        };
        private final boolean[] enabled = new boolean[CAPABILITIES.length];
        private final int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        private final int previousVertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int previousDrawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        // Draw-buffer selection belongs to the framebuffer object. Preserve the
        // original binding's selection and the output FBO's selection independently.
        private final int previousDrawBuffer = glGetInteger(GL_DRAW_BUFFER);
        private int outputFramebuffer = -1;
        private int outputDrawBuffer;
        private final int previousActiveTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final boolean previousDepthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int[] previousViewport = new int[4];
        private final boolean[] previousColorMask = new boolean[4];
        private final int[] previousTextures = new int[TEXTURE_UNITS.length];
        private final int[] previousSamplers = new int[TEXTURE_UNITS.length];

        private GlState() {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer viewport = stack.mallocInt(4);
                glGetIntegerv(GL_VIEWPORT, viewport);
                viewport.get(previousViewport);
                ByteBuffer colorMask = stack.malloc(4);
                glGetBooleanv(GL_COLOR_WRITEMASK, colorMask);
                for (int i = 0; i < 4; i++) previousColorMask[i] = colorMask.get(i) != 0;
            }
            for (int i = 0; i < CAPABILITIES.length; i++) enabled[i] = glIsEnabled(CAPABILITIES[i]);
            try {
                for (int i = 0; i < TEXTURE_UNITS.length; i++) {
                    glActiveTexture(TEXTURE_UNITS[i]);
                    previousTextures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
                    previousSamplers[i] = glGetInteger(GL_SAMPLER_BINDING);
                }
            } finally {
                glActiveTexture(previousActiveTexture);
            }
        }

        private void captureDrawBufferForCurrentFramebuffer() {
            outputFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            outputDrawBuffer = glGetInteger(GL_DRAW_BUFFER);
        }

        @Override
        public void close() {
            GlStateRestore restore = new GlStateRestore();
            restore.attempt(() -> glUseProgram(previousProgram));
            restore.attempt(() -> glBindVertexArray(previousVertexArray));
            if (outputFramebuffer >= 0 && outputFramebuffer != previousDrawFramebuffer) {
                restore.attempt(() -> {
                    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, outputFramebuffer);
                    glDrawBuffer(outputDrawBuffer);
                });
            }
            restore.attempt(() -> {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
                glDrawBuffer(previousDrawBuffer);
            });
            for (int i = 0; i < TEXTURE_UNITS.length; i++) {
                final int unit = TEXTURE_UNITS[i], texture = previousTextures[i], sampler = previousSamplers[i];
                restore.attempt(() -> {
                    glActiveTexture(unit);
                    try {
                        glBindTexture(GL_TEXTURE_2D, texture);
                    } finally {
                        glBindSampler(unit - GL_TEXTURE0, sampler);
                    }
                });
            }
            restore.attempt(() -> glActiveTexture(previousActiveTexture));
            restore.attempt(() -> glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]));
            restore.attempt(() -> glDepthMask(previousDepthMask));
            restore.attempt(() -> glColorMask(previousColorMask[0], previousColorMask[1], previousColorMask[2], previousColorMask[3]));
            for (int i = 0; i < CAPABILITIES.length; i++) {
                final int capability = CAPABILITIES[i];
                final boolean wasEnabled = enabled[i];
                restore.attempt(() -> {
                    if (wasEnabled) glEnable(capability);
                    else glDisable(capability);
                });
            }
            restore.finish();
        }
    }
}
