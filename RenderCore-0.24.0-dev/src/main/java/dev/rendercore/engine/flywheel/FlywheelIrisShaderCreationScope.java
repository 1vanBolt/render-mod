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
    private static final ThreadLocal<Frame> ACTIVE = new ThreadLocal<>();

    private FlywheelIrisShaderCreationScope() {
    }

    public static Scope enter(String shaderName) {
        if (shaderName == null || shaderName.isBlank()) {
            throw new IllegalArgumentException("shaderName must not be blank");
        }
        Frame frame = new Frame(shaderName, ACTIVE.get());
        ACTIVE.set(frame);
        return new Scope(Thread.currentThread(), frame);
    }

    /** True only while this exact name is being constructed inside the scoped factory call. */
    public static boolean owns(String shaderName) {
        Frame frame = ACTIVE.get();
        return shaderName != null && frame != null && shaderName.equals(frame.shaderName);
    }

    private static final class Frame {
        private final String shaderName;
        private final Frame previous;

        private Frame(String shaderName, Frame previous) {
            this.shaderName = shaderName;
            this.previous = previous;
        }
    }

    public static final class Scope implements AutoCloseable {
        private final Thread owner;
        private final Frame frame;
        private boolean closed;

        private Scope(Thread owner, Frame frame) {
            this.owner = owner;
            this.frame = frame;
        }

        @Override
        public void close() {
            if (closed) {
                throw new IllegalStateException("shader creation scope already closed");
            }
            if (Thread.currentThread() != owner) {
                throw new IllegalStateException("shader creation scope closed on a different thread");
            }
            if (ACTIVE.get() != frame) {
                throw new IllegalStateException("shader creation scopes must close in LIFO order");
            }
            if (frame.previous == null) {
                ACTIVE.remove();
            } else {
                ACTIVE.set(frame.previous);
            }
            closed = true;
        }
    }
}
