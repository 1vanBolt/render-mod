package dev.rendercore.engine.flywheel;

/**
 * Marks the synchronous Iris shader-construction call made by RenderCore's
 * Flywheel adapter. The marker is thread-local and matches the exact shader
 * name, so caller-controlled names alone cannot opt an unrelated Iris shader
 * into Flywheel-specific sampler reservations.
 *
 * <p>This class does not alter Iris or GL state. It is a discriminator for a
 * future, separately validated Iris constructor hook.</p>
 */
public final class FlywheelIrisShaderCreationScope {
    private static final ThreadLocal<String> ACTIVE_NAME = new ThreadLocal<>();

    private FlywheelIrisShaderCreationScope() {
    }

    public static Scope enter(String shaderName) {
        if (shaderName == null || shaderName.isBlank()) {
            throw new IllegalArgumentException("shaderName must not be blank");
        }
        String previous = ACTIVE_NAME.get();
        ACTIVE_NAME.set(shaderName);
        return new Scope(Thread.currentThread(), shaderName, previous);
    }

    /** True only while this exact name is being constructed inside the scoped factory call. */
    public static boolean owns(String shaderName) {
        return shaderName != null && shaderName.equals(ACTIVE_NAME.get());
    }

    public static final class Scope implements AutoCloseable {
        private final Thread owner;
        private final String enteredName;
        private final String previousName;
        private boolean closed;

        private Scope(Thread owner, String enteredName, String previousName) {
            this.owner = owner;
            this.enteredName = enteredName;
            this.previousName = previousName;
        }

        @Override
        public void close() {
            if (closed) {
                throw new IllegalStateException("shader creation scope already closed");
            }
            if (Thread.currentThread() != owner) {
                throw new IllegalStateException("shader creation scope closed on a different thread");
            }
            if (!enteredName.equals(ACTIVE_NAME.get())) {
                throw new IllegalStateException("shader creation scopes must close in LIFO order");
            }
            if (previousName == null) {
                ACTIVE_NAME.remove();
            } else {
                ACTIVE_NAME.set(previousName);
            }
            closed = true;
        }
    }
}
