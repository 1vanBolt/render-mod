package dev.rendercore.engine;

import java.lang.reflect.Field;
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

        RenderCoreRenderContext context = allocateContextWithoutResolvingMinecraftTypes();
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

    /**
     * Allocate an unused frame context without inspecting its constructor signature.
     * Inspecting record constructors forces the JVM to resolve Minecraft's RenderTarget
     * type, which is intentionally absent from this dependency-light smoke-test classpath.
     * Hooks in this test only verify dispatch and never inspect the context.
     */
    @SuppressWarnings("removal")
    private static RenderCoreRenderContext allocateContextWithoutResolvingMinecraftTypes() {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field field = unsafeClass.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Object unsafe = field.get(null);
            return (RenderCoreRenderContext) unsafeClass
                    .getMethod("allocateInstance", Class.class)
                    .invoke(unsafe, RenderCoreRenderContext.class);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Could not allocate a frame context for hook dispatch test", failure);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
