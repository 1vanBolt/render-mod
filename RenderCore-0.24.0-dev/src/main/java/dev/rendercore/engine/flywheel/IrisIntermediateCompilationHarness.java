package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.rendercore.logging.RenderCoreLog;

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
    private final CompilationHarness<K> fallbackHarness;
    // Keep the invalidator strongly reachable here; the lifecycle registry holds
    // only a weak reference so discarded PipelineCompilers are not retained.
    @SuppressWarnings("unused")
    private final Runnable cacheInvalidator;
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
        this.fallbackHarness = null;
        this.cacheInvalidator = this::invalidate;
        FlywheelIrisBridgeLifecycle.registerProgramInvalidator(cacheInvalidator);
    }

    /**
     * Creates an Iris intermediate harness with the original Flywheel harness as
     * a fail-safe. Any unsupported or unavailable Iris program is compiled by
     * the original harness instead of becoming a no-op draw.
     */
    public IrisIntermediateCompilationHarness(
            String marker,
            ShaderSources sources,
            CompilationHarness.KeyCompiler<K> compiler,
            Function<? super K, IrisIntermediateProgramLinker.ShaderInstanceFactory> factoryProvider,
            CompilationHarness<K> fallbackHarness) {
        super(marker, sources, compiler);
        this.sources = Objects.requireNonNull(sources, "sources");
        this.compiler = Objects.requireNonNull(compiler, "compiler");
        this.factoryProvider = Objects.requireNonNull(factoryProvider, "factoryProvider");
        this.fallbackHarness = Objects.requireNonNull(fallbackHarness, "fallbackHarness");
        this.cacheInvalidator = this::invalidate;
        FlywheelIrisBridgeLifecycle.registerProgramInvalidator(cacheInvalidator);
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
        this.fallbackHarness = null;
        this.cacheInvalidator = this::invalidate;
        FlywheelIrisBridgeLifecycle.registerProgramInvalidator(cacheInvalidator);
    }


    /** Source-free variant used by smoke tests with a stock fallback compiler. */
    IrisIntermediateCompilationHarness(
            String marker,
            CompilationHarness.KeyCompiler<K> compiler,
            Function<? super K, IrisIntermediateProgramLinker.ShaderInstanceFactory> factoryProvider,
            CompilationHarness<K> fallbackHarness) {
        super(marker, null, compiler);
        this.sources = null;
        this.compiler = Objects.requireNonNull(compiler, "compiler");
        this.factoryProvider = Objects.requireNonNull(factoryProvider, "factoryProvider");
        this.fallbackHarness = Objects.requireNonNull(fallbackHarness, "fallbackHarness");
        this.cacheInvalidator = this::invalidate;
        FlywheelIrisBridgeLifecycle.registerProgramInvalidator(cacheInvalidator);
    }

    @Override
    public synchronized GlProgram get(K key) {
        Objects.requireNonNull(key, "key");
        GlProgram cached = programs.get(key);
        if (cached != null) return cached;

        try {
            IrisIntermediateProgramLinker.ShaderInstanceFactory factory =
                    Objects.requireNonNull(factoryProvider.apply(key), "factoryProvider returned null");
            IrisIntermediateProgramLinker linker = new IrisIntermediateProgramLinker(factory);
            GlProgram compiled = Objects.requireNonNull(
                    compiler.compile(key, sources, shaderCache, linker), "compiler returned null");
            if (compiled == IrisUnavailableGlProgram.INSTANCE) {
                return fallbackOrThrow(key, null);
            }
            programs.put(key, compiled);
            return compiled;
        } catch (LinkageError | RuntimeException failure) {
            return fallbackOrThrow(key, failure);
        }
    }


    private GlProgram fallbackOrThrow(K key, Throwable failure) {
        if (fallbackHarness == null && failure == null) {
            return IrisUnavailableGlProgram.INSTANCE;
        }
        if (fallbackHarness == null) {
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof LinkageError linkage) throw linkage;
            throw new IllegalStateException("Iris program unavailable without a stock fallback");
        }
        if (failure != null) {
            RenderCoreLog.warn("Iris intermediate Flywheel program failed; using stock Flywheel harness: "
                    + failure.getClass().getSimpleName() + ": " + failure.getMessage());
        }
        return fallbackHarness.get(key);
    }

    /**
     * Flywheel calls this as a cache clear when new material fog/cutout sources
     * are discovered. The owning PipelineCompiler remains live and may call
     * get() again, so delete must not permanently close this harness.
     */
    @Override
    public synchronized void delete() {
        clearCachedPrograms();
        super.delete();
        if (fallbackHarness != null) {
            fallbackHarness.delete();
        }
    }

    /** Clears this harness' Iris-owned caches while preserving future get() calls. */
    public synchronized void invalidate() {
        clearCachedPrograms();
    }

    private void clearCachedPrograms() {
        programs.values().forEach(GlObject::delete);
        programs.clear();
        shaderCache.delete();
    }
}
