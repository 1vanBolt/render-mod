package dev.rendercore.engine.flywheel;

import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;

/** Metadata retained from Iris' original ProgramSource constructor arguments. */
public interface IrisProgramSourceMetadataAccess {
    ShaderProperties rendercore$getShaderProperties();
    BlendModeOverride rendercore$getDefaultBlendModeOverride();
}
