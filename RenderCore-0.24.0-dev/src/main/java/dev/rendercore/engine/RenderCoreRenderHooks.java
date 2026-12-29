package dev.rendercore.engine;

import dev.rendercore.logging.RenderCoreLog;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe registration and render-thread dispatch for optional render hooks.
 *
 * Registration may happen during mod initialization. Dispatch is synchronous and
 * snapshots the current registrations. A hook that throws is disabled for the rest
 * of the process; its failure never aborts Minecraft's render pass.
 */
public final class RenderCoreRenderHooks {
    private static final CopyOnWriteArrayList<Entry> HOOKS = new CopyOnWriteArrayList<>();
    private static final ConcurrentHashMap<String, Entry> IDS = new ConcurrentHashMap<>();

    private RenderCoreRenderHooks() { }

    public static Registration register(String id, RenderCoreRenderHook hook) {
        String normalized = normalizeId(id);
        Objects.requireNonNull(hook, "hook");
        Entry entry = new Entry(normalized, hook);
        if (IDS.putIfAbsent(normalized, entry) != null) {
            throw new IllegalStateException("RenderCore render hook '" + normalized + "' is already registered");
        }
        HOOKS.add(entry);
        RenderCoreLog.info("Render hook registered | id=" + normalized);
        return new Registration(entry);
    }

    public static int registeredCount() {
        return HOOKS.size();
    }

    public static void dispatch(RenderCoreRenderPhase phase, RenderCoreRenderContext context) {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(context, "context");
        for (Entry entry : HOOKS) {
            if (!entry.enabled) continue;
            try {
                entry.hook.onRenderPhase(phase, context);
            } catch (Throwable failure) {
                // Do not turn fatal VM conditions or an explicit thread stop into
                // an apparently recoverable adapter failure.
                if (failure instanceof VirtualMachineError fatal) throw fatal;
                if (failure instanceof ThreadDeath death) throw death;

                entry.enabled = false;
                HOOKS.remove(entry);
                // Conditional removal prevents a stale registration handle from
                // unregistering a newer hook that reused the same ID.
                IDS.remove(entry.id, entry);
                RenderCoreLog.error("Render hook disabled after failure | id=" + entry.id
                        + " | phase=" + phase, failure);
            }
        }
    }

    private static String normalizeId(String id) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Render hook ID must not be blank");
        String normalized = id.trim().toLowerCase(java.util.Locale.ROOT);
        if (!normalized.matches("[a-z0-9][a-z0-9._-]{0,95}")) {
            throw new IllegalArgumentException("Invalid RenderCore render hook ID: " + id);
        }
        return normalized;
    }

    private static final class Entry {
        private final String id;
        private final RenderCoreRenderHook hook;
        private volatile boolean enabled = true;

        private Entry(String id, RenderCoreRenderHook hook) {
            this.id = id;
            this.hook = hook;
        }
    }

    public static final class Registration implements AutoCloseable {
        private final Entry entry;
        private volatile boolean closed;

        private Registration(Entry entry) { this.entry = entry; }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            entry.enabled = false;
            HOOKS.remove(entry);
            IDS.remove(entry.id, entry);
        }
    }
}
