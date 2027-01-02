package dev.rendercore.engine.flywheel;

import java.util.concurrent.atomic.AtomicInteger;

/** Dependency-light checks for the future Flywheel-owned GL program handle lease. */
public final class FlywheelGlProgramHandleLeaseSmokeTest {
    private FlywheelGlProgramHandleLeaseSmokeTest() {
    }

    public static void main(String[] args) {
        rejectsInvalidHandles();
        deletesExactlyOnce();
        rejectsUseAfterClose();
        preservesDeletionFailureSemantics();
        System.out.println("FlywheelGlProgramHandleLeaseSmokeTest: PASS");
    }

    private static void rejectsInvalidHandles() {
        expect(IllegalArgumentException.class,
                () -> FlywheelGlProgramHandleLease.adopt(0, ignored -> { }));
        expect(IllegalArgumentException.class,
                () -> FlywheelGlProgramHandleLease.adopt(-1, ignored -> { }));
    }

    private static void deletesExactlyOnce() {
        AtomicInteger deleted = new AtomicInteger();
        FlywheelGlProgramHandleLease lease =
                FlywheelGlProgramHandleLease.adopt(41, ignored -> deleted.incrementAndGet());
        require(lease.handle() == 41, "adopted handle is exposed while open");
        require(!lease.isClosed(), "new lease starts open");
        lease.close();
        lease.close();
        require(lease.isClosed(), "close marks lease closed");
        require(deleted.get() == 1, "native deletion callback runs exactly once");
    }

    private static void rejectsUseAfterClose() {
        FlywheelGlProgramHandleLease lease =
                FlywheelGlProgramHandleLease.adopt(7, ignored -> { });
        lease.close();
        expect(IllegalStateException.class, lease::handle);
    }

    private static void preservesDeletionFailureSemantics() {
        AtomicInteger attempts = new AtomicInteger();
        FlywheelGlProgramHandleLease lease = FlywheelGlProgramHandleLease.adopt(9, ignored -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("simulated GL deletion failure");
        });
        expect(IllegalStateException.class, lease::close);
        lease.close();
        require(attempts.get() == 1,
                "failed deletion is not retried because GL ownership is already relinquished");
        require(lease.isClosed(), "lease remains closed after deletion failure");
    }

    private static void expect(Class<? extends Throwable> type, Runnable action) {
        try {
            action.run();
        } catch (Throwable failure) {
            if (type.isInstance(failure)) return;
            throw new AssertionError("Expected " + type.getSimpleName()
                    + " but got " + failure.getClass().getSimpleName(), failure);
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
