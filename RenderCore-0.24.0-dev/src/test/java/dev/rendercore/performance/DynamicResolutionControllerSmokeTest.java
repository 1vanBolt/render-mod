package dev.rendercore.performance;

public final class DynamicResolutionControllerSmokeTest {
    public static void main(String[] args) {
        warmUp();
        sustainedOverload();
        recoveryAndHysteresis();
        cooldown();
        clampsAndInvalidConfig();
        minimumScaleRoundsUp();
        disabledAndReset();
        eligibilityGuards();
        failedClosedResetGuards();
        System.out.println("DynamicResolutionControllerSmokeTest passed");
    }

    private static void warmUp() {
        DynamicResolutionController controller = newController();
        for (int i = 0; i < DynamicResolutionController.WARMUP_SAMPLES - 1; i++) {
            controller.recordFrameNanos(16_000_000L);
        }
        require(controller.getState() == DynamicResolutionController.State.WARMING_UP, "warm-up state");
        require(controller.getEffectiveScale() == 100, "no warm-up scale change");
        controller.recordFrameNanos(16_000_000L);
        require(controller.getState() == DynamicResolutionController.State.HOLDING, "warm-up completes to holding");
    }

    private static void sustainedOverload() {
        DynamicResolutionController controller = newController();
        for (int i = 0; i < DynamicResolutionController.WARMUP_SAMPLES - 1; i++) {
            controller.recordFrameNanos(30_000_000L);
        }
        for (int i = 0; i < 30; i++) controller.recordFrameNanos(30_000_000L);
        require(controller.getEffectiveScale() == 95, "sustained overload downscales");
        require(controller.getState() == DynamicResolutionController.State.DOWNSCALING, "downscale state");
    }

    private static void recoveryAndHysteresis() {
        DynamicResolutionController controller = newController();
        warm(controller, 30_000_000L);
        require(controller.getEffectiveScale() == 95, "precondition for recovery");
        for (int i = 0; i < 30; i++) controller.recordFrameNanos(10_000_000L);
        require(controller.getEffectiveScale() == 100, "hysteresis recovery gradually restores base");
        require(controller.getState() == DynamicResolutionController.State.RECOVERING, "recovering state");
    }

    private static void cooldown() {
        DynamicResolutionController controller = newController();
        for (int i = 0; i < DynamicResolutionController.WARMUP_SAMPLES - 1; i++) {
            controller.recordFrameNanos(30_000_000L);
        }
        for (int i = 0; i < 29; i++) controller.recordFrameNanos(30_000_000L);
        require(controller.getEffectiveScale() == 95, "cooldown downscale one step");
        controller.recordFrameNanos(30_000_000L);
        require(controller.getEffectiveScale() == 95, "cooldown prevents adjustment before full cooldown");
        controller.recordFrameNanos(30_000_000L);
        require(controller.getEffectiveScale() == 90, "cooldown permits next step");
    }

    private static void clampsAndInvalidConfig() {
        require(DynamicResolutionController.quantize(73) == 75, "invalid scale quantizes");
        require(DynamicResolutionController.quantize(1) == 25, "scale lower clamp");
        require(DynamicResolutionController.quantize(999) == 100, "scale upper clamp");
        require(DynamicResolutionController.normalizeMinimum(10, 75) == 25, "minimum lower clamp");
        require(DynamicResolutionController.normalizeMinimum(90, 75) == 75, "minimum cannot exceed base");

        DynamicResolutionController controller = newController();
        controller.configure(true, 75, 70, 60);
        warm(controller, 30_000_000L);
        for (int i = 0; i < 300; i++) controller.recordFrameNanos(30_000_000L);
        require(controller.getEffectiveScale() >= 70, "minimum scale clamp");
        require(controller.getEffectiveScale() <= 75, "base scale remains maximum");
    }

    private static void minimumScaleRoundsUp() {
        require(DynamicResolutionController.normalizeMinimum(26, 100) == 30,
                "minimum rounds upward to preserve the configured floor");
        require(DynamicResolutionController.normalizeMinimum(27, 75) == 30,
                "minimum rounds upward below a reduced base");
        require(DynamicResolutionController.normalizeMinimum(99, 100) == 100,
                "minimum rounds upward but never exceeds the base");
        require(DynamicResolutionController.normalizeMinimum(26, 25) == 25,
                "minimum remains bounded by the base");

        DynamicResolutionController controller = new DynamicResolutionController();
        controller.configure(true, 100, 26, 60);
        require(controller.snapshot().minimumScale() == 30,
                "controller snapshot exposes the normalized minimum");
        warm(controller, 30_000_000L);
        for (int i = 0; i < 600; i++) controller.recordFrameNanos(30_000_000L);
        require(controller.getEffectiveScale() == 30,
                "controller never downscales below the normalized minimum");
    }

    private static void disabledAndReset() {
        DynamicResolutionController controller = newController();
        warm(controller, 30_000_000L);
        controller.recordFrameNanos(30_000_000L);
        controller.resetToBase();
        require(controller.getEffectiveScale() == 100, "reset restores base");
        require(controller.getState() == DynamicResolutionController.State.DISABLED, "reset state");
        controller.configure(false, 75, 50, 60);
        require(controller.getEffectiveScale() == 75, "disable returns configured base");
        controller.configure(true, 75, 50, 60);
        controller.recordFrameNanos(30_000_000L);
        require(controller.getState() == DynamicResolutionController.State.WARMING_UP, "disabled reset restarts warm-up");
    }

    private static void eligibilityGuards() {
        require(DynamicResolutionEligibility.isAvailable(true, true, true, true, true),
                "all world-scaler prerequisites permit dynamic resolution");
        require(!DynamicResolutionEligibility.isAvailable(false, true, true, true, true),
                "failed-closed scaler blocks dynamic resolution");
        require(!DynamicResolutionEligibility.isAvailable(true, false, true, true, true),
                "conflicting scaler blocks dynamic resolution");
        require(!DynamicResolutionEligibility.isAvailable(true, true, false, true, true),
                "unverified Iris/DH attachments block dynamic resolution");
        require(!DynamicResolutionEligibility.isAvailable(true, true, true, false, true),
                "vanilla transparency chain blocks dynamic resolution");
        require(!DynamicResolutionEligibility.isAvailable(true, true, true, true, false),
                "missing or zero-sized main target blocks dynamic resolution");
    }

    private static void failedClosedResetGuards() {
        require(DynamicResolutionEligibility.shouldClearFailedClosed(false, true, false, false),
                "disabling RenderCore explicitly permits a later retry");
        require(DynamicResolutionEligibility.shouldClearFailedClosed(true, true, true, false),
                "explicitly selecting the native upscaler permits a later retry");
        require(DynamicResolutionEligibility.shouldClearFailedClosed(true, false, false, true),
                "disabling Dynamic Resolution at 100% permits a later retry");
        require(!DynamicResolutionEligibility.shouldClearFailedClosed(true, true, false, true),
                "Dynamic Resolution's temporary 100% reset must preserve fail-closed state");
        require(!DynamicResolutionEligibility.shouldClearFailedClosed(true, false, false, false),
                "an active scaled path must not clear fail-closed state");
    }

    private static DynamicResolutionController newController() {
        DynamicResolutionController controller = new DynamicResolutionController();
        controller.configure(true, 100, 50, 60);
        return controller;
    }

    private static void warm(DynamicResolutionController controller, long frameNanos) {
        for (int i = 0; i < DynamicResolutionController.WARMUP_SAMPLES; i++) {
            controller.recordFrameNanos(frameNanos);
        }
    }

    private static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError("Failed: " + label);
    }
}
