package dev.rendercore.engine.flywheel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Render-thread-confined cache for Iris-aware Flywheel shader programs.
 *
 * <p>Entries are discarded after Flywheel source reload, compiler invalidation,
 * or Iris pipeline replacement. Lifecycle callbacks only mark the cache stale;
 * the disposer runs on the thread that next accesses or closes the cache and must
 * be the render thread. Iris owns every ShaderInstance returned by its pipeline:
 * a disposer for this cache must release only RenderCore/Flywheel wrapper state
 * and must never close or GL-delete the underlying Iris ShaderInstance.</p>
 */
public final class FlywheelIrisProgramCache<K, V> implements AutoCloseable {
    private final Map<K, V> entries = new HashMap<>();
    private final Consumer<? super V> disposer;
    private final Runnable unregisterInvalidator;
    private long observedReloadGeneration;
    private long observedInvalidationGeneration;
    private long observedIrisPipelineGeneration;
    private final AtomicBoolean generationDirty = new AtomicBoolean();
    private volatile boolean closed;

    public FlywheelIrisProgramCache(Consumer<? super V> disposer) {
        this.disposer = Objects.requireNonNull(disposer, "disposer");
        // Do not pass ShaderInstance::close or GlProgram::delete here. Iris tracks
        // created shaders in IrisRenderingPipeline.loadedShaders and destroys them
        // when that particular pipeline is torn down.
        FlywheelIrisBridgeLifecycle.Snapshot snapshot = FlywheelIrisBridgeLifecycle.snapshot();
        observedReloadGeneration = snapshot.programReloadGeneration();
        observedInvalidationGeneration = snapshot.compilerInvalidationGeneration();
        observedIrisPipelineGeneration = snapshot.irisPipelineGeneration();
        unregisterInvalidator = FlywheelIrisBridgeLifecycle.registerProgramInvalidator(this::invalidateFromLifecycle);
    }

    public V get(K key, Supplier<? extends V> compiler) {
        ensureOpen();
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(compiler, "compiler");
        synchronizeGenerations();

        V cached = entries.get(key);
        if (cached != null) return cached;

        V compiled = Objects.requireNonNull(compiler.get(), "compiler returned null");
        entries.put(key, compiled);
        return compiled;
    }

    public int size() {
        ensureOpen();
        synchronizeGenerations();
        return entries.size();
    }

    /** Immediately releases all currently cached program resources. */
    public void invalidate() {
        ensureOpen();
        generationDirty.set(true);
        synchronizeGenerations();
    }

    private void synchronizeGenerations() {
        boolean dirty = generationDirty.getAndSet(false);
        FlywheelIrisBridgeLifecycle.Snapshot snapshot = FlywheelIrisBridgeLifecycle.snapshot();
        if (!dirty && snapshot.programReloadGeneration() == observedReloadGeneration
                && snapshot.compilerInvalidationGeneration() == observedInvalidationGeneration
                && snapshot.irisPipelineGeneration() == observedIrisPipelineGeneration) {
            return;
        }
        clearEntries();
        observedReloadGeneration = snapshot.programReloadGeneration();
        observedInvalidationGeneration = snapshot.compilerInvalidationGeneration();
        observedIrisPipelineGeneration = snapshot.irisPipelineGeneration();
    }

    private void invalidateFromLifecycle() {
        // Resource reload callbacks are not guaranteed to be on the GL thread.
        // Mark stale here; actual GL resource disposal happens on the next cache
        // access or explicit close from the render thread.
        if (!closed) generationDirty.set(true);
    }

    private void clearEntries() {
        ArrayList<V> oldEntries = new ArrayList<>(entries.values());
        entries.clear();

        RuntimeException firstFailure = null;
        for (V value : oldEntries) {
            try {
                disposer.accept(value);
            } catch (RuntimeException failure) {
                if (firstFailure == null) {
                    firstFailure = failure;
                } else {
                    firstFailure.addSuppressed(failure);
                }
            }
        }
        if (firstFailure != null) throw firstFailure;
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Flywheel Iris program cache is closed");
    }

    /** Must be called on the render thread so the disposer can safely release GL objects. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        unregisterInvalidator.run();
        clearEntries();
    }
}
