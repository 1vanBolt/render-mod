package dev.rendercore.nativebackend;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Properties;

/**
 * One-shot bootstrap invoked by the Mixin config plugin before Minecraft initializes LWJGL OpenGL.
 * It only selects/prepares the GL-compatible library. It does not create a second device/window,
 * capture frames, or claim that the native backend is operational.
 */
public final class NativeRendererBootstrap {
    private static final String LWJGL_LIBRARY_PROPERTY = "org.lwjgl.opengl.libname";
    private static final String CONFIG_FILE = "config/rendercore.properties";
    private static final int PE_SIGNATURE = 0x00004550;
    private static final int IMAGE_FILE_MACHINE_AMD64 = 0x8664;
    private static volatile boolean attempted;

    private NativeRendererBootstrap() {}

    public static synchronized void runEarly() {
        if (attempted) return;
        attempted = true;
        setState(NativeRendererState.PREPARING, "reading early renderer settings");
        log("Early native renderer bootstrap started.");

        Properties config = readConfig();
        boolean enabled = Boolean.parseBoolean(config.getProperty("nativeRendererEnabled", "false").trim());
        NativeRendererBackend backend = NativeRendererBackend.parse(config.getProperty("nativeRendererBackend", "OPENGL"));
        if (!enabled || backend == NativeRendererBackend.OPENGL) {
            setState(NativeRendererState.DISABLED, "OpenGL compatibility backend selected");
            log("Native backend disabled; leaving LWJGL OpenGL untouched.");
            return;
        }

        if (!isWindowsX64()) {
            fallback("APIRender-derived native libraries currently require Windows x64; detected "
                    + System.getProperty("os.name") + " / " + System.getProperty("os.arch"));
            return;
        }

        String existing = System.getProperty(LWJGL_LIBRARY_PROPERTY);
        if (existing != null && !existing.isBlank()) {
            setState(NativeRendererState.PRESET_EXTERNAL,
                    "LWJGL library override already supplied externally; preserved: " + existing);
            log("Existing LWJGL OpenGL library override detected; not replacing it.");
            return;
        }

        try {
            Path library = resolveLibrary(config, backend);
            if (library == null) {
                fallback("No native library found for " + backend.id()
                        + ". Expected " + Path.of("rendercore", "natives", backend.libraryFile())
                        + " or bundled resource /natives/rendercore/" + backend.libraryFile());
                return;
            }
            validatePeLibrary(library);
            String absolute = library.toAbsolutePath().normalize().toString();
            System.setProperty(LWJGL_LIBRARY_PROPERTY, absolute);
            setLwjglConfiguration(absolute);
            System.setProperty("rendercore.native.backend", backend.id());
            System.setProperty("rendercore.native.library", absolute);
            setState(NativeRendererState.PREPARED, "LWJGL override prepared; native load/runtime not yet verified");
            log("Prepared " + backend.id() + " OpenGL-compatible library: " + absolute
                    + " | sha256=" + sha256(library));
        } catch (Throwable error) {
            fallback(error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage()));
            log("Native bootstrap failed; vanilla OpenGL fallback retained: " + error);
        }
    }

    private static Properties readConfig() {
        Properties properties = new Properties();
        Path path = Path.of(CONFIG_FILE);
        if (!Files.isRegularFile(path)) return properties;
        try (InputStream input = Files.newInputStream(path)) {
            properties.load(input);
            return properties;
        } catch (IOException error) {
            log("Could not read " + path + ": " + error);
            return properties;
        }
    }

    private static Path resolveLibrary(Properties config, NativeRendererBackend backend) throws IOException {
        String configuredPath = config.getProperty("nativeLibraryPath", "").trim();
        if (!configuredPath.isEmpty()) {
            Path path = Path.of(configuredPath);
            if (!path.isAbsolute()) path = Path.of("").toAbsolutePath().resolve(path);
            path = path.normalize();
            return Files.isRegularFile(path) ? path : null;
        }

        Path local = Path.of("rendercore", "natives", backend.libraryFile()).toAbsolutePath().normalize();
        if (Files.isRegularFile(local)) return local;

        String resource = "/natives/rendercore/" + backend.libraryFile();
        try (InputStream input = NativeRendererBootstrap.class.getResourceAsStream(resource)) {
            if (input == null) return null;
            Path targetDir = Path.of("rendercore", "natives").toAbsolutePath().normalize();
            Files.createDirectories(targetDir);
            Path target = targetDir.resolve(backend.libraryFile());
            Path temp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException unsupportedAtomicMove) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return target;
        }
    }

    /**
     * Validate the PE header and machine type before handing the library path to LWJGL.
     * A 64-bit JVM cannot load an x86 DLL; checking only the DOS "MZ" marker is insufficient.
     */
    private static void validatePeLibrary(Path library) throws IOException {
        if (!Files.isRegularFile(library) || Files.size(library) < 0x40L) {
            throw new IOException("Native library is missing or too small to contain a PE header: " + library);
        }

        try (FileChannel channel = FileChannel.open(library, StandardOpenOption.READ)) {
            ByteBuffer dosHeader = ByteBuffer.allocate(0x40).order(ByteOrder.LITTLE_ENDIAN);
            readFully(channel, dosHeader, 0);
            dosHeader.flip();
            if (dosHeader.get() != 'M' || dosHeader.get() != 'Z') {
                throw new IOException("Native library does not have a Windows DOS/PE signature: " + library);
            }

            long peOffset = Integer.toUnsignedLong(dosHeader.getInt(0x3c));
            if (peOffset < 0x40L || peOffset > Files.size(library) - 6L) {
                throw new IOException("Invalid PE header offset in native library: " + library);
            }

            ByteBuffer peHeader = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN);
            readFully(channel, peHeader, peOffset);
            peHeader.flip();
            if (peHeader.getInt() != PE_SIGNATURE) {
                throw new IOException("Invalid PE signature in native library: " + library);
            }

            int machine = Short.toUnsignedInt(peHeader.getShort());
            if (machine != IMAGE_FILE_MACHINE_AMD64) {
                throw new IOException(String.format(Locale.ROOT,
                        "Native library architecture mismatch: expected x64 PE machine 0x%04X, found 0x%04X (%s)",
                        IMAGE_FILE_MACHINE_AMD64, machine, library));
            }
        }
    }

    private static void readFully(FileChannel channel, ByteBuffer buffer, long position) throws IOException {
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, position);
            if (read < 0) throw new IOException("Unexpected end of native library while reading PE header");
            if (read == 0) continue;
            position += read;
        }
    }

    private static void setLwjglConfiguration(String absolutePath) {
        ClassLoader[] loaders = {
                NativeRendererBootstrap.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader(),
                ClassLoader.getSystemClassLoader()
        };
        for (ClassLoader loader : loaders) {
            if (loader == null) continue;
            try {
                Class<?> configuration = Class.forName("org.lwjgl.system.Configuration", true, loader);
                Object property = configuration.getField("OPENGL_LIBRARY_NAME").get(null);
                property.getClass().getMethod("set", Object.class).invoke(property, absolutePath);
                log("LWJGL Configuration.OPENGL_LIBRARY_NAME set through " + loader);
                return;
            } catch (ClassNotFoundException ignored) {
                // LWJGL may not be visible from this loader yet; the system property remains set.
            } catch (Throwable error) {
                log("Could not set LWJGL Configuration through " + loader + ": " + error);
            }
        }
    }

    private static boolean isWindowsX64() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return os.contains("win") && (arch.equals("amd64") || arch.equals("x86_64"));
    }

    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = Files.newInputStream(path)) {
            byte[] buffer = new byte[1024 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void fallback(String reason) {
        System.clearProperty(LWJGL_LIBRARY_PROPERTY);
        System.setProperty("rendercore.native.backend", "opengl");
        System.setProperty("rendercore.native.library", "");
        setState(NativeRendererState.FALLBACK_OPENGL, reason);
        log("Fallback to vanilla OpenGL: " + reason);
    }

    private static void setState(NativeRendererState state, String detail) {
        System.setProperty("rendercore.native.state", state.name());
        System.setProperty("rendercore.native.detail", detail);
    }

    private static void log(String message) {
        String line = "[RenderCore/NativeBootstrap] " + message;
        System.out.println(line);
        try {
            Path log = Path.of("logs", "rendercore.log");
            Files.createDirectories(log.getParent());
            Files.writeString(log, line + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
            // Early bootstrap must never fail because diagnostics could not be written.
        }
    }
}
