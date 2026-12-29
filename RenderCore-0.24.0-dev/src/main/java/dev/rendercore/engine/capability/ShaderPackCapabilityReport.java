package dev.rendercore.engine.capability;

import java.util.Objects;

/** Immutable diagnostic result; it does not activate or select a renderer backend. */
public record ShaderPackCapabilityReport(
        ShaderPackState shaderPackState,
        ShaderPackSupportLevel supportLevel,
        String bridgeId,
        String reason) {

    public ShaderPackCapabilityReport {
        Objects.requireNonNull(shaderPackState, "shaderPackState");
        Objects.requireNonNull(supportLevel, "supportLevel");
        bridgeId = bridgeId == null ? "" : bridgeId;
        reason = reason == null ? "" : reason;

        if (shaderPackState == ShaderPackState.NONE
                && supportLevel != ShaderPackSupportLevel.NOT_APPLICABLE) {
            throw new IllegalArgumentException("No active shaderpack must be NOT_APPLICABLE");
        }
        if (shaderPackState == ShaderPackState.UNKNOWN
                && supportLevel != ShaderPackSupportLevel.UNKNOWN) {
            throw new IllegalArgumentException("Unknown shaderpack state must have UNKNOWN support");
        }
        if (shaderPackState == ShaderPackState.ACTIVE
                && supportLevel == ShaderPackSupportLevel.NOT_APPLICABLE) {
            throw new IllegalArgumentException("An active shaderpack cannot be NOT_APPLICABLE");
        }
        if ((supportLevel == ShaderPackSupportLevel.FALLBACK_ADAPTED
                || supportLevel == ShaderPackSupportLevel.NATIVE_EXTENSION) && bridgeId.isBlank()) {
            throw new IllegalArgumentException("Adapted support requires a bridge id");
        }
    }

    public boolean hasVerifiedFlywheelBridge() {
        return supportLevel == ShaderPackSupportLevel.FALLBACK_ADAPTED
                || supportLevel == ShaderPackSupportLevel.NATIVE_EXTENSION;
    }
}
