package dev.rendercore.logging;

import java.nio.file.Files;
import java.nio.file.Path;

/** Verifies each startup begins with a fresh dedicated log file. */
public final class RenderCoreLogSessionSmokeTest {
    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("rendercore-log-test");
        Path log = directory.resolve("rendercore.log");
        Files.writeString(log, "old session\nmore old data\n");

        RenderCoreLog.beginFreshSession(log);
        require(Files.exists(log), "log file still exists");
        require(Files.size(log) == 0L, "old session content was truncated");

        Files.writeString(log, "current session\n", java.nio.file.StandardOpenOption.APPEND);
        require(Files.readString(log).equals("current session\n"), "only current session content remains");
        System.out.println("RenderCoreLogSessionSmokeTest passed");
    }

    private static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError("Failed: " + label);
    }
}
