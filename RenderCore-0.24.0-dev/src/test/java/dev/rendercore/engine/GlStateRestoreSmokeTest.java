package dev.rendercore.engine;

/** Dependency-free checks for best-effort GL state restoration sequencing. */
public final class GlStateRestoreSmokeTest {
    private GlStateRestoreSmokeTest() { }

    public static void main(String[] args) {
        GlStateRestore restore = new GlStateRestore();
        RuntimeException first = new IllegalStateException("first restore failed");
        RuntimeException second = new IllegalArgumentException("second restore failed");
        int[] attempted = {0};

        restore.attempt(() -> {
            attempted[0]++;
            throw first;
        });
        restore.attempt(() -> {
            attempted[0]++;
            throw second;
        });
        restore.attempt(() -> attempted[0]++);

        RuntimeException reported = null;
        try {
            restore.finish();
        } catch (RuntimeException exception) {
            reported = exception;
        }

        require(attempted[0] == 3, "all restore actions must be attempted");
        require(reported == first, "the first failure must remain the primary exception");
        require(reported.getSuppressed().length == 1
                        && reported.getSuppressed()[0] == second,
                "later failures must be retained as suppressed exceptions");

        GlStateRestore successful = new GlStateRestore();
        int[] successCount = {0};
        successful.attempt(() -> successCount[0]++);
        successful.attempt(() -> successCount[0]++);
        successful.finish();
        require(successCount[0] == 2, "successful restoration actions must all run");

        System.out.println("GlStateRestoreSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
