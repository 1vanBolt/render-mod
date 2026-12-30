package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.compile.core.Compile;
import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Render-thread-confined Flywheel harness using source-only shader compilation
 * and an Iris-owned program linker. It mirrors CompilationHarness' cache contract
 * while retaining explicit ownership of both caches.
 */
public final class IrisIntermediateCompilationHarness<K> implements AutoCloseable {
    private final ShaderSources sources;
    private final CompilationHarness.KeyCompiler<K> compiler;
    private final IrisIntermediateShaderCache shaderCache = new IrisIntermediateShaderCache();
    private final IrisIntermediateProgramLinker programLinker;
    private final Map<K, GlProgram> programs = new HashMap<>();
    private boolean closed;

    public IrisIntermediateCompilationHarness(
            ShaderSources sources,
            CompilationHarness.KeyCompiler<K> compiler,
            IrisIntermediateProgramLinker.ShaderInstanceFactory shaderFactory) {
        this.sources = Objects.requireNonNull(sources, "sources");
        this.compiler = Objects.requireNonNull(compiler, "compiler");
        this.programLinker = new IrisIntermediateProgramLinker(shaderFactory);
    }

    public GlProgram get(K key) {
        ensureOpen();
        return programs.computeIfAbsent(Objects.requireNonNull(key, "key"), this::compile);
    }

    private GlProgram compile(K key) {
        return compiler.compile(key, sources, shaderCache, programLinker);
    }

    public int size() {
        ensureOpen();
        return programs.size();
    }

    public void invalidate() {
        ensureOpen();
        programs.values().forEach(GlObject::delete);
        programs.clear();
        shaderCache.delete();
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Iris intermediate compilation harness is closed");
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        programs.values().forEach(GlObject::delete);
        programs.clear();
        shaderCache.delete();
    }
}
