package dev.rendercore.engine.flywheel;

import java.util.concurrent.atomic.AtomicInteger;

/** Dependency-light checks for generation-based shader program cache invalidation. */
public final class FlywheelIrisProgramCacheSmokeTest {
    private FlywheelIrisProgramCacheSmokeTest() {
    }

    public static void main(String[] args) {
        AtomicInteger compiled = new AtomicInteger();
        AtomicInteger disposed = new AtomicInteger();

        FlywheelIrisProgramCache<String, FakeProgram> cache =
                new FlywheelIrisProgramCache<>(program -> disposed.incrementAndGet());

        FakeProgram first = cache.get("terrain", () -> new FakeProgram(compiled.incrementAndGet()));
        require(cache.get("terrain", () -> new FakeProgram(compiled.incrementAndGet())) == first,
                "same key must reuse the cached program");
        require(cache.size() == 1 && compiled.get() == 1, "first program is cached once");

        FlywheelIrisBridgeLifecycle.onProgramsReloaded();
        require(disposed.get() == 1 && cache.size() == 0,
                "shader reload must immediately release all cached programs");
        FakeProgram afterReload = cache.get("terrain", () -> new FakeProgram(compiled.incrementAndGet()));
        require(afterReload != first, "shader reload must replace cached program");
        require(disposed.get() == 1 && compiled.get() == 2, "reload must dispose then recompile");

        FlywheelIrisBridgeLifecycle.onCompilerInvalidated();
        require(disposed.get() == 2 && cache.size() == 0,
                "compiler invalidation must immediately release all cached programs");
        FakeProgram afterInvalidation = cache.get("terrain", () -> new FakeProgram(compiled.incrementAndGet()));
        require(afterInvalidation != afterReload, "compiler invalidation must replace cached program");
        require(disposed.get() == 2 && compiled.get() == 3, "invalidation must dispose then recompile");

        cache.close();
        require(disposed.get() == 3, "close must dispose the final cached program");
        boolean closedRejected = false;
        try {
            cache.get("terrain", () -> new FakeProgram(compiled.incrementAndGet()));
        } catch (IllegalStateException expected) {
            closedRejected = true;
        }
        require(closedRejected, "closed cache must reject later compilation");

        System.out.println("FlywheelIrisProgramCacheSmokeTest: PASS");
    }

    private record FakeProgram(int id) {
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
