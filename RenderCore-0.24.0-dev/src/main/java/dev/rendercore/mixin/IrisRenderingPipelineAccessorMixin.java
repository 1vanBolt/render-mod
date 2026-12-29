package dev.rendercore.mixin;

import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Narrow accessor used by the optional Flywheel/Iris shader source adapter. */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public interface IrisRenderingPipelineAccessorMixin {
    @Accessor("resolver")
    ProgramFallbackResolver rendercore$getProgramResolver();
}
