package dev.rendercore.engine.capability;

import dev.rendercore.engine.ExternalModDiscovery;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

/**
 * Best-effort runtime inventory for shaderpack diagnostics.
 *
 * <p>Iris is accessed reflectively so it remains an optional dependency. If the public API
 * cannot be queried, the state stays UNKNOWN and the resolver fails closed.</p>
 */
public record ShaderPackRuntimeDiagnostics(
        boolean irisDetected,
        boolean flywheelDetected,
        ShaderPackCapabilityReport capabilityReport) {

    private static final List<String> MOD_IDS = List.of("iris", "flywheel");

    /** Startup snapshot: do not infer shader activity before a world render exists. */
    public static ShaderPackRuntimeDiagnostics inspect() {
        ExternalModDiscovery.DetectionResult discovery = ExternalModDiscovery.detectWithStatus(MOD_IDS);
        if (!discovery.available()) return discoveryUnavailable();
        return resolve(discovery.loadedModIds(), ShaderPackState.UNKNOWN,
                "Active shaderpack state will be queried after world rendering starts");
    }

    /**
     * Refreshes the active-pack state. Call only from the client render thread and after a
     * world exists; no graphics calls or backend changes are performed.
     */
    public static ShaderPackRuntimeDiagnostics refresh(boolean worldAvailable) {
        ExternalModDiscovery.DetectionResult discovery = ExternalModDiscovery.detectWithStatus(MOD_IDS);
        if (!discovery.available()) return discoveryUnavailable();

        Set<String> loaded = discovery.loadedModIds();
        if (!loaded.contains("iris")) {
            return resolve(loaded, ShaderPackState.NONE, "Iris was not detected");
        }
        if (!worldAvailable) {
            return resolve(loaded, ShaderPackState.UNKNOWN, "World rendering is not active yet");
        }

        try {
            Class<?> apiType = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Method getInstance = apiType.getMethod("getInstance");
            Object api = getInstance.invoke(null);
            Object result = apiType.getMethod("isShaderPackInUse").invoke(api);
            if (!(result instanceof Boolean active)) {
                return resolve(loaded, ShaderPackState.UNKNOWN,
                        "Iris public API returned an unexpected shader state");
            }
            return resolve(loaded, active ? ShaderPackState.ACTIVE : ShaderPackState.NONE,
                    active ? "Iris reports a shaderpack is currently rendering"
                            : "Iris reports no shaderpack is currently rendering");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            return resolve(loaded, ShaderPackState.UNKNOWN,
                    "Iris public API unavailable: " + exception.getClass().getSimpleName());
        }
    }

    static ShaderPackRuntimeDiagnostics discoveryUnavailable() {
        return resolve(Set.of(), ShaderPackState.UNKNOWN,
                "NeoForge mod discovery unavailable; shaderpack state remains unknown");
    }

    private static ShaderPackRuntimeDiagnostics resolve(
            Set<String> loaded, ShaderPackState state, String stateReason) {
        boolean iris = loaded.contains("iris");
        boolean flywheel = loaded.contains("flywheel");
        ShaderPackCapabilityReport report = ShaderPackCapabilityResolver.resolve(
                state, flywheel, null);
        if (!stateReason.isBlank()) {
            report = new ShaderPackCapabilityReport(report.shaderPackState(),
                    report.supportLevel(), report.bridgeId(), stateReason
                    + (report.reason().isBlank() ? "" : " | " + report.reason()));
        }
        return new ShaderPackRuntimeDiagnostics(iris, flywheel, report);
    }

    public String format() {
        return "ShaderpackCapability"
                + " | iris=" + (irisDetected ? "detected" : "not-detected")
                + " | flywheel=" + (flywheelDetected ? "detected" : "not-detected")
                + " | shaderpackState=" + capabilityReport.shaderPackState()
                + " | support=" + capabilityReport.supportLevel()
                + " | reason=" + capabilityReport.reason();
    }
}
