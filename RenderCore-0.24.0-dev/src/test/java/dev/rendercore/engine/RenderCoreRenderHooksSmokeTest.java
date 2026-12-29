package dev.rendercore.engine;

import java.util.concurrent.atomic.AtomicInteger;

/** Dependency-light checks for render hook registration, dispatch and failure isolation. */
public final class RenderCoreRenderHooksSmokeTest {
    private RenderCoreRenderHooksSmokeTest() { }

    public static void main(String[] args) {
        require(RenderCoreRenderHooks.registeredCount() == 0, "registry must start empty");

        AtomicInteger healthyCalls = new AtomicInteger();
        AtomicInteger failingCalls = new AtomicInteger();
        RenderCoreRenderHooks.Registration healthy = RenderCoreRenderHooks.register(
                "test.healthy", (phase, context) -> healthyCalls.incrementAndGet());
        RenderCoreRenderHooks.Registration failing = RenderCoreRenderHooks.register(
                "test.failing", (phase, context) -> {
                    failingCalls.incrementAndGet();
                    throw new IllegalStateException("simulated adapter failure");
                });

        boolean duplicateRejected = false;
        try {
            RenderCoreRenderHooks.register("TEST.HEALTHY", (phase, context) -> { });
        } catch (IllegalStateException expected) {
            duplicateRejected = true;
        }
        require(duplicateRejected, "duplicate IDs must be rejected case-insensitively");

        // The test source set provides a tiny RenderTarget placeholder. No Minecraft
        // rendering implementation is loaded or invoked by this registry-only test.
        RenderCoreRenderContext context = new RenderCoreRenderContext(
                1L, null, null, 1920, 1080, 960, 540, 50);
        RenderCoreRenderHooks.dispatch(RenderCoreRenderPhase.WORLD_PASS_BEGIN, context);
        RenderCoreRenderHooks.dispatch(RenderCoreRenderPhase.BEFORE_COMPOSITE, context);

        require(healthyCalls.get() == 2, "healthy hook must receive both phases");
        require(failingCalls.get() == 1, "failed hook must be disabled after its first exception");
        require(RenderCoreRenderHooks.registeredCount() == 1,
                "failed hook must be removed without affecting healthy hooks");

        healthy.close();
        require(RenderCoreRenderHooks.registeredCount() == 0, "closing registration must unregister hook");

        RenderCoreRenderHooks.Registration replacement = RenderCoreRenderHooks.register(
                "test.failing", (phase, ignored) -> failingCalls.incrementAndGet());
        failing.close();
        boolean staleHandlePreservedReplacement = false;
        try {
            RenderCoreRenderHooks.register("TEST.FAILING", (phase, ignored) -> { });
        } catch (IllegalStateException expected) {
            staleHandlePreservedReplacement = true;
        }
        require(staleHandlePreservedReplacement,
                "closing a failed hook's stale handle must not release a replacement ID");
        RenderCoreRenderHooks.dispatch(RenderCoreRenderPhase.AFTER_COMPOSITE, context);
        require(failingCalls.get() == 2, "replacement hook must receive later phases");
        replacement.close();
        require(RenderCoreRenderHooks.registeredCount() == 0, "closing replacement must unregister hook");

        System.out.println("RenderCoreRenderHooksSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
