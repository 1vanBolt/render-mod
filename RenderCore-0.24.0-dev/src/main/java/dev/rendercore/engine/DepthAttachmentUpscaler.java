package dev.rendercore.engine;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.rendercore.RenderCore;
import dev.rendercore.logging.RenderCoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.system.MemoryStack;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Resamples the scaled world depth attachment into the native-resolution output.
 *
 * <p>OpenGL depth/stencil framebuffer blits require equal source and destination
 * rectangle dimensions. Color can be linearly blitted across resolutions, but
 * depth cannot. This pass performs a nearest source-texel depth resolve by
 * writing gl_FragDepth into the native output depth attachment.</p>
 *
 * <p>Stencil is intentionally not resampled here. OpenGL 3.3 has no portable
 * fragment-shader output for arbitrary stencil values; callers must keep that
 * limitation explicit rather than issuing an invalid scaled stencil blit.</p>
 */
public final class DepthAttachmentUpscaler {
    private static final String VERTEX_SHADER = """
            #version 330 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    private static int program;
    private static int vertexArray;
    private static int sampler;
    private static boolean initialized;
    private static boolean failed;

    private DepthAttachmentUpscaler() {
    }

    /**
     * Copies depth from a lower-resolution world target into a native target.
     * Returns false if the pass cannot be initialized or safely executed.
     */
    public static boolean copyScaledDepth(RenderTarget source, RenderTarget output) {
        if (source == null || output == null || source.width <= 0 || source.height <= 0
                || output.width <= 0 || output.height <= 0
                || source.getDepthTextureId() <= 0 || output.getDepthTextureId() <= 0
                || source.getDepthTextureId() == output.getDepthTextureId() || failed) {
            return false;
        }
        RenderSystem.assertOnRenderThread();

        try (GlState ignored = new GlState()) {
            initialize();
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, output.frameBufferId);
            int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Native depth output framebuffer is incomplete: 0x"
                        + Integer.toHexString(status));
            }

            disableConflictingState();
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_ALWAYS);
            org.lwjgl.opengl.GL11.glDepthRange(0.0, 1.0);
            glDepthMask(true);
            glColorMask(false, false, false, false);
            glViewport(0, 0, output.width, output.height);

            glBindVertexArray(vertexArray);
            glUseProgram(program);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, source.getDepthTextureId());
            glBindSampler(0, sampler);
            glUniform1i(glGetUniformLocation(program, "SourceDepth"), 0);
            glUniform2i(glGetUniformLocation(program, "SourceSize"), source.width, source.height);
            glUniform2i(glGetUniformLocation(program, "OutputSize"), output.width, output.height);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            return true;
        } catch (IOException | RuntimeException exception) {
            failed = true;
            // Cleanup is best-effort here: a deletion failure must not replace the
            // original render failure or prevent the caller from falling back safely.
            try {
                closeGlResources();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            RenderCore.LOGGER.error("Scaled depth resolve failed; native output depth remains unavailable.", exception);
            RenderCoreLog.error("Scaled depth resolve failed; depth-dependent later passes may be degraded.", exception);
            return false;
        }
    }

    private static void initialize() throws IOException {
        if (initialized) return;
        vertexArray = glGenVertexArrays();
        sampler = glGenSamplers();
        if (vertexArray == 0 || sampler == 0) {
            throw new IllegalStateException("Could not allocate scaled-depth resolve VAO/sampler");
        }
        glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_COMPARE_MODE, GL_NONE);

        String fragmentSource = readShader();
        int vertex = compileShader(GL_VERTEX_SHADER, VERTEX_SHADER, "scaled-depth vertex");
        int fragment = 0;
        int linked = glCreateProgram();
        if (linked == 0) {
            glDeleteShader(vertex);
            throw new IllegalStateException("Scaled-depth program allocation returned id 0");
        }
        try {
            fragment = compileShader(GL_FRAGMENT_SHADER, fragmentSource, "scaled-depth fragment");
            glAttachShader(linked, vertex);
            glAttachShader(linked, fragment);
            glLinkProgram(linked);
            if (glGetProgrami(linked, GL_LINK_STATUS) == GL_FALSE) {
                throw new IllegalStateException("Scaled-depth program link failed: " + glGetProgramInfoLog(linked));
            }
            program = linked;
            initialized = true;
        } catch (RuntimeException exception) {
            glDeleteProgram(linked);
            throw exception;
        } finally {
            glDeleteShader(vertex);
            if (fragment != 0) glDeleteShader(fragment);
        }
        RenderCoreLog.info("Scaled depth resolve initialized | GL=" + glGetString(GL_VERSION)
                + " | renderer=" + glGetString(GL_RENDERER));
    }

    private static int compileShader(int type, String source, String label) {
        int shader = glCreateShader(type);
        if (shader == 0) throw new IllegalStateException(label + " allocation returned id 0");
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String log = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(label + " compilation failed: " + log);
        }
        return shader;
    }

    private static String readShader() throws IOException {
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath(RenderCore.MOD_ID, "shaders/upscale/depth_resolve.fsh");
        var resource = Minecraft.getInstance().getResourceManager().getResourceOrThrow(location);
        StringBuilder source = new StringBuilder(2048);
        try (BufferedReader reader = resource.openAsReader()) {
            for (String line; (line = reader.readLine()) != null; ) source.append(line).append('\n');
        }
        return source.toString();
    }

    private static void disableConflictingState() {
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glDisable(GL_RASTERIZER_DISCARD);
        glDisable(GL_POLYGON_OFFSET_FILL);
        // Multisample coverage can suppress fragments even when depth testing is forced to ALWAYS.
        // The resolve must write every destination pixel.
        glDisable(GL_SAMPLE_ALPHA_TO_COVERAGE);
        glDisable(GL_SAMPLE_COVERAGE);
        glDisable(GL_SAMPLE_MASK);
    }

    public static void close() {
        if (program == 0 && vertexArray == 0 && sampler == 0) {
            initialized = false;
            failed = false;
            return;
        }
        RenderSystem.assertOnRenderThread();
        try {
            closeGlResources();
        } finally {
            initialized = false;
            failed = false;
        }
    }

    private static void closeGlResources() {
        int oldProgram = program;
        int oldVertexArray = vertexArray;
        int oldSampler = sampler;
        program = vertexArray = sampler = 0;
        initialized = false;

        GlResourceCleanup cleanup = new GlResourceCleanup();
        if (oldProgram != 0) cleanup.attempt(() -> glDeleteProgram(oldProgram));
        if (oldVertexArray != 0) cleanup.attempt(() -> glDeleteVertexArrays(oldVertexArray));
        if (oldSampler != 0) cleanup.attempt(() -> glDeleteSamplers(oldSampler));
        cleanup.finish();
    }

    private static final class GlState implements AutoCloseable {
        private static final int[] CAPABILITIES = {
                GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST,
                GL_STENCIL_TEST, GL_FRAMEBUFFER_SRGB, GL_RASTERIZER_DISCARD, GL_POLYGON_OFFSET_FILL,
                GL_SAMPLE_ALPHA_TO_COVERAGE, GL_SAMPLE_COVERAGE, GL_SAMPLE_MASK
        };

        private final boolean[] enabled = new boolean[CAPABILITIES.length];
        private final int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        private final int previousVertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int previousDrawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        private final int previousActiveTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int previousTexture0;
        private final int previousSampler0;
        private final int previousDepthFunction = glGetInteger(GL_DEPTH_FUNC);
        private final double[] previousDepthRange = new double[2];
        private final boolean previousDepthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int[] previousViewport = new int[4];
        private final boolean[] previousColorMask = new boolean[4];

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
                    var depthRange = stack.mallocDouble(2);
                    org.lwjgl.opengl.GL11.glGetDoublev(GL_DEPTH_RANGE, depthRange);
                    previousDepthRange[0] = depthRange.get(0);
                    previousDepthRange[1] = depthRange.get(1);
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
            restore.attempt(() -> glDepthFunc(previousDepthFunction));
            restore.attempt(() -> org.lwjgl.opengl.GL11.glDepthRange(previousDepthRange[0], previousDepthRange[1]));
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
