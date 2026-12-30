package dev.rendercore.mixin;

import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.minecraft.client.renderer.ShaderInstance;
import com.mojang.blaze3d.vertex.VertexFormat;

import java.io.IOException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Narrow accessor used by the optional Flywheel/Iris shader source adapter. */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public interface IrisRenderingPipelineAccessorMixin {
    @Accessor("resolver")
    ProgramFallbackResolver rendercore$getProgramResolver();

    @Invoker("createShader")
    ShaderInstance rendercore$createShader(String name, ProgramSource source, ProgramId programId,
                                           AlphaTest fallbackAlpha, VertexFormat vertexFormat, FogMode fogMode,
                                           boolean isIntensity, boolean isFullbright, boolean isGlint,
                                           boolean isText, boolean isIE) throws IOException;

    @Invoker("createShadowShader")
    ShaderInstance rendercore$createShadowShader(String name, ProgramSource source, ProgramId programId,
                                                 AlphaTest fallbackAlpha, VertexFormat vertexFormat,
                                                 boolean isIntensity, boolean isFullbright,
                                                 boolean isText, boolean isIE) throws IOException;
}
