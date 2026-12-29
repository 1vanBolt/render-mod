package dev.rendercore.performance;

/** Pure eligibility gate shared by the live scaler and dependency-free smoke tests. */
public final class DynamicResolutionEligibility {
    private DynamicResolutionEligibility() {
    }

    public static boolean isAvailable(boolean scalerHealthy,
                                      boolean noConflictingScaler,
                                      boolean irisAttachmentsReady,
                                      boolean noVanillaTransparencyChain) {
        return scalerHealthy
                && noConflictingScaler
                && irisAttachmentsReady
                && noVanillaTransparencyChain;
    }
}
