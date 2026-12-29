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
        RenderCoreRenderHooks.register("test.failing", (phase, context) -> {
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

        RenderCoreRenderContext context = createContext(1L, 1920, 1080, 1440, 810, 75);
        RenderCoreRenderHooks.dispatch(RenderCoreRenderPhase.WORLD_PASS_BEGIN, context);
        RenderCoreRenderHooks.dispatch(RenderCoreRenderPhase.BEFORE_COMPOSITE, context);

        require(healthyCalls.get() == 2, "healthy hook must receive both phases");
        require(failingCalls.get() == 1, "failed hook must be disabled after its first exception");
        require(RenderCoreRenderHooks.registeredCount() == 1,
                "failed hook must be removed without affecting healthy hooks");

        healthy.close();
        require(RenderCoreRenderHooks.registeredCount() == 0, "closing registration must unregister hook");

        try (RenderCoreRenderHooks.Registration replacement = RenderCoreRenderHooks.register(
                "test.failing", (phase, ignored) -> failingCalls.incrementAndGet())) {
            RenderCoreRenderHooks.dispatch(RenderCoreRenderPhase.AFTER_COMPOSITE, context);
            require(failingCalls.get() == 2, "a removed failed ID may be registered again");
        }
        require(RenderCoreRenderHooks.registeredCount() == 0, "auto-close must unregister hook");

        boolean invalidScaleRejected = false;
        try {
            createContext(2L, 1, 1, 1, 1, 101);
        } catch (IllegalArgumentException expected) {
            invalidScaleRejected = true;
        }
        require(invalidScaleRejected, "invalid render scale must be rejected");

        System.out.println("RenderCoreRenderHooksSmokeTest: PASS");
    }

    /**
     * Construct the context reflectively so this dependency-light test does not need
     * Minecraft's RenderTarget type on its compile classpath. The test runtime still
     * supplies Minecraft through NeoForge's test runtime classpath.
     */
    private static RenderCoreRenderContext createContext(
            long frameIndex, int nativeWidth, int nativeHeight,
            int worldWidth, int worldHeight, int scale) {
        try {
            for (var constructor : RenderCoreRenderContext.class.getDeclaredConstructors()) {
                if (constructor.getParameterCount() == 8) {
                    return (RenderCoreRenderContext) constructor.newInstance(
                            frameIndex, null, null, nativeWidth, nativeHeight,
                            worldWidth, worldHeight, scale);
                }
            }
            throw new AssertionError("RenderCoreRenderContext canonical constructor not found");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Could not construct RenderCoreRenderContext", failure);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
