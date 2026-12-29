package dev.rendercore.engine;

/** Dependency-free checks for stable, bounded runtime provenance diagnostics. */
public final class ExternalModDiscoverySmokeTest {
    private ExternalModDiscoverySmokeTest() {}

    public static void main(String[] args) {
        ExternalModDiscovery.RuntimeModInfo info = new ExternalModDiscovery.RuntimeModInfo(
                "flywheel", "1.0.7-48", "ntm-decentralized.jar", "ntm-decentralized");
        String line = info.toDiagnosticLine();
        require(line.contains("id=flywheel"), "diagnostic must include mod id");
        require(line.contains("version=1.0.7-48"), "diagnostic must include mod version");
        require(line.contains("file=ntm-decentralized.jar"), "diagnostic must include owning file name");
        require(line.contains("fileId=ntm-decentralized"), "diagnostic must include owning file id");

        ExternalModDiscovery.RuntimeModInfo unsafe = new ExternalModDiscovery.RuntimeModInfo(
                "iris\nspoof", "1.8.14|beta", "iris\r.jar", "iris");
        String sanitized = unsafe.toDiagnosticLine();
        require(!sanitized.contains("\n") && !sanitized.contains("\r"),
                "diagnostic fields must not inject additional log lines");
        require(sanitized.contains("version=1.8.14/beta"),
                "diagnostic fields must not inject fake key-value segments");

        System.out.println("ExternalModDiscoverySmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
