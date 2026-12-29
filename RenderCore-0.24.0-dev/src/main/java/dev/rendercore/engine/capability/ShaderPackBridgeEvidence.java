package dev.rendercore.engine.capability;

import java.util.Objects;

/**
 * Explicit validation evidence supplied by a future version-gated bridge.
 * Mod presence alone must never be converted into these verified flags.
 */
public record ShaderPackBridgeEvidence(
        String bridgeId,
        ShaderPackSupportLevel supportLevel,
        boolean flywheelAbiVerified,
        boolean irisLifecycleVerified,
        boolean shaderProgramsVerified,
        boolean meshFormatVerified,
        boolean shadowPassVerified,
        boolean movingGeometryVerified,
        String failureReason) {

    public ShaderPackBridgeEvidence {
        Objects.requireNonNull(bridgeId, "bridgeId");
        Objects.requireNonNull(supportLevel, "supportLevel");
        if (bridgeId.isBlank()) {
            throw new IllegalArgumentException("Bridge id must not be blank");
        }
        if (supportLevel != ShaderPackSupportLevel.FALLBACK_ADAPTED
                && supportLevel != ShaderPackSupportLevel.NATIVE_EXTENSION) {
            throw new IllegalArgumentException("Bridge evidence must request an adapted support level");
        }
        failureReason = failureReason == null ? "" : failureReason;
    }

    /** Returns the first missing validation gate, or an empty string when all pass. */
    public String firstMissingGate() {
        if (!failureReason.isBlank()) return failureReason;
        if (!flywheelAbiVerified) return "Flywheel ABI has not been verified";
        if (!irisLifecycleVerified) return "Iris pipeline lifecycle has not been verified";
        if (!shaderProgramsVerified) return "Flywheel shader programs have not been verified";
        if (!meshFormatVerified) return "Flywheel/Iris mesh format has not been verified";
        if (!shadowPassVerified) return "Shaderpack shadow-pass integration has not been verified";
        if (!movingGeometryVerified) return "Moving/sub-level geometry has not been verified";
        return "";
    }

    public boolean allRequiredGatesVerified() {
        return firstMissingGate().isEmpty();
    }
}
