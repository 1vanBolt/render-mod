package dev.rendercore.temporal;

import dev.rendercore.engine.GlResourceCleanup;

import dev.rendercore.engine.GlStateRestore;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.rendercore.RenderCore;
import dev.rendercore.engine.GpuPassTimer;
import dev.rendercore.logging.RenderCoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashSet;
import java.util.Set;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Experimental quarter-resolution, camera-seeded image-space optical flow.
 * It estimates total previous-frame displacement from color matching and is
 * confidence gated before it is allowed to override camera reprojection.
 * This is not a substitute for engine-authored per-object motion vectors.
 */
public final class OpticalFlowPass {
    private static final int BLOCK_SCALE = 4;
    private static final String VERTEX_SHADER = """
            #version 330 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;
    private static final Set<String> LOGGED_SIGNATURES = new HashSet<>();

    private static int program;
    private static int vertexArray;
    private static int sampler;
    private static int texture;
    private static int framebuffer;
    private static int width;
    private static int height;
    private static int sourceWidth;
    private static int sourceHeight;
    private static boolean initialized;
    private static boolean failed;
    private static String lastStatus = "disabled";

    private OpticalFlowPass() { }

    public static boolean render(int currentColorTexture, int previousColorTexture, int cameraMotionTexture,
                                 int inputWidth, int inputHeight) {
        if (failed) return reject("optical-flow shader failed; camera vectors remain active");
        if (currentColorTexture <= 0 || previousColorTexture <= 0 || cameraMotionTexture <= 0
                || inputWidth <= 0 || inputHeight <= 0) {
            return reject("optical-flow inputs unavailable");
        }
        if (currentColorTexture == previousColorTexture || currentColorTexture == texture
                || previousColorTexture == texture || cameraMotionTexture == texture) {
            return reject("optical-flow feedback hazard");
        }

        RenderSystem.assertOnRenderThread();
        TemporalGlErrors.logAndClearPending("optical-flow pass");
        try {
            initialize();
            TemporalGlErrors.check("optical-flow shader initialization");
            int nextWidth = Math.max(1, (inputWidth + BLOCK_SCALE - 1) / BLOCK_SCALE);
            int nextHeight = Math.max(1, (inputHeight + BLOCK_SCALE - 1) / BLOCK_SCALE);
            if (!allocate(nextWidth, nextHeight, inputWidth, inputHeight)) {
                failed = true;
                closeGlResources();
                return reject("optical-flow target allocation failed; camera vectors remain active");
            }

            try (GlState ignored = new GlState()) {
                disableConflictingState();
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
                glDrawBuffer(GL_COLOR_ATTACHMENT0);
                glViewport(0, 0, width, height);
                glBindVertexArray(vertexArray);
                glUseProgram(program);

                bindTexture(0, currentColorTexture);
                bindTexture(1, previousColorTexture);
                bindTexture(2, cameraMotionTexture);
                uniform1i("CurrentColor", 0);
                uniform1i("PreviousColor", 1);
                uniform1i("CameraMotionVectors", 2);
                uniform1i("BlockScale", BLOCK_SCALE);
                TemporalGlErrors.check("optical-flow setup");

                boolean timed = GpuPassTimer.begin(GpuPassTimer.Pass.OPTICAL_FLOW);
                try {
                    glDrawArrays(GL_TRIANGLES, 0, 3);
                } finally {
                    if (timed) GpuPassTimer.end();
                }
                TemporalGlErrors.check("optical-flow draw/timer end");
            }
            TemporalGlErrors.check("optical-flow state restore");

            lastStatus = "active " + width + "x" + height + " quarter-res";
            String signature = inputWidth + "x" + inputHeight + "->" + width + "x" + height;
            if (LOGGED_SIGNATURES.add(signature)) {
                RenderCoreLog.info("Experimental optical-flow field active | input=" + inputWidth + "x" + inputHeight
                        + " | flow=" + width + "x" + height + " | block-scale=" + BLOCK_SCALE
                        + " | forward-search=+/-8px seeded by camera reprojection | patch=5-point cross"
                        + " | reverse-check=3x3 local round-trip | confidence=forward-match*reverse-consistency"
                        + " | source=image-space color matching | object-vectors=estimated-not-native");
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            failed = true;
            lastStatus = "failed";
            RenderCore.LOGGER.error("RenderCore optical-flow pass failed; continuing with camera vectors.", exception);
            RenderCoreLog.error("Optical-flow pass failed; camera-only temporal reprojection remains available.", exception);
            try {
                closeGlResources();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            return false;
        }
    }

    private static boolean allocate(int nextWidth, int nextHeight, int nextSourceWidth, int nextSourceHeight) {
        if (framebuffer != 0 && texture != 0 && width == nextWidth && height == nextHeight
                && sourceWidth == nextSourceWidth && sourceHeight == nextSourceHeight) return true;
        destroyTarget();

        int oldDrawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int oldActiveTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        int[] oldTexture = {0};
        boolean[] textureBindingCaptured = {false};
        try {
            // Snapshot unit 0 transactionally; a failed query must not leak the active unit.
            glActiveTexture(GL_TEXTURE0);
            oldTexture[0] = glGetInteger(GL_TEXTURE_BINDING_2D);
            textureBindingCaptured[0] = true;
        } finally {
            glActiveTexture(oldActiveTexture);
        }
        try {
            glActiveTexture(GL_TEXTURE0);
            texture = glGenTextures();
            framebuffer = glGenFramebuffers();
            if (texture == 0 || framebuffer == 0) throw new IllegalStateException("Could not allocate optical-flow texture/FBO");

            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, nextWidth, nextHeight, 0,
                    GL_RGBA, GL_HALF_FLOAT, (ByteBuffer) null);

            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Optical-flow framebuffer incomplete: 0x" + Integer.toHexString(status));
            }
            TemporalGlErrors.check("optical-flow target allocation");
            width = nextWidth;
            height = nextHeight;
            sourceWidth = nextSourceWidth;
            sourceHeight = nextSourceHeight;
            RenderCoreLog.info("Optical-flow target allocated | size=" + width + "x" + height
                    + " | source=" + sourceWidth + "x" + sourceHeight + " | format=RGBA16F");
            return true;
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Optical-flow target allocation failed.", exception);
            destroyTarget();
            return false;
        } finally {
            GlStateRestore restore = new GlStateRestore();
            if (textureBindingCaptured[0]) {
                restore.attempt(() -> {
                    glActiveTexture(GL_TEXTURE0);
                    glBindTexture(GL_TEXTURE_2D, oldTexture[0]);
                });
            }
            restore.attempt(() -> glActiveTexture(oldActiveTexture));
            restore.attempt(() -> glBindFramebuffer(GL_DRAW_FRAMEBUFFER, oldDrawFramebuffer));
            restore.attempt(() -> TemporalGlErrors.check("optical-flow target state restore"));
            restore.finish();
        }
    }

    private static void initialize() throws IOException {
        if (initialized) return;
        vertexArray = glGenVertexArrays();
        sampler = glGenSamplers();
        if (vertexArray == 0 || sampler == 0) throw new IllegalStateException("Could not allocate optical-flow GL objects");
        glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        program = createProgram("shaders/upscale/optical_flow_blockmatch.fsh", "experimental optical flow");
        initialized = true;
        RenderCoreLog.info("Optical-flow shader initialized | GL=" + glGetString(GL_VERSION)
                + " | renderer=" + glGetString(GL_RENDERER));
    }

    private static void bindTexture(int unit, int textureId) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, textureId);
        glBindSampler(unit, sampler);
    }

    private static void uniform1i(String name, int value) {
        int location = glGetUniformLocation(program, name);
        if (location >= 0) glUniform1i(location, value);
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
        StringBuilder source = new StringBuilder(8_000);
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

    private static boolean reject(String reason) {
        if (!reason.equals(lastStatus)) {
            lastStatus = reason;
            RenderCoreLog.info("Optical-flow fallback | " + reason);
        }
        return false;
    }

    public static int textureId() { return texture; }
    public static boolean isReady() { return texture > 0 && !failed; }
    public static boolean isFailed() { return failed; }
    public static String statusLine() {
        if (failed) return "optical-flow=failed";
        if (texture == 0) return "optical-flow=warming";
        return "optical-flow=active(" + width + "x" + height + ")";
    }

    public static void close() {
        RenderSystem.assertOnRenderThread();
        try {
            closeGlResources();
        } finally {
            failed = false;
            lastStatus = "disabled";
            LOGGED_SIGNATURES.clear();
        }
    }

    private static void closeGlResources() {
        int oldFramebuffer = framebuffer;
        int oldTexture = texture;
        int oldProgram = program;
        int oldVertexArray = vertexArray;
        int oldSampler = sampler;
        framebuffer = texture = program = vertexArray = sampler = 0;
        width = height = sourceWidth = sourceHeight = 0;
        initialized = false;

        GlResourceCleanup cleanup = new GlResourceCleanup();
        if (oldFramebuffer != 0) cleanup.attempt(() -> glDeleteFramebuffers(oldFramebuffer));
        if (oldTexture != 0) cleanup.attempt(() -> glDeleteTextures(oldTexture));
        if (oldProgram != 0) cleanup.attempt(() -> glDeleteProgram(oldProgram));
        if (oldVertexArray != 0) cleanup.attempt(() -> glDeleteVertexArrays(oldVertexArray));
        if (oldSampler != 0) cleanup.attempt(() -> glDeleteSamplers(oldSampler));
        cleanup.finish();
    }

    private static void destroyTarget() {
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        if (texture != 0) glDeleteTextures(texture);
        framebuffer = texture = 0;
        width = height = sourceWidth = sourceHeight = 0;
    }

    private static final class GlState implements AutoCloseable {
        private static final int[] TEXTURE_UNITS = {GL_TEXTURE0, GL_TEXTURE1, GL_TEXTURE2};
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
        // Draw-buffer selection is framebuffer state; restore the game's selection
        // after returning from the private optical-flow target.
        private final int previousDrawBuffer = glGetInteger(GL_DRAW_BUFFER);
        private final int previousActiveTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final boolean previousDepthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int[] previousViewport = new int[4];
        private final boolean[] previousColorMask = new boolean[4];
        private final int[] previousTextures = new int[TEXTURE_UNITS.length];
        private final int[] previousSamplers = new int[TEXTURE_UNITS.length];

        private GlState() {
            try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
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

        @Override
        public void close() {
            GlStateRestore restore = new GlStateRestore();
            restore.attempt(() -> glUseProgram(previousProgram));
            restore.attempt(() -> glBindVertexArray(previousVertexArray));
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
