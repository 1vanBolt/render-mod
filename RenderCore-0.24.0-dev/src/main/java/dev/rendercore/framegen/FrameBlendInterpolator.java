package dev.rendercore.framegen;

/**
 * Simple pixel blending. Moving objects can appear doubled/ghosted.
 * This CPU algorithm is standalone and is not connected to Minecraft rendering yet.
 */
public final class FrameBlendInterpolator implements FrameInterpolationAlgorithm {
    @Override
    public String id() {
        return "rendercore:frame_blend";
    }

    @Override
    public int[] interpolate(FramePair frames, float position) {
        validatePosition(position);
        int[] previous = frames.previousArgb();
        int[] current = frames.currentArgb();
        int[] output = new int[previous.length];
        float inverse = 1.0f - position;
        for (int i = 0; i < previous.length; i++) {
            output[i] = blendArgb(previous[i], current[i], inverse, position);
        }
        return output;
    }

    static int blendArgb(int previous, int current, float inverse, float position) {
        int alpha = blendChannel((previous >>> 24) & 0xFF, (current >>> 24) & 0xFF, inverse, position);
        int red   = blendChannel((previous >>> 16) & 0xFF, (current >>> 16) & 0xFF, inverse, position);
        int green = blendChannel((previous >>> 8) & 0xFF, (current >>> 8) & 0xFF, inverse, position);
        int blue  = blendChannel(previous & 0xFF, current & 0xFF, inverse, position);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    static int blendChannel(int previous, int current, float inverse, float position) {
        return Math.max(0, Math.min(255, Math.round(previous * inverse + current * position)));
    }

    static void validatePosition(float position) {
        if (!Float.isFinite(position) || position < 0.0f || position > 1.0f) {
            throw new IllegalArgumentException("Interpolation position must be within [0, 1]");
        }
    }
}
