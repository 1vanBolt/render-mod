package dev.rendercore.temporal;

import dev.rendercore.engine.GlResourceCleanup;

import dev.rendercore.engine.GlStateRestore;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.rendercore.RenderCore;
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
 * Builds an explicit GPU motion-vector texture for static world geometry by
 * reprojecting current depth through current/previous camera matrices.
 *
 * Vector convention: RG = (previousUV - currentUV), B = expected previous depth,
 * A = validity. This is camera motion only; dynamic entities need object vectors.
 */
public final class CameraMotionVectorPass {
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
    private static boolean initialized;
    private static boolean failed;
    private static String lastStatus = "waiting for first vector pass";

    private CameraMotionVectorPass() { }

    public static boolean render(int currentDepthTexture, int inputWidth, int inputHeight,
                                  TemporalMatrixUtils.Bundle matrices) {
        if (failed) return reject("camera motion-vector shader failed");
        if (currentDepthTexture <= 0 || inputWidth <= 0 || inputHeight <= 0 || matrices == null)
            return reject("camera motion-vector inputs unavailable");
        RenderSystem.assertOnRenderThread();
        TemporalGlErrors.logAndClearPending("camera motion-vector pass");
        try {
            initialize();
            if (!allocate(inputWidth, inputHeight)) {
                failed = true;
                closeGlResources();
                return reject("camera motion-vector target allocation failed; disabled until temporal reconstruction is reset");
            }
            try (GlState ignored = new GlState()) {
                disableConflictingState();
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
                glDrawBuffer(GL_COLOR_ATTACHMENT0);
                glViewport(0, 0, width, height);
                glBindVertexArray(vertexArray);
                glUseProgram(program);
                bindDepth(currentDepthTexture);

                uniform1i("CurrentDepth", 0);
                uniformMatrix("InverseCurrentViewProjection", matrices.inverseCurrentViewProjection());
                uniformMatrix("PreviousViewProjection", matrices.previousViewProjection());
                TemporalGlErrors.check("camera motion-vector setup");
                boolean timed = GpuPassTimer.begin(GpuPassTimer.Pass.CAMERA_MOTION_VECTORS);
                try {
                    glDrawArrays(GL_TRIANGLES, 0, 3);
                } finally {
                    if (timed) GpuPassTimer.end();
                }
                TemporalGlErrors.check("camera motion-vector draw/timer end");
            }
            TemporalGlErrors.check("camera motion-vector state restore");
            lastStatus = "ready " + width + "x" + height + " camera-only";
            String signature = width + "x" + height;
            if (LOGGED_SIGNATURES.add(signature)) {
                RenderCoreLog.info("Camera motion-vector field active | input=" + signature
                        + " | format=RGBA16F | convention=previousUV-currentUV,expectedPreviousDepth,validity"
                        + " | source=camera-reprojection | dynamic-object-vectors=not-included");
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            failed = true;
            lastStatus = "camera motion-vector pass failed";
            RenderCore.LOGGER.error("RenderCore camera motion-vector pass failed.", exception);
            RenderCoreLog.error("Camera motion-vector pass failed; temporal reconstruction will use spatial fallback.", exception);
            try {
                closeGlResources();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            return false;
        }
    }

    private static boolean allocate(int nextWidth, int nextHeight) {
        if (framebuffer != 0 && texture != 0 && width == nextWidth && height == nextHeight) return true;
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
            if (texture == 0 || framebuffer == 0) throw new IllegalStateException("Could not allocate vector texture/FBO");
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, nextWidth, nextHeight, 0,
                    GL_RGBA, GL_HALF_FLOAT, (ByteBuffer) null);

            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Motion-vector framebuffer incomplete: 0x" + Integer.toHexString(status));
            }
            TemporalGlErrors.check("camera motion-vector target allocation");
            width = nextWidth;
            height = nextHeight;
            RenderCoreLog.info("Camera motion-vector target allocated | size=" + width + "x" + height
                    + " | format=RGBA16F | texture=" + texture);
            return true;
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Camera motion-vector target allocation failed.", exception);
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
            restore.attempt(() -> TemporalGlErrors.check("camera motion-vector target state restore"));
            restore.finish();
        }
    }

    private static void initialize() throws IOException {
        if (initialized) return;
        vertexArray = glGenVertexArrays();
        sampler = glGenSamplers();
        if (vertexArray == 0 || sampler == 0) throw new IllegalStateException("Could not allocate motion-vector GL objects");
        glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        program = createProgram("shaders/upscale/camera_motion_vectors.fsh", "camera motion-vector field");
        initialized = true;
        RenderCoreLog.info("Camera motion-vector shader initialized | GL=" + glGetString(GL_VERSION)
                + " | renderer=" + glGetString(GL_RENDERER));
    }

    private static void bindDepth(int depthTexture) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, depthTexture);
        glBindSampler(0, sampler);
    }

    private static void uniform1i(String name, int value) {
        int location = glGetUniformLocation(program, name);
        if (location >= 0) glUniform1i(location, value);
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
            if (glGetProgrami(linkedProgram, GL_LINK_STATUS) == GL_FALSE)
                throw new IllegalStateException(label + " program link failed: " + glGetProgramInfoLog(linkedProgram));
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
            RenderCoreLog.info("Camera motion-vector fallback | " + reason);
        }
        return false;
    }

    public static int textureId() { return texture; }

    public static String statusLine() {
        if (failed) return "vectors=failed";
        if (texture == 0) return "vectors=warming";
        return "vectors=camera-only";
    }

    public static void close() {
        RenderSystem.assertOnRenderThread();
        try {
            closeGlResources();
        } finally {
            failed = false;
            lastStatus = "waiting for first vector pass";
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
        width = height = 0;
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
        width = height = 0;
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
        // Draw-buffer selection belongs to the bound framebuffer and must not
        // leak from the private motion-vector target into Minecraft's render target.
        private final int previousDrawBuffer = glGetInteger(GL_DRAW_BUFFER);
        private final int previousActiveTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final boolean previousDepthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int[] previousViewport = new int[4];
        private final boolean[] previousColorMask = new boolean[4];
        private int previousTexture0;
        private int previousSampler0;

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
                glActiveTexture(GL_TEXTURE0);
                previousTexture0 = glGetInteger(GL_TEXTURE_BINDING_2D);
                previousSampler0 = glGetInteger(GL_SAMPLER_BINDING);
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
