package dev.rendercore.performance;

/**
 * Dependency-free frame-time controller for transient world render scale.
 *
 * This class owns no configuration and performs no rendering or persistence.
 */
public final class DynamicResolutionController {
    public static final int WARMUP_SAMPLES = 30;
    public static final int COOLDOWN_FRAMES = 30;
    public static final int STEP_PERCENT = 5;

    public enum State {
        DISABLED,
        WARMING_UP,
        HOLDING,
        DOWNSCALING,
        RECOVERING
    }

    private final long[] ringNanos = new long[60];
    private int ringCursor;
    private int ringCount;
    private long ringTotalNanos;
    private int validSamples;
    private long emaNanos;
    private int frameCount;
    private int framesSinceScaleChange;
    private int effectiveScale;
    private int baseScale;
    private int minimumScale;
    private int targetFps;
    private boolean enabled;
    private State state = State.DISABLED;
    private State lastScaleAction = State.HOLDING;

    public synchronized void configure(boolean enabled, int baseScale, int minimumScale, int targetFps) {
        int previousBaseScale = this.baseScale;
        this.baseScale = quantize(clamp(baseScale, 25, 100));
        this.minimumScale = quantizeMinimum(minimumScale, this.baseScale);
        this.targetFps = clamp(targetFps, 20, 240);
        boolean wasEnabled = this.enabled;
        this.enabled = enabled;

        if (!enabled) {
            resetToBase();
            state = State.DISABLED;
            return;
        }
        if (!wasEnabled || effectiveScale < minimumScale || effectiveScale > baseScale) {
            reset();
            effectiveScale = baseScale;
            state = State.WARMING_UP;
            lastScaleAction = State.HOLDING;
        } else if (this.baseScale != previousBaseScale && effectiveScale > this.baseScale) {
            effectiveScale = this.baseScale;
            state = State.HOLDING;
        }
    }

    public synchronized void reset() {
        ringCursor = 0;
        ringCount = 0;
        ringTotalNanos = 0L;
        validSamples = 0;
        emaNanos = 0L;
        frameCount = 0;
        framesSinceScaleChange = COOLDOWN_FRAMES;
        effectiveScale = enabled ? baseScale : quantize(clamp(baseScale, 25, 100));
        state = enabled ? State.WARMING_UP : State.DISABLED;
        lastScaleAction = State.HOLDING;
    }

    public synchronized void resetToBase() {
        reset();
        effectiveScale = quantize(clamp(baseScale, 25, 100));
        validSamples = 0;
        ringCursor = 0;
        ringCount = 0;
        ringTotalNanos = 0L;
        emaNanos = 0L;
        frameCount = 0;
        framesSinceScaleChange = COOLDOWN_FRAMES;
        state = State.DISABLED;
        lastScaleAction = State.HOLDING;
    }

    public synchronized void suspend() {
        enabled = false;
        resetToBase();
    }

    public synchronized int recordFrameNanos(long frameNanos) {
        if (!enabled) {
            state = State.DISABLED;
            return effectiveScale;
        }
        if (frameNanos < 1_000_000L || frameNanos > 2_000_000_000L) {
            return effectiveScale;
        }

        validSamples++;
        frameCount++;
        framesSinceScaleChange++;

        if (ringCount < ringNanos.length) {
            ringCount++;
        } else {
            ringTotalNanos -= ringNanos[ringCursor];
        }
        ringNanos[ringCursor] = frameNanos;
        ringTotalNanos += frameNanos;
        ringCursor = (ringCursor + 1) % ringNanos.length;

        if (emaNanos == 0L) {
            emaNanos = frameNanos;
        } else {
            emaNanos = emaNanos + ((frameNanos - emaNanos) * 15L / 100L);
        }

        if (validSamples < WARMUP_SAMPLES) {
            state = State.WARMING_UP;
            return effectiveScale;
        }

        long rollingAverageNanos = ringTotalNanos / ringCount;
        long stableNanos = (emaNanos * 70L + rollingAverageNanos * 30L) / 100L;
        double targetNanos = 1_000_000_000.0 / targetFps;
        if (framesSinceScaleChange < COOLDOWN_FRAMES) {
            state = lastScaleAction;
            return effectiveScale;
        }

        if (stableNanos > targetNanos * 1.10 && effectiveScale > minimumScale) {
            effectiveScale = quantize(clamp(effectiveScale - STEP_PERCENT, minimumScale, baseScale));
            framesSinceScaleChange = 0;
            state = State.DOWNSCALING;
            lastScaleAction = State.DOWNSCALING;
            return effectiveScale;
        }
        if (stableNanos < targetNanos * 0.90 && effectiveScale < baseScale) {
            effectiveScale = quantize(clamp(effectiveScale + STEP_PERCENT, minimumScale, baseScale));
            framesSinceScaleChange = 0;
            state = State.RECOVERING;
            lastScaleAction = State.RECOVERING;
            return effectiveScale;
        }
        state = State.HOLDING;
        lastScaleAction = State.HOLDING;
        return effectiveScale;
    }

    public synchronized Snapshot snapshot() {
        long rollingAverageNanos = ringCount == 0 ? 0L : ringTotalNanos / ringCount;
        long stableNanos = emaNanos == 0L
                ? rollingAverageNanos
                : (emaNanos * 70L + rollingAverageNanos * 30L) / 100L;
        return new Snapshot(effectiveScale, state, validSamples, stableNanos, targetFps, minimumScale, baseScale);
    }

    public synchronized int getEffectiveScale() {
        return effectiveScale;
    }

    public synchronized State getState() {
        return state;
    }

    public static int quantize(int scale) {
        int clamped = clamp(scale, 25, 100);
        return Math.round(clamped / 5.0f) * 5;
    }

    public static int normalizeMinimum(int minimumScale, int baseScale) {
        return quantizeMinimum(minimumScale, baseScale);
    }

    /**
     * Minimum scale is a lower bound, so quantize it upward rather than to the
     * nearest step. Rounding 27% down to 25% would violate the user's configured
     * minimum and let the controller render below the requested quality floor.
     */
    private static int quantizeMinimum(int minimumScale, int baseScale) {
        int base = quantize(baseScale);
        int clamped = clamp(minimumScale, 25, base);
        int roundedUp = ((clamped + 4) / 5) * 5;
        return Math.min(base, roundedUp);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    public record Snapshot(
            int effectiveScale,
            State state,
            int validSamples,
            long stableFrameNanos,
            int targetFps,
            int minimumScale,
            int baseScale) {

        public double stableFrameMs() {
            return stableFrameNanos / 1_000_000.0;
        }
    }
}
