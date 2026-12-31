package dev.rendercore.engine;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.rendercore.RenderCore;
import dev.rendercore.config.UpscalerMode;
import dev.rendercore.config.SharpeningMode;
import dev.rendercore.logging.RenderCoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.system.MemoryStack;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.EnumSet;
import java.util.Set;

import static org.lwjgl.opengl.GL33C.*;

/**
 * OpenGL fullscreen compositor for RenderCore's spatial upscalers.
 * FSR 1 uses the EASU edge-adaptive upscaling pass and optional RCAS sharpening.
 * Future temporal/ML modes are deliberately not advertised as implemented here.
 */
public final class SpatialUpscaler {
    private static final String VERTEX_SHADER = """
            #version 330 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    private static final float FSR1_DEFAULT_RCAS_GAIN = 0.8705506f; // exp2(-0.2), AMD FSR 1 default.
    private static final Set<UpscalerMode> LOGGED_UNSUPPORTED = EnumSet.noneOf(UpscalerMode.class);
    private static final Set<String> LOGGED_ACTIVE = new java.util.HashSet<>();

    private static int vertexArray;
    private static int sampler;
    private static int intermediateFramebuffer;
    private static int intermediateTexture;
    private static int intermediateWidth = -1;
    private static int intermediateHeight = -1;
    private static int spatialProgram;
    private static int easuProgram;
    private static int rcasProgram;
    private static int casProgram;
    private static boolean initialized;
    private static boolean failed;

    private SpatialUpscaler() {
    }

    /**
     * Render a selected spatial upscaler into the already-bound native output target.
     * Returns false when vanilla's linear blit should be used instead.
     */
    public static boolean blit(RenderTarget input, RenderTarget output, UpscalerMode requestedMode,
                               SharpeningMode requestedSharpening, int sharpness, int rcasDenoise) {
        if (input == null || output == null || failed) return false;
        if (requestedMode == UpscalerMode.NATIVE) return false;

        UpscalerMode mode = requestedMode == UpscalerMode.AUTO ? UpscalerMode.FSR1_SPATIAL : requestedMode;
        int filterMode = filterMode(mode);
        boolean fsr1 = mode == UpscalerMode.FSR1_SPATIAL;
        if (filterMode < 0 && !fsr1) {
            if (LOGGED_UNSUPPORTED.add(mode)) {
                RenderCoreLog.warn("Upscaler " + mode + " is not implemented in this build; using the linear bilinear fallback.");
            }
            return false;
        }

        RenderSystem.assertOnRenderThread();
        SharpeningMode sharpening = requestedSharpening == null ? SharpeningMode.AUTO : requestedSharpening;
        if (sharpening == SharpeningMode.AUTO) {
            sharpening = fsr1 ? SharpeningMode.FSR1_RCAS : SharpeningMode.OFF;
        }
        boolean sharpen = sharpness > 0 && sharpening != SharpeningMode.OFF;
        boolean useCas = sharpen && sharpening == SharpeningMode.CAS_ADAPTIVE;
        boolean useRcas = sharpen && sharpening == SharpeningMode.FSR1_RCAS;
        String pipelineSignature = mode.name()
                + (useCas ? "+CAS" : useRcas ? "+RCAS" : "+SHARP_OFF")
                + "@" + input.width + "x" + input.height + "->" + output.width + "x" + output.height
                + (useRcas ? ":denoise=" + Math.max(0, Math.min(100, rcasDenoise)) : "")
                + (sharpen ? ":sharp=" + Math.max(0, Math.min(100, sharpness)) : "");
        GpuPassTimer.updatePipeline(pipelineSignature);
        // Preserve Minecraft's native linear blit for the plain bilinear baseline.
        if (mode == UpscalerMode.BILINEAR_SPATIAL && !sharpen) return false;
        String sharpeningName = useCas ? "CAS_ADAPTIVE" : useRcas ? "FSR1_RCAS" : "OFF";

        try (GlState ignored = new GlState()) {
            initialize();
            if (sharpen) ensureIntermediate(output.width, output.height);
            disableConflictingState();
            glBindVertexArray(vertexArray);
            glBindSampler(0, sampler);

            int firstPassTarget = sharpen ? intermediateFramebuffer : output.frameBufferId;
            if (fsr1) {
                runPass(easuProgram(), input.getColorTextureId(), firstPassTarget,
                        output.width, output.height, 0, 0.0f, 0.0f, GpuPassTimer.Pass.EASU);
            } else {
                runPass(spatialProgram(), input.getColorTextureId(), firstPassTarget,
                        output.width, output.height, filterMode, 0.0f, 0.0f, timerPass(mode));
            }

            if (useRcas) {
                // RCAS remains the native FSR1 sharpening path, but can now be A/B-tested with every spatial filter.
                float gain = FSR1_DEFAULT_RCAS_GAIN * (Math.max(0, Math.min(100, sharpness)) / 100.0f);
                float denoise = Math.max(0, Math.min(100, rcasDenoise)) / 100.0f;
                runPass(rcasProgram(), intermediateTexture, output.frameBufferId,
                        output.width, output.height, 0, gain, denoise, GpuPassTimer.Pass.RCAS);
            } else if (useCas) {
                float gain = Math.max(0, Math.min(100, sharpness)) / 100.0f;
                runPass(casProgram(), intermediateTexture, output.frameBufferId,
                        output.width, output.height, 0, gain, 0.0f, GpuPassTimer.Pass.CAS);
            }

            String key = mode.name() + "_" + sharpeningName;
            if (LOGGED_ACTIVE.add(key)) {
                RenderCoreLog.info("Spatial upscaler active | mode=" + mode
                        + " | sharpening=" + sharpeningName
                        + " | EASU=" + fsr1 + " | RCAS=" + useRcas + " | CAS=" + useCas
                        + " | sharpness=" + sharpness + "% | rcas-denoise=" + rcasDenoise + "%");
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            failed = true;
            try {
                closeGlResources();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            RenderCore.LOGGER.error("RenderCore spatial upscaler failed; using the native linear blit fallback.", exception);
            RenderCoreLog.error("Spatial upscaler failed for mode " + mode + " with sharpening " + sharpeningName
                    + "; using the native linear blit fallback.", exception);
            return false;
        }
    }

    private static GpuPassTimer.Pass timerPass(UpscalerMode mode) {
        return switch (mode) {
            case NEAREST_SPATIAL -> GpuPassTimer.Pass.NEAREST;
            case BICUBIC_SPATIAL -> GpuPassTimer.Pass.BICUBIC;
            case LANCZOS2_SPATIAL -> GpuPassTimer.Pass.LANCZOS2;
            case BILINEAR_SPATIAL -> GpuPassTimer.Pass.BILINEAR;
            default -> GpuPassTimer.Pass.BILINEAR;
        };
    }

    private static int filterMode(UpscalerMode mode) {
        return switch (mode) {
            case NEAREST_SPATIAL -> 0;
            case BICUBIC_SPATIAL -> 1;
            case LANCZOS2_SPATIAL -> 2;
            case BILINEAR_SPATIAL -> 3;
            default -> -1;
        };
    }

    private static void initialize() {
        if (initialized) return;
        vertexArray = glGenVertexArrays();
        sampler = glGenSamplers();
        if (vertexArray == 0 || sampler == 0) {
            throw new IllegalStateException("Could not allocate spatial upscaler VAO/sampler");
        }
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        initialized = true;
        RenderCoreLog.info("OpenGL spatial compositor initialized | GL=" + glGetString(GL_VERSION)
                + " | renderer=" + glGetString(GL_RENDERER));
    }

    private static int spatialProgram() throws IOException {
        if (spatialProgram == 0) {
            spatialProgram = createProgram("shaders/upscale/spatial.fsh", "spatial filter");
        }
        return spatialProgram;
    }

    private static int easuProgram() throws IOException {
        if (easuProgram == 0) {
            easuProgram = createProgram("shaders/upscale/fsr1_easu.fsh", "FSR1 EASU");
        }
        return easuProgram;
    }

    private static int rcasProgram() throws IOException {
        if (rcasProgram == 0) {
            rcasProgram = createProgram("shaders/upscale/fsr1_rcas.fsh", "FSR1 RCAS");
        }
        return rcasProgram;
    }

    private static int casProgram() throws IOException {
        if (casProgram == 0) {
            casProgram = createProgram("shaders/upscale/cas_adaptive.fsh", "AMD CAS adaptive sharpening");
        }
        return casProgram;
    }

    private static int createProgram(String resourcePath, String label) throws IOException {
        String fragmentSource = readShader(resourcePath);
        int vertex = compileShader(GL_VERTEX_SHADER, VERTEX_SHADER, label + " vertex");
        int fragment = 0;
        int program = glCreateProgram();
        if (program == 0) {
            glDeleteShader(vertex);
            throw new IllegalStateException(label + " program allocation returned id 0");
        }
        try {
            fragment = compileShader(GL_FRAGMENT_SHADER, fragmentSource, label + " fragment");
            glAttachShader(program, vertex);
            glAttachShader(program, fragment);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
                throw new IllegalStateException(label + " program link failed: " + glGetProgramInfoLog(program));
            }
            return program;
        } catch (RuntimeException exception) {
            glDeleteProgram(program);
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
        StringBuilder source = new StringBuilder(16_384);
        try (BufferedReader reader = resource.openAsReader()) {
            for (String line; (line = reader.readLine()) != null; ) {
                source.append(line).append('\n');
            }
        }
        return source.toString();
    }

    private static void ensureIntermediate(int width, int height) {
        if (intermediateTexture == 0) intermediateTexture = glGenTextures();
        if (intermediateFramebuffer == 0) intermediateFramebuffer = glGenFramebuffers();
        if (intermediateTexture == 0 || intermediateFramebuffer == 0) {
            throw new IllegalStateException("Could not allocate spatial upscaler intermediate texture/FBO");
        }
        if (width == intermediateWidth && height == intermediateHeight) return;

        glBindTexture(GL_TEXTURE_2D, intermediateTexture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, intermediateFramebuffer);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, intermediateTexture, 0);
        int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Spatial upscaler intermediate framebuffer is incomplete: 0x"
                    + Integer.toHexString(status));
        }
        intermediateWidth = width;
        intermediateHeight = height;
        RenderCoreLog.debug("Upscaler intermediate target allocated | " + width + "x" + height, true);
    }

    private static void runPass(int program, int inputTexture, int outputFramebuffer,
                                int width, int height, int filterMode, float sharpnessGain, float denoiseStrength,
                                GpuPassTimer.Pass timerPass) {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, outputFramebuffer);
        glViewport(0, 0, width, height);
        glUseProgram(program);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, inputTexture);
        glUniform1i(glGetUniformLocation(program, "InSampler"), 0);

        int screenSize = glGetUniformLocation(program, "ScreenSize");
        if (screenSize >= 0) glUniform2f(screenSize, width, height);
        int filter = glGetUniformLocation(program, "FilterMode");
        if (filter >= 0) glUniform1i(filter, filterMode);
        int gain = glGetUniformLocation(program, "SharpnessGain");
        if (gain >= 0) glUniform1f(gain, sharpnessGain);
        int denoise = glGetUniformLocation(program, "DenoiseStrength");
        if (denoise >= 0) glUniform1f(denoise, denoiseStrength);

        boolean timing = GpuPassTimer.begin(timerPass);
        try {
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } finally {
            if (timing) GpuPassTimer.end();
        }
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
        // Keep inherited sample-coverage state from masking fullscreen output pixels.
        glDisable(GL_SAMPLE_ALPHA_TO_COVERAGE);
        glDisable(GL_SAMPLE_COVERAGE);
        glDisable(GL_SAMPLE_MASK);
        glDepthMask(false);
        glColorMask(true, true, true, true);
    }

    public static void close() {
        if (vertexArray == 0 && sampler == 0 && intermediateFramebuffer == 0
                && intermediateTexture == 0 && spatialProgram == 0 && easuProgram == 0 && rcasProgram == 0 && casProgram == 0) {
            initialized = false;
            failed = false;
            LOGGED_UNSUPPORTED.clear();
            LOGGED_ACTIVE.clear();
            return;
        }
        RenderSystem.assertOnRenderThread();
        try {
            closeGlResources();
        } finally {
            initialized = false;
            failed = false;
            LOGGED_UNSUPPORTED.clear();
            LOGGED_ACTIVE.clear();
        }
    }

    private static void closeGlResources() {
        int oldSpatialProgram = spatialProgram;
        int oldEasuProgram = easuProgram;
        int oldRcasProgram = rcasProgram;
        int oldCasProgram = casProgram;
        int oldVertexArray = vertexArray;
        int oldSampler = sampler;
        int oldFramebuffer = intermediateFramebuffer;
        int oldTexture = intermediateTexture;
        spatialProgram = easuProgram = rcasProgram = casProgram = 0;
        vertexArray = sampler = intermediateFramebuffer = intermediateTexture = 0;
        intermediateWidth = intermediateHeight = -1;
        initialized = false;

        GlResourceCleanup cleanup = new GlResourceCleanup();
        if (oldSpatialProgram != 0) cleanup.attempt(() -> glDeleteProgram(oldSpatialProgram));
        if (oldEasuProgram != 0) cleanup.attempt(() -> glDeleteProgram(oldEasuProgram));
        if (oldRcasProgram != 0) cleanup.attempt(() -> glDeleteProgram(oldRcasProgram));
        if (oldCasProgram != 0) cleanup.attempt(() -> glDeleteProgram(oldCasProgram));
        if (oldVertexArray != 0) cleanup.attempt(() -> glDeleteVertexArrays(oldVertexArray));
        if (oldSampler != 0) cleanup.attempt(() -> glDeleteSamplers(oldSampler));
        if (oldFramebuffer != 0) cleanup.attempt(() -> glDeleteFramebuffers(oldFramebuffer));
        if (oldTexture != 0) cleanup.attempt(() -> glDeleteTextures(oldTexture));
        cleanup.finish();
    }

    private static final class GlState implements AutoCloseable {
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
        private final int previousActiveTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final boolean previousDepthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int[] previousViewport = new int[4];
        private final boolean[] previousColorMask = new boolean[4];
        private final int previousTexture0;
        private final int previousSampler0;

        private GlState() {
            try {
                glActiveTexture(GL_TEXTURE0);
                previousTexture0 = glGetInteger(GL_TEXTURE_BINDING_2D);
                previousSampler0 = glGetInteger(GL_SAMPLER_BINDING);
                for (int i = 0; i < CAPABILITIES.length; i++) enabled[i] = glIsEnabled(CAPABILITIES[i]);
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    IntBuffer viewport = stack.mallocInt(4);
                    glGetIntegerv(GL_VIEWPORT, viewport);
                    viewport.get(previousViewport);
                    ByteBuffer colorMask = stack.malloc(4);
                    glGetBooleanv(GL_COLOR_WRITEMASK, colorMask);
                    for (int i = 0; i < 4; i++) previousColorMask[i] = colorMask.get(i) != 0;
                }
            } finally {
                glActiveTexture(previousActiveTexture);
            }
        }

        @Override
        public void close() {
            GlStateRestore restore = new GlStateRestore();
            restore.attempt(() -> glUseProgram(previousProgram));
            restore.attempt(() -> glBindVertexArray(previousVertexArray));
            restore.attempt(() -> glBindFramebuffer(GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer));
            restore.attempt(() -> {
                glActiveTexture(GL_TEXTURE0);
                try {
                    glBindTexture(GL_TEXTURE_2D, previousTexture0);
                } finally {
                    glBindSampler(0, previousSampler0);
                }
            });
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
