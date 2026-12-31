package dev.rendercore.engine.flywheel;

/** Dependency-light state checks for Flywheel shader lifecycle notifications. */
public final class FlywheelIrisBridgeLifecycleSmokeTest {
    private FlywheelIrisBridgeLifecycleSmokeTest() {
    }

    public static void main(String[] args) {
        var initial = FlywheelIrisBridgeLifecycle.snapshot();
        require(initial.programReloadGeneration() == 0, "reload generation starts at zero");
        require(initial.compilerInvalidationGeneration() == 0, "invalidation generation starts at zero");
        require(!FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive(),
                "extended mesh ABI must default to disabled");

        FlywheelIrisBridgeLifecycle.setExtendedVertexFormatActive(true);
        require(FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive(),
                "explicit backend activation should enable the extended mesh ABI");

        FlywheelIrisBridgeLifecycle.onProgramsReloaded();
        require(FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive(),
                "shader reload must preserve the pool stride until extended pools are disposed");
        var afterReload = FlywheelIrisBridgeLifecycle.snapshot();
        require(afterReload.programReloadGeneration() == 1, "reload generation increments");
        require(afterReload.compilerInvalidationGeneration() == 0, "reload does not invalidate compiler counter");
        require("PROGRAMS_RELOADED".equals(afterReload.lastEvent()), "reload event is retained");

        FlywheelIrisBridgeLifecycle.onCompilerInvalidated();
        var afterInvalidation = FlywheelIrisBridgeLifecycle.snapshot();
        require(afterInvalidation.programReloadGeneration() == 1, "invalidation preserves reload generation");
        require(afterInvalidation.compilerInvalidationGeneration() == 1, "invalidation generation increments");
        require("COMPILERS_INVALIDATED".equals(afterInvalidation.lastEvent()), "invalidation event is retained");
        require(FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive(),
                "compiler invalidation must preserve existing pool allocation stride");
        FlywheelIrisBridgeLifecycle.setExtendedVertexFormatActive(false);
        require(!FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive(),
                "backend may disable the ABI after disposing its extended pools");

        java.util.concurrent.atomic.AtomicInteger invalidations = new java.util.concurrent.atomic.AtomicInteger();
        Runnable invalidator = invalidations::incrementAndGet;
        Runnable unregister = FlywheelIrisBridgeLifecycle.registerProgramInvalidator(invalidator);
        FlywheelIrisBridgeLifecycle.onIrisPipelineCreated();
        require(invalidations.get() == 1, "Iris pipeline creation must invalidate registered programs");
        unregister.run();
        FlywheelIrisBridgeLifecycle.onIrisPipelineInvalidated();
        require(invalidations.get() == 1, "unregistered invalidators must not be called again");

        System.out.println("FlywheelIrisBridgeLifecycleSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
