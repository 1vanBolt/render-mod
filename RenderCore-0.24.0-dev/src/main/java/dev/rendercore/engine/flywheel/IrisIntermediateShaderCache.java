package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.Compilation;
import dev.engine_room.flywheel.backend.compile.core.ShaderCache;
import dev.engine_room.flywheel.backend.gl.shader.GlShader;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.function.Consumer;

/**
 * Flywheel ShaderCache variant that assembles source but does not compile GL
 * shader objects. Iris compiles the final paired program after vertex adaptation.
 */
public final class IrisIntermediateShaderCache extends ShaderCache {
    private final Map<Key, IrisIntermediateGlShader> cache = new HashMap<>();

    @Override
    public GlShader compile(GlslVersion version, ShaderType type, String name,
                            Consumer<Compilation> callback, List<SourceComponent> components) {
        Key key = new Key(version, type, name);
        IrisIntermediateGlShader cached = cache.get(key);
        if (cached != null) return cached;

        IrisIntermediateCompilation compilation = new IrisIntermediateCompilation();
        compilation.version(version);
        compilation.define(type.define);
        callback.accept(compilation);
        expand(components, compilation::appendComponent);

        IrisIntermediateGlShader shader = (IrisIntermediateGlShader) compilation.compile(type, name).unwrap();
        cache.put(key, shader);
        return shader;
    }

    @Override
    public void delete() {
        cache.values().forEach(GlShader::delete);
        cache.clear();
    }

    private static void expand(List<SourceComponent> roots, Consumer<SourceComponent> out) {
        LinkedHashSet<SourceComponent> included = new LinkedHashSet<>();
        for (SourceComponent component : roots) {
            collect(included, component);
            included.add(component);
        }
        included.forEach(out);
    }

    private static void collect(LinkedHashSet<SourceComponent> included, SourceComponent component) {
        for (SourceComponent child : component.included()) {
            collect(included, child);
            included.add(child);
        }
    }

    private record Key(GlslVersion version, ShaderType type, String name) {
    }
}
