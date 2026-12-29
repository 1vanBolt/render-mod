package dev.rendercore.engine.capability;

import dev.rendercore.engine.ExternalModDiscovery;

import java.util.List;
import java.util.Set;

/**
 * Best-effort runtime inventory for shaderpack diagnostics.
 *
 * <p>This intentionally does not infer that a shaderpack is active from Iris being loaded.
 * A version-specific Iris runtime adapter must supply that state before the resolver can
 * report anything stronger than UNKNOWN.</p>
 */
public record ShaderPackRuntimeDiagnostics(
        boolean irisDetected,
        boolean flywheelDetected,
        ShaderPackCapabilityReport capabilityReport) {

    private static final List<String> MOD_IDS = List.of("iris", "flywheel");

    public static ShaderPackRuntimeDiagnostics inspect() {
        Set<String> loaded = ExternalModDiscovery.detect(MOD_IDS);
        boolean iris = loaded.contains("iris");
        boolean flywheel = loaded.contains("flywheel");

        // No stable, version-verified active-pack query is wired yet. Do not guess from mod presence.
        ShaderPackCapabilityReport report = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.UNKNOWN, flywheel, null);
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
