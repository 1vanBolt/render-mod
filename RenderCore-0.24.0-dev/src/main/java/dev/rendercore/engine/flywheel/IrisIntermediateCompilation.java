package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.Compilation;
import dev.engine_room.flywheel.backend.compile.core.ShaderResult;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;
import dev.engine_room.flywheel.backend.glsl.SourceFile;
import dev.engine_room.flywheel.lib.util.StringUtil;

/**
 * Mirrors Flywheel's source assembly while deferring actual shader compilation
 * to Iris. It preserves Flywheel's #line/file mapping so Iris diagnostics still
 * point at the original component boundaries.
 */
public final class IrisIntermediateCompilation extends Compilation {
    private final StringBuilder source = new StringBuilder();
    private int generatedLines;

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
        String componentSource = component.source();
        if (component instanceof SourceFile file) {
            int fileId = nextFileId++;
            source.append("\n#line 0 ").append(fileId).append(" // ")
                    .append(file.name()).append('\n');
        } else {
            source.append("\n#line ").append(generatedLines)
                    .append(" 0 // (generated) ").append(component.name()).append('\n');
            generatedLines += StringUtil.countLines(componentSource);
        }
        source.append(componentSource);
    }

    private int nextFileId = 1;

    @Override
    public ShaderResult compile(ShaderType shaderType, String name) {
        return ShaderResult.success(new IrisIntermediateGlShader(source.toString(), shaderType, name), "");
    }
}
