package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.IrisProgramSourceMetadataAccess;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Retains constructor metadata which Iris' ProgramSource API does not expose
 * through getters, allowing the bridge to create a derived source safely.
 */
@Mixin(value = ProgramSource.class, remap = false)
public abstract class IrisProgramSourceMetadataMixin implements IrisProgramSourceMetadataAccess {
    @Unique
    private ShaderProperties rendercore$shaderProperties;

    @Unique
    private BlendModeOverride rendercore$defaultBlendModeOverride;

    @Inject(method = "<init>(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;Lnet/irisshaders/iris/shaderpack/properties/ShaderProperties;Lnet/irisshaders/iris/gl/blending/BlendModeOverride;)V",
            at = @At("TAIL"), remap = false)
    private void rendercore$captureMetadata(String name, String vertexSource, String geometrySource,
                                            String tessControlSource, String tessEvalSource, String fragmentSource,
                                            ProgramSet parent, ShaderProperties properties,
                                            BlendModeOverride defaultBlendModeOverride, CallbackInfo ci) {
        rendercore$shaderProperties = properties;
        rendercore$defaultBlendModeOverride = defaultBlendModeOverride;
    }

    @Override
    public ShaderProperties rendercore$getShaderProperties() {
        return rendercore$shaderProperties;
    }

    @Override
    public BlendModeOverride rendercore$getDefaultBlendModeOverride() {
        return rendercore$defaultBlendModeOverride;
    }
}
