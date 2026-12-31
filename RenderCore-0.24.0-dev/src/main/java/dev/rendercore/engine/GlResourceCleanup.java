package dev.rendercore.engine;

/**
 * Attempts every GL resource release even if an earlier deletion fails.
 * The first failure is rethrown after all registered actions have run.
 */
public final class GlResourceCleanup {
    private RuntimeException firstFailure;

    public void attempt(Runnable release) {
        try {
            release.run();
        } catch (RuntimeException exception) {
            if (firstFailure == null) firstFailure = exception;
            else if (firstFailure != exception) firstFailure.addSuppressed(exception);
        }
    }

    public void finish() {
        if (firstFailure != null) throw firstFailure;
    }
}
