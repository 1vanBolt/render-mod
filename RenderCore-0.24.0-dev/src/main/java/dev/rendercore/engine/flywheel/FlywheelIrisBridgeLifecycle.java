package dev.rendercore.engine.flywheel;

import dev.rendercore.logging.RenderCoreLog;

import java.lang.reflect.Method;
import java.security.CodeSource;
import java.lang.ref.WeakReference;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lifecycle boundary between Flywheel shader reloads and the future
 * Iris-aware program compiler. This class observes lifecycle only: it does not
 * register a Flywheel backend, compile shaders, or change OpenGL state.
 */
public final class FlywheelIrisBridgeLifecycle {
    private static final String FLYWHEEL_PROGRAMS =
            "dev.engine_room.flywheel.backend.compile.FlwPrograms";
    private static final String IRIS_API = "net.irisshaders.iris.api.v0.IrisApi";

    private static final CopyOnWriteArrayList<Runnable> programInvalidators = new CopyOnWriteArrayList<>();
    private static final AtomicLong programReloadGeneration = new AtomicLong();
    private static final AtomicLong compilerInvalidationGeneration = new AtomicLong();
    private static final AtomicLong irisPipelineGeneration = new AtomicLong();
    private static volatile String lastEvent = "NOT_SEEN";
    private static volatile boolean extendedVertexFormatActive;

    private FlywheelIrisBridgeLifecycle() {
    }

    /** Called at the tail of Flywheel's shader resource reload. */
    public static void onProgramsReloaded() {
        long generation = programReloadGeneration.incrementAndGet();
        lastEvent = "PROGRAMS_RELOADED";
        invalidateProgramCaches("PROGRAMS_RELOADED");
        RenderCoreLog.info("FlywheelIrisBridge"
                + " | event=PROGRAMS_RELOADED"
                + " | reloadGeneration=" + generation
                + " | compilerInvalidationGeneration=" + compilerInvalidationGeneration.get()
                + " | irisShaderpack=" + irisShaderpackState()
                + " | flywheelOrigin=" + flywheelOrigin());
    }

    /** Called after Flywheel invalidates its cached pipeline compilers. */
    public static void onCompilerInvalidated() {
        long generation = compilerInvalidationGeneration.incrementAndGet();
        lastEvent = "COMPILERS_INVALIDATED";
        invalidateProgramCaches("COMPILERS_INVALIDATED");
        RenderCoreLog.info("FlywheelIrisBridge"
                + " | event=COMPILERS_INVALIDATED"
                + " | reloadGeneration=" + programReloadGeneration.get()
                + " | compilerInvalidationGeneration=" + generation
                + " | irisShaderpack=" + irisShaderpackState());
    }

    /** Called after Iris constructs a new world rendering pipeline. */
    public static void onIrisPipelineCreated() {
        long generation = irisPipelineGeneration.incrementAndGet();
        lastEvent = "IRIS_PIPELINE_CREATED";
        invalidateProgramCaches("IRIS_PIPELINE_CREATED");
        RenderCoreLog.info("FlywheelIrisBridge | event=IRIS_PIPELINE_CREATED"
                + " | irisPipelineGeneration=" + generation);
    }

    /** Called before Iris destroys the active world rendering pipeline. */
    public static void onIrisPipelineInvalidated() {
        long generation = irisPipelineGeneration.incrementAndGet();
        lastEvent = "IRIS_PIPELINE_INVALIDATED";
        invalidateProgramCaches("IRIS_PIPELINE_INVALIDATED");
        RenderCoreLog.info("FlywheelIrisBridge | event=IRIS_PIPELINE_INVALIDATED"
                + " | irisPipelineGeneration=" + generation);
    }

    /**
     * Register a callback that marks cached Iris-aware programs stale.
     * It must not perform GL work because resource reload callbacks may run off-thread.
     * The returned handle unregisters the callback and is safe to invoke repeatedly.
     */
    public static Runnable registerProgramInvalidator(Runnable invalidator) {
        if (invalidator == null) throw new IllegalArgumentException("invalidator must not be null");
        WeakReference<Runnable> target = new WeakReference<>(invalidator);
        AtomicReference<Runnable> registration = new AtomicReference<>();
        Runnable callback = () -> {
            Runnable live = target.get();
            if (live == null) {
                programInvalidators.remove(registration.get());
            } else {
                live.run();
            }
        };
        registration.set(callback);
        programInvalidators.add(callback);
        return () -> programInvalidators.remove(callback);
    }

    private static void invalidateProgramCaches(String event) {
        for (Runnable invalidator : programInvalidators) {
            try {
                invalidator.run();
            } catch (RuntimeException failure) {
                RenderCoreLog.error("FlywheelIrisBridge program cache invalidation failed | event=" + event, failure);
            }
        }
    }

    /**
     * Enables the extended 52-byte mesh ABI only after a future Iris-aware
     * Flywheel backend has completed all capability gates and before it creates
     * its MeshPools. Defaults to false. Disabling it is only safe after every
     * extended MeshPool has been disposed; shader reload notifications do not
     * toggle this flag because doing so could mismatch existing pool allocations.
     */
    public static void setExtendedVertexFormatActive(boolean active) {
        extendedVertexFormatActive = active;
        RenderCoreLog.info("FlywheelIrisBridge | extendedVertexFormatActive=" + active);
    }

    public static boolean isExtendedVertexFormatActive() {
        return extendedVertexFormatActive;
    }

    public static Snapshot snapshot() {
        return new Snapshot(programReloadGeneration.get(),
                compilerInvalidationGeneration.get(), irisPipelineGeneration.get(), lastEvent);
    }

    private static String irisShaderpackState() {
        try {
            ClassLoader loader = FlywheelIrisBridgeLifecycle.class.getClassLoader();
            Class<?> apiType = Class.forName(IRIS_API, false, loader);
            Method getInstance = apiType.getMethod("getInstance");
            Object api = getInstance.invoke(null);
            Object active = apiType.getMethod("isShaderPackInUse").invoke(api);
            return active instanceof Boolean value ? (value ? "ACTIVE" : "INACTIVE") : "UNKNOWN";
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            return "UNKNOWN(" + exception.getClass().getSimpleName() + ")";
        }
    }

    private static String flywheelOrigin() {
        try {
            ClassLoader loader = FlywheelIrisBridgeLifecycle.class.getClassLoader();
            Class<?> type = Class.forName(FLYWHEEL_PROGRAMS, false, loader);
            CodeSource source = type.getProtectionDomain().getCodeSource();
            String origin = source == null || source.getLocation() == null
                    ? "UNKNOWN" : source.getLocation().toExternalForm();
            Package pkg = type.getPackage();
            String version = pkg == null ? null : pkg.getImplementationVersion();
            return origin + (version == null ? "" : " | implementationVersion=" + version);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            return "UNKNOWN(" + exception.getClass().getSimpleName() + ")";
        }
    }

    public record Snapshot(long programReloadGeneration,
                           long compilerInvalidationGeneration,
                           long irisPipelineGeneration,
                           String lastEvent) {
    }
}
