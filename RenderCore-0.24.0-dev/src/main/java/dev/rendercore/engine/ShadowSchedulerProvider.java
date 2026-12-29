package dev.rendercore.engine;

/** Provider contract for policies that decide when shader shadow maps are rebuilt. */
public interface ShadowSchedulerProvider extends ProviderDescriptor {
    default ProviderKind kind() { return ProviderKind.SHADOW_SCHEDULER; }
    boolean requiresShaderPack();
    boolean requiresCameraState();
    boolean invalidatesOnMovingCasters();
}
