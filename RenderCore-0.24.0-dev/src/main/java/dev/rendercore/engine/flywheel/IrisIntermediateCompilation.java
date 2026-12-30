package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.Compilation;
import dev.engine_room.flywheel.backend.compile.core.ShaderResult;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * Mirrors Flywheel's source assembly while deferring actual shader compilation
 * to Iris. Every source-producing method is overridden so the captured source
 * stays byte-for-byte ordered with the base Compilation builder.
 */
public final class IrisIntermediateCompilation extends Compilation {
    private final StringBuilder source = new StringBuilder();

    @Override
    public void version(GlslVersion version) {
        super.version(version);
        source.append("#version ").append(version.version).append('\n');
    }

    @Override
    public void enableExtension(String extension) {
        super.enableExtension(extension);
        source.append("#extension ").append(extension).append(" : enable\n");
    }

    @Override
    public void requireExtension(String extension) {
        super.requireExtension(extension);
        source.append("#extension ").append(extension).append(" : require\n");
    }

    @Override
    public void define(String key, String value) {
        super.define(key, value);
        source.append("#define ").append(key).append(' ').append(value).append('\n');
    }

    @Override
    public void define(String key) {
        super.define(key);
        source.append("#define ").append(key).append('\n');
    }

    @Override
    public void appendComponent(SourceComponent component) {
        super.appendComponent(component);
        source.append('\n').append("#line 0 0 // (intermediate) ")
                .append(component.name()).append('\n').append(component.source());
    }

    @Override
    public ShaderResult compile(ShaderType shaderType, String name) {
        return ShaderResult.success(new IrisIntermediateGlShader(source.toString(), shaderType, name), "");
    }
}
