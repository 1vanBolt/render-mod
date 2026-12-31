package dev.rendercore.engine.flywheel;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;

/**
 * Explicit single-owner lease for a Flywheel-linked OpenGL program handle.
 *
 * <p>This type is deliberately not wired into the renderer yet. The future
 * Iris-aware program factory must first establish that Flywheel will never
 * delete the source {@code GlProgram} wrapper after adoption; only then may it
 * create this lease and make the Iris-aware wrapper the sole deletion owner.</p>
 *
 * <p>The lease guards the local ownership contract: a positive handle is
 * adopted once, access is rejected after close, and the native deletion
 * callback is invoked at most once. It does not make an unsafe source-wrapper
 * handoff safe by itself.</p>
 *
 * <p>{@link #close()} must be called on the OpenGL/render thread. The atomic
 * close guard prevents duplicate deletion callbacks; it does not make native
 * OpenGL operations safe from arbitrary threads.</p>
 */
public final class FlywheelGlProgramHandleLease implements AutoCloseable {
    private final int handle;
    private final IntConsumer deleter;
    private final AtomicBoolean closed = new AtomicBoolean();

    private FlywheelGlProgramHandleLease(int handle, IntConsumer deleter) {
        if (handle <= 0) {
            throw new IllegalArgumentException("OpenGL program handle must be positive");
        }
        this.handle = handle;
        this.deleter = Objects.requireNonNull(deleter, "deleter");
    }

    /**
     * Adopts an already-linked program handle. The caller must have detached
     * the source GlProgram wrapper from every future deletion path before
     * calling this method.
     */
    public static FlywheelGlProgramHandleLease adopt(int handle, IntConsumer deleter) {
        return new FlywheelGlProgramHandleLease(handle, deleter);
    }

    public int handle() {
        if (closed.get()) {
            throw new IllegalStateException("OpenGL program handle lease is closed");
        }
        return handle;
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            deleter.accept(handle);
        }
    }
}
