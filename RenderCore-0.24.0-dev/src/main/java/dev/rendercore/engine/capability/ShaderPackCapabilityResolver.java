package dev.rendercore.engine.capability;

/**
 * Pure fail-closed resolver for shaderpack/Flywheel diagnostics.
 * It never activates a backend or performs graphics operations.
 */
public final class ShaderPackCapabilityResolver {
    private ShaderPackCapabilityResolver() {}

    public static ShaderPackCapabilityReport resolve(
            ShaderPackState shaderPackState,
            boolean flywheelDetected,
            ShaderPackBridgeEvidence evidence) {
        if (shaderPackState == null) {
            return new ShaderPackCapabilityReport(ShaderPackState.UNKNOWN,
                    ShaderPackSupportLevel.UNKNOWN, "", "Shaderpack state was not supplied");
        }
        if (shaderPackState == ShaderPackState.NONE) {
            return new ShaderPackCapabilityReport(ShaderPackState.NONE,
                    ShaderPackSupportLevel.NOT_APPLICABLE, "", "No shaderpack is active");
        }
        if (shaderPackState == ShaderPackState.UNKNOWN) {
            return new ShaderPackCapabilityReport(ShaderPackState.UNKNOWN,
                    ShaderPackSupportLevel.UNKNOWN, "", "Shaderpack state could not be determined");
        }
        if (!flywheelDetected) {
            return new ShaderPackCapabilityReport(ShaderPackState.ACTIVE,
                    ShaderPackSupportLevel.NOT_APPLICABLE, "",
                    "Flywheel was not detected; Flywheel bridge capability is not applicable");
        }
        if (evidence == null) {
            return coexistenceOnly("Flywheel is present, but no verified Iris bridge is registered");
        }

        String missingGate = evidence.firstMissingGate();
        if (!missingGate.isEmpty()) {
            return coexistenceOnly(evidence.bridgeId() + ": " + missingGate);
        }

        return new ShaderPackCapabilityReport(ShaderPackState.ACTIVE,
                evidence.supportLevel(), evidence.bridgeId(),
                "All required Iris/Flywheel integration gates are verified");
    }

    private static ShaderPackCapabilityReport coexistenceOnly(String reason) {
        return new ShaderPackCapabilityReport(ShaderPackState.ACTIVE,
                ShaderPackSupportLevel.COEXISTENCE_ONLY, "", reason);
    }
}
