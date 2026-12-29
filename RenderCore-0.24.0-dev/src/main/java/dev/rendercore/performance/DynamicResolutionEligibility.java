package dev.rendercore.performance;

/** Pure eligibility gate shared by the live scaler and dependency-free smoke tests. */
public final class DynamicResolutionEligibility {
    private DynamicResolutionEligibility() {
    }

    public static boolean isAvailable(boolean scalerHealthy,
                                      boolean noConflictingScaler,
                                      boolean irisAttachmentsReady,
                                      boolean noVanillaTransparencyChain,
                                      boolean mainTargetAvailable) {
        return scalerHealthy
                && noConflictingScaler
                && irisAttachmentsReady
                && noVanillaTransparencyChain
                && mainTargetAvailable;
    }

    /**
     * A native-scale frame caused by Dynamic Resolution suspension is not an
     * explicit request to clear the scaler's fail-closed state.
     */
    public static boolean shouldClearFailedClosed(boolean renderCoreEnabled,
                                                  boolean dynamicResolutionEnabled,
                                                  boolean nativeUpscalerPath,
                                                  boolean atNativeScale) {
        return !renderCoreEnabled
                || nativeUpscalerPath
                || (!dynamicResolutionEnabled && atNativeScale);
    }
}
