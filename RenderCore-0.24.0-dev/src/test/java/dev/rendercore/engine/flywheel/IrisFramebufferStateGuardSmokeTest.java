package dev.rendercore.engine.flywheel;

import java.util.ArrayList;
import java.util.List;

/** Dependency-free checks for framebuffer preservation around Iris cleanup. */
public final class IrisFramebufferStateGuardSmokeTest {
    private IrisFramebufferStateGuardSmokeTest() {
    }

    public static void main(String[] args) {
        restoresFramebufferAfterSuccessfulCleanup();
        restoresFramebufferWhenCleanupThrows();
        preservesCleanupFailureWhenRestoreAlsoThrows();
        propagatesRestoreFailureAfterSuccessfulCleanup();
        System.out.println("IrisFramebufferStateGuardSmokeTest: PASS");
    }

    private static void restoresFramebufferAfterSuccessfulCleanup() {
        FakeFramebuffer access = new FakeFramebuffer(17);
        IrisFramebufferStateGuard.runPreservingFramebuffer(() -> access.bound = 2, access);
        require(access.bound == 17, "active framebuffer must be restored");
        require(access.restoreAttempts == 1, "framebuffer restore must run exactly once");
    }

    private static void restoresFramebufferWhenCleanupThrows() {
        FakeFramebuffer access = new FakeFramebuffer(23);
        IllegalStateException failure = new IllegalStateException("cleanup failed");
        RuntimeException observed = null;
        try {
            IrisFramebufferStateGuard.runPreservingFramebuffer(() -> {
                access.bound = 1;
                throw failure;
            }, access);
        } catch (RuntimeException exception) {
            observed = exception;
        }
        require(observed == failure, "cleanup exception must propagate unchanged");
        require(access.bound == 23, "framebuffer must restore after cleanup exception");
    }

    private static void preservesCleanupFailureWhenRestoreAlsoThrows() {
        FakeFramebuffer access = new FakeFramebuffer(31);
        IllegalStateException cleanupFailure = new IllegalStateException("cleanup failed");
        IllegalArgumentException restoreFailure = new IllegalArgumentException("restore failed");
        access.restoreFailure = restoreFailure;
        RuntimeException observed = null;
        try {
            IrisFramebufferStateGuard.runPreservingFramebuffer(() -> {
                access.bound = 0;
                throw cleanupFailure;
            }, access);
        } catch (RuntimeException exception) {
            observed = exception;
        }
        require(observed == cleanupFailure, "cleanup failure must remain primary");
        require(observed.getSuppressed().length == 1
                        && observed.getSuppressed()[0] == restoreFailure,
                "restore failure must be attached as suppressed");
    }

    private static void propagatesRestoreFailureAfterSuccessfulCleanup() {
        FakeFramebuffer access = new FakeFramebuffer(41);
        IllegalStateException restoreFailure = new IllegalStateException("restore failed");
        access.restoreFailure = restoreFailure;
        RuntimeException observed = null;
        try {
            IrisFramebufferStateGuard.runPreservingFramebuffer(() -> access.bound = 0, access);
        } catch (RuntimeException exception) {
            observed = exception;
        }
        require(observed == restoreFailure, "restore failure must propagate when cleanup succeeds");
    }

    private static final class FakeFramebuffer implements IrisFramebufferStateGuard.FramebufferAccess {
        private int bound;
        private int restoreAttempts;
        private RuntimeException restoreFailure;

        private FakeFramebuffer(int bound) {
            this.bound = bound;
        }

        @Override
        public int getBoundFramebuffer() {
            return bound;
        }

        @Override
        public void bindFramebuffer(int framebuffer) {
            restoreAttempts++;
            if (restoreFailure != null) throw restoreFailure;
            bound = framebuffer;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
