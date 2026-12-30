package dev.rendercore.framegen;

/**
 * Pure frame interpolation contract. Inputs and output use packed 8-bit ARGB pixels.
 * Implementations must not retain or mutate either input array.
 */
public interface FrameInterpolationAlgorithm {
    String id();

    /** Creates reusable per-pair state, such as an optical-flow field, before producing intermediates. */
    default Prepared prepare(FramePair frames) {
        return position -> interpolate(frames, position);
    }

    /** Creates one intermediate image at a position in [0, 1] between the two source frames. */
    int[] interpolate(FramePair frames, float position);

    @FunctionalInterface
    interface Prepared {
        int[] interpolate(float position);
    }
}
