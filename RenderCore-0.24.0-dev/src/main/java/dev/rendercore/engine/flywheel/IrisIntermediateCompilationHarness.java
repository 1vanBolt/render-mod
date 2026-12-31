package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Drop-in CompilationHarness subtype using source-only shader compilation and
 * an Iris-owned program linker. Extending Flywheel's concrete harness allows a
 * PipelineCompiler to retain its existing field and call sites unchanged.
 */
public final class IrisIntermediateCompilationHarness<K> extends CompilationHarness<K> {
    private final ShaderSources sources;
    private final CompilationHarness.KeyCompiler<K> compiler;
    private final Function<? super K, IrisIntermediateProgramLinker.ShaderInstanceFactory> factoryProvider;
    private final IrisIntermediateShaderCache shaderCache = new IrisIntermediateShaderCache();
    private final Map<K, GlProgram> programs = new HashMap<>();

    public IrisIntermediateCompilationHarness(
            String marker,
            ShaderSources sources,
            CompilationHarness.KeyCompiler<K> compiler,
            Function<? super K, IrisIntermediateProgramLinker.ShaderInstanceFactory> factoryProvider) {
        super(marker, sources, compiler);
        this.sources = Objects.requireNonNull(sources, "sources");
        this.compiler = Objects.requireNonNull(compiler, "compiler");
        this.factoryProvider = Objects.requireNonNull(factoryProvider, "factoryProvider");
    }

    /**
     * Package-private source-free constructor for cache-lifecycle smoke tests whose
     * KeyCompiler deliberately does not read shader resources.
     */
    IrisIntermediateCompilationHarness(
            String marker,
            CompilationHarness.KeyCompiler<K> compiler,
            Function<? super K, IrisIntermediateProgramLinker.ShaderInstanceFactory> factoryProvider) {
        super(marker, null, compiler);
        this.sources = null;
        this.compiler = Objects.requireNonNull(compiler, "compiler");
        this.factoryProvider = Objects.requireNonNull(factoryProvider, "factoryProvider");
    }

    @Override
    public GlProgram get(K key) {
        Objects.requireNonNull(key, "key");
        GlProgram cached = programs.get(key);
        if (cached != null) return cached;

        IrisIntermediateProgramLinker.ShaderInstanceFactory factory =
                Objects.requireNonNull(factoryProvider.apply(key), "factoryProvider returned null");
        IrisIntermediateProgramLinker linker = new IrisIntermediateProgramLinker(factory);
        GlProgram compiled = Objects.requireNonNull(
                compiler.compile(key, sources, shaderCache, linker), "compiler returned null");
        programs.put(key, compiled);
        return compiled;
    }

    /**
     * Flywheel calls this as a cache clear when new material fog/cutout sources
     * are discovered. The owning PipelineCompiler remains live and may call
     * get() again, so delete must not permanently close this harness.
     */
    @Override
    public void delete() {
        clearCachedPrograms();
        super.delete();
    }

    /** Clears this harness' Iris-owned caches while preserving future get() calls. */
    public void invalidate() {
        clearCachedPrograms();
    }

    private void clearCachedPrograms() {
        programs.values().forEach(GlObject::delete);
        programs.clear();
        shaderCache.delete();
    }
}
