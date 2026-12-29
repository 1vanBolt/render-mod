package dev.rendercore.engine;

/**
 * Pure scheduling policy for an eventual Iris/shader shadow-map adapter.
 * This class does not hook Iris yet; it only centralizes the policy and makes it testable.
 */
public final class ShadowUpdateScheduler {
    private int interval = 2;
    private long lastRebuildFrame = Long.MIN_VALUE;
    private boolean forced = true;

    public synchronized void setInterval(int interval) {
        if (interval < 1 || interval > 8) {
            throw new IllegalArgumentException("Shadow interval must be between 1 and 8");
        }
        if (this.interval != interval) {
            this.interval = interval;
            this.forced = true;
        }
    }

    public synchronized void invalidate() {
        forced = true;
    }

    public synchronized boolean shouldRebuild(long frameIndex) {
        if (frameIndex < 0) throw new IllegalArgumentException("frameIndex must be non-negative");
        if (forced || lastRebuildFrame == Long.MIN_VALUE || frameIndex - lastRebuildFrame >= interval) {
            lastRebuildFrame = frameIndex;
            forced = false;
            return true;
        }
        return false;
    }

    public synchronized int getInterval() {
        return interval;
    }
}
