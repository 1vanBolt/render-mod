package dev.rendercore.engine;

/** Dependency-free checks for best-effort GL resource release sequencing. */
public final class GlResourceCleanupSmokeTest {
    private GlResourceCleanupSmokeTest() { }

    public static void main(String[] args) {
        GlResourceCleanup cleanup = new GlResourceCleanup();
        RuntimeException first = new IllegalStateException("first release failed");
        RuntimeException second = new IllegalArgumentException("second release failed");
        int[] attempted = {0};

        cleanup.attempt(() -> {
            attempted[0]++;
            throw first;
        });
        cleanup.attempt(() -> {
            attempted[0]++;
            throw second;
        });
        cleanup.attempt(() -> attempted[0]++);

        RuntimeException reported = null;
        try {
            cleanup.finish();
        } catch (RuntimeException exception) {
            reported = exception;
        }

        require(attempted[0] == 3, "all resource releases must be attempted");
        require(reported == first, "the first failure must remain the primary exception");
        require(reported.getSuppressed().length == 1
                        && reported.getSuppressed()[0] == second,
                "later failures must be retained as suppressed exceptions");

        GlResourceCleanup successful = new GlResourceCleanup();
        int[] successCount = {0};
        successful.attempt(() -> successCount[0]++);
        successful.attempt(() -> successCount[0]++);
        successful.finish();
        require(successCount[0] == 2, "successful resource releases must all run");

        System.out.println("GlResourceCleanupSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
