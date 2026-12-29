package dev.rendercore.engine.capability;

/** Dependency-free checks for fail-closed Iris/Flywheel capability reporting. */
public final class ShaderPackCapabilitySmokeTest {
    private ShaderPackCapabilitySmokeTest() {}

    public static void main(String[] args) {
        ShaderPackCapabilityReport noPack = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.NONE, true, null);
        require(noPack.supportLevel() == ShaderPackSupportLevel.NOT_APPLICABLE,
                "No shaderpack must not require a bridge");

        ShaderPackCapabilityReport unknown = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.UNKNOWN, true, null);
        require(unknown.supportLevel() == ShaderPackSupportLevel.UNKNOWN,
                "Unknown shaderpack state must remain unknown");

        ShaderPackCapabilityReport noFlywheel = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.ACTIVE, false, null);
        require(noFlywheel.supportLevel() == ShaderPackSupportLevel.FLYWHEEL_ABSENT,
                "An active shaderpack without Flywheel must use the dedicated absence state");
        require(noFlywheel.reason().contains("not installed"),
                "No-Flywheel report must explain why bridge evaluation was skipped");
        require(!noFlywheel.hasVerifiedFlywheelBridge(),
                "Flywheel absence must not imply a verified bridge");

        ShaderPackCapabilityReport noBridge = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.ACTIVE, true, null);
        require(noBridge.supportLevel() == ShaderPackSupportLevel.COEXISTENCE_ONLY,
                "Mod presence alone must not claim a verified bridge");
        require(!noBridge.hasVerifiedFlywheelBridge(),
                "Coexistence-only mode must not report a verified bridge");

        ShaderPackBridgeEvidence missingMeshGate = new ShaderPackBridgeEvidence(
                "test.bridge", ShaderPackSupportLevel.FALLBACK_ADAPTED,
                true, true, true, false, true, true, "");
        ShaderPackCapabilityReport rejected = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.ACTIVE, true, missingMeshGate);
        require(rejected.supportLevel() == ShaderPackSupportLevel.COEXISTENCE_ONLY,
                "A missing mesh-format gate must fail closed");
        require(rejected.reason().contains("mesh format"),
                "Rejected bridge must explain the first missing gate");

        ShaderPackBridgeEvidence failedCompile = new ShaderPackBridgeEvidence(
                "test.bridge", ShaderPackSupportLevel.NATIVE_EXTENSION,
                true, true, true, true, true, true, "Shader program compilation failed");
        ShaderPackCapabilityReport compileFailure = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.ACTIVE, true, failedCompile);
        require(compileFailure.supportLevel() == ShaderPackSupportLevel.COEXISTENCE_ONLY,
                "Explicit bridge failure must fail closed");
        require(compileFailure.reason().contains("compilation failed"),
                "Bridge failure reason must be preserved");

        ShaderPackBridgeEvidence fallbackEvidence = verifiedEvidence(
                ShaderPackSupportLevel.FALLBACK_ADAPTED);
        ShaderPackCapabilityReport fallback = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.ACTIVE, true, fallbackEvidence);
        require(fallback.supportLevel() == ShaderPackSupportLevel.FALLBACK_ADAPTED,
                "All verified gates may report fallback-adapted support");
        require(fallback.hasVerifiedFlywheelBridge(),
                "Fallback-adapted mode must identify a verified bridge");

        ShaderPackBridgeEvidence nativeEvidence = verifiedEvidence(
                ShaderPackSupportLevel.NATIVE_EXTENSION);
        ShaderPackCapabilityReport nativeSupport = ShaderPackCapabilityResolver.resolve(
                ShaderPackState.ACTIVE, true, nativeEvidence);
        require(nativeSupport.supportLevel() == ShaderPackSupportLevel.NATIVE_EXTENSION,
                "All verified gates may report native-extension support");

        ShaderPackRuntimeDiagnostics runtime = new ShaderPackRuntimeDiagnostics(
                true, true, ShaderPackCapabilityResolver.resolve(ShaderPackState.UNKNOWN, true, null));
        require(runtime.capabilityReport().shaderPackState() == ShaderPackState.UNKNOWN,
                "Runtime inventory must not infer active-pack state without an Iris adapter");
        require(runtime.format().contains("shaderpackState=UNKNOWN"),
                "Runtime inventory must expose the unresolved active-pack state");

        ShaderPackRuntimeDiagnostics discoveryFailure = ShaderPackRuntimeDiagnostics.discoveryUnavailable();
        require(discoveryFailure.capabilityReport().shaderPackState() == ShaderPackState.UNKNOWN,
                "Failed mod discovery must not be reported as no active shaderpack");
        require(discoveryFailure.capabilityReport().reason().contains("discovery unavailable"),
                "Failed discovery must expose its reason");

        System.out.println("PASS | shaderpack capability fail-closed cases=11");
    }

    private static ShaderPackBridgeEvidence verifiedEvidence(ShaderPackSupportLevel level) {
        return new ShaderPackBridgeEvidence("test.bridge", level,
                true, true, true, true, true, true, "");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
