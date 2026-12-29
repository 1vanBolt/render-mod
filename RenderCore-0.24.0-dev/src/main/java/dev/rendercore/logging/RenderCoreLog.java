package dev.rendercore.logging;

import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Small dedicated diagnostic log for RenderCore.
 * Writes only the current RenderCore session to <gameDir>/logs/rendercore.log.
 * The file is truncated at every startup so old sessions never accumulate.
 */
public final class RenderCoreLog {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSxxx");
    private static Path logPath;
    private static boolean initialized;

    private RenderCoreLog() {
    }

    public static synchronized void initialize(String version) {
        if (initialized) return;
        initialized = true;
        try {
            Path logsDirectory = FMLPaths.GAMEDIR.get().resolve("logs");
            Files.createDirectories(logsDirectory);
            logPath = logsDirectory.resolve("rendercore.log");
            beginFreshSession(logPath);
            Files.deleteIfExists(logPath.resolveSibling("rendercore.log.1"));
            appendRaw("============================================================" + System.lineSeparator());
            append("INFO", "RenderCore " + version + " session started");
            append("INFO", "Dedicated log: " + logPath.toAbsolutePath());
        } catch (Exception exception) {
            System.err.println("[RenderCore] Could not initialize dedicated log: " + exception);
        }
    }

    public static synchronized void info(String message) {
        append("INFO", message);
    }

    public static synchronized void warn(String message) {
        append("WARN", message);
    }

    public static synchronized void error(String message, Throwable throwable) {
        append("ERROR", message);
        if (throwable != null) {
            StringWriter buffer = new StringWriter();
            throwable.printStackTrace(new PrintWriter(buffer));
            appendRaw(buffer.toString());
        }
    }

    public static synchronized void debug(String message, boolean enabled) {
        if (enabled) append("DEBUG", message);
    }

    public static synchronized Path getLogPath() {
        return logPath;
    }

    /** Truncates the active log rather than appending another session. Package-private for smoke tests. */
    static void beginFreshSession(Path path) throws IOException {
        Files.writeString(path, "", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    private static void append(String level, String message) {
        appendRaw("[" + OffsetDateTime.now().format(TIMESTAMP) + "] [" + level + "] " + message + System.lineSeparator());
    }

    private static void appendRaw(String text) {
        if (logPath == null) return;
        try {
            Files.writeString(logPath, text, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            System.err.println("[RenderCore] Failed writing " + logPath + ": " + exception);
        }
    }
}
