package dev.rendercore.engine.flywheel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Render-thread-confined cache for Iris-aware Flywheel shader programs.
 *
 * <p>Entries are discarded after either Flywheel's source reload or compiler
 * invalidation. The cache deliberately knows nothing about GL or Iris internals;
 * its disposer must release program resources on the render thread.</p>
 */
public final class FlywheelIrisProgramCache<K, V> implements AutoCloseable {
    private final Map<K, V> entries = new HashMap<>();
    private final Consumer<? super V> disposer;
    private final Runnable unregisterInvalidator;
    private long observedReloadGeneration;
    private long observedInvalidationGeneration;
    private boolean closed;

    public FlywheelIrisProgramCache(Consumer<? super V> disposer) {
        this.disposer = Objects.requireNonNull(disposer, "disposer");
        FlywheelIrisBridgeLifecycle.Snapshot snapshot = FlywheelIrisBridgeLifecycle.snapshot();
        observedReloadGeneration = snapshot.programReloadGeneration();
        observedInvalidationGeneration = snapshot.compilerInvalidationGeneration();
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
        clearEntries();
        updateObservedGenerations();
    }

    private void synchronizeGenerations() {
        FlywheelIrisBridgeLifecycle.Snapshot snapshot = FlywheelIrisBridgeLifecycle.snapshot();
        if (snapshot.programReloadGeneration() == observedReloadGeneration
                && snapshot.compilerInvalidationGeneration() == observedInvalidationGeneration) {
            return;
        }
        clearEntries();
        observedReloadGeneration = snapshot.programReloadGeneration();
        observedInvalidationGeneration = snapshot.compilerInvalidationGeneration();
    }

    private void invalidateFromLifecycle() {
        if (closed) return;
        clearEntries();
        updateObservedGenerations();
    }

    private void updateObservedGenerations() {
        FlywheelIrisBridgeLifecycle.Snapshot snapshot = FlywheelIrisBridgeLifecycle.snapshot();
        observedReloadGeneration = snapshot.programReloadGeneration();
        observedInvalidationGeneration = snapshot.compilerInvalidationGeneration();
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

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        unregisterInvalidator.run();
        clearEntries();
    }
}
