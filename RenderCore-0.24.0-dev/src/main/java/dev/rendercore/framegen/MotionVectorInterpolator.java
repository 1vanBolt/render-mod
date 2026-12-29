package dev.rendercore.framegen;

/**
 * Motion-compensated interpolation using a dense previous-to-current pixel-motion field.
 * Motion vectors must be supplied by a renderer adapter; this class does not invent them.
 */
public final class MotionVectorInterpolator implements FrameInterpolationAlgorithm {
    @Override
    public String id() {
        return "rendercore:motion_vectors";
    }

    @Override
    public int[] interpolate(FramePair frames, float position) {
        FrameBlendInterpolator.validatePosition(position);
        MotionVectorField motion = frames.motionVectors();
        if (motion == null) {
            throw new IllegalArgumentException("Motion-vector interpolation requires a motion field");
        }

        int width = frames.width();
        int height = frames.height();
        int[] previous = frames.previousArgb();
        int[] current = frames.currentArgb();
        int[] output = new int[previous.length];
        float inverse = 1.0f - position;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                float dx = motion.xAt(index);
                float dy = motion.yAt(index);
                int fromPrevious = sampleBilinear(previous, width, height,
                        x - position * dx, y - position * dy);
                int fromCurrent = sampleBilinear(current, width, height,
                        x + inverse * dx, y + inverse * dy);
                output[index] = FrameBlendInterpolator.blendArgb(fromPrevious, fromCurrent, inverse, position);
            }
        }
        return output;
    }

    static int sampleBilinear(int[] image, int width, int height, float x, float y) {
        x = Math.max(0.0f, Math.min(width - 1.0f, x));
        y = Math.max(0.0f, Math.min(height - 1.0f, y));
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        int x1 = Math.min(width - 1, x0 + 1);
        int y1 = Math.min(height - 1, y0 + 1);
        float fx = x - x0;
        float fy = y - y0;

        int c00 = image[y0 * width + x0];
        int c10 = image[y0 * width + x1];
        int c01 = image[y1 * width + x0];
        int c11 = image[y1 * width + x1];
        return bilinearArgb(c00, c10, c01, c11, fx, fy);
    }

    private static int bilinearArgb(int c00, int c10, int c01, int c11, float fx, float fy) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            float top = channel(c00, shift) * (1.0f - fx) + channel(c10, shift) * fx;
            float bottom = channel(c01, shift) * (1.0f - fx) + channel(c11, shift) * fx;
            int value = Math.max(0, Math.min(255, Math.round(top * (1.0f - fy) + bottom * fy)));
            result |= value << shift;
        }
        return result;
    }

    private static int channel(int argb, int shift) {
        return (argb >>> shift) & 0xFF;
    }
}
