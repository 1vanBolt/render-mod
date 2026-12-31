package dev.rendercore.engine;

/** Attempts every GL restoration action before rethrowing failures. */
public final class GlStateRestore {
    private RuntimeException firstFailure;

    public void attempt(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            if (firstFailure == null) firstFailure = exception;
            else if (firstFailure != exception) firstFailure.addSuppressed(exception);
        }
    }

    public void finish() {
        if (firstFailure != null) throw firstFailure;
    }
}
