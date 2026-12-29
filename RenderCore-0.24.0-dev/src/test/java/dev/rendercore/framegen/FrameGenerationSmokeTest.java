package dev.rendercore.framegen;

import dev.rendercore.config.FrameGenerationMethod;
import dev.rendercore.config.FrameGenerationMode;

import java.util.Arrays;
import java.util.List;

/** Dependency-free smoke test run by Gradle's check task. */
public final class FrameGenerationSmokeTest {
    public static void main(String[] args) {
        int[] previous = {0xFF000000, 0xFFFF0000};
        int[] current = {0xFFFFFFFF, 0xFF0000FF};
        int[] previousBefore = previous.clone();
        int[] currentBefore = current.clone();
        FramePair pair = new FramePair(2, 1, previous, current, null);

        FrameBlendInterpolator blend = new FrameBlendInterpolator();
        int[] middle = blend.interpolate(pair, 0.5f);
        require(middle[0] == 0xFF808080, "midpoint black/white blend should be opaque gray");
        require(middle[1] == 0xFF800080, "midpoint red/blue blend should be opaque purple");
        require(Arrays.equals(previous, previousBefore), "previous input must not be mutated");
        require(Arrays.equals(current, currentBefore), "current input must not be mutated");
        require(Arrays.equals(blend.interpolate(pair, 0.0f), previous), "position 0 must match previous");
        require(Arrays.equals(blend.interpolate(pair, 1.0f), current), "position 1 must match current");

        FrameGenerationPipeline blendPipeline = new FrameGenerationPipeline(FrameGenerationMethod.FRAME_BLEND);
        List<int[]> x3 = blendPipeline.generate(previous, current, 2, 1, FrameGenerationMode.X3);
        require(x3.size() == 2, "3x must create two intermediate frames");
        require(x3.get(0)[0] == 0xFF555555, "first 3x frame must be at one-third blend");
        require(x3.get(1)[0] == 0xFFAAAAAA, "second 3x frame must be at two-thirds blend");
        require(blendPipeline.generate(previous, current, 2, 1, FrameGenerationMode.OFF).isEmpty(), "off must create no frames");
        expectIllegalArgument(() -> blendPipeline.generate(previous, current, 2, 1, 1));

        float[] zeroMotion = new float[2];
        MotionVectorField field = new MotionVectorField(2, 1, zeroMotion, zeroMotion);
        FrameGenerationPipeline vectorPipeline = new FrameGenerationPipeline(FrameGenerationMethod.MOTION_VECTORS);
        int[] vectorFrame = vectorPipeline.generate(previous, previous, 2, 1, FrameGenerationMode.X2, field).get(0);
        require(Arrays.equals(vectorFrame, previous), "zero motion should preserve a static frame");
        expectIllegalArgument(() -> vectorPipeline.generate(previous, current, 2, 1, FrameGenerationMode.X2));

        int[] movingBefore = {0xFF000000, 0xFFFF0000, 0xFF000000};
        int[] movingAfter = {0xFF000000, 0xFF000000, 0xFFFF0000};
        float[] movingX = {0.0f, 1.0f, 0.0f};
        float[] movingY = {0.0f, 0.0f, 0.0f};
        MotionVectorField movingField = new MotionVectorField(3, 1, movingX, movingY);
        int[] motionMidpoint = vectorPipeline.generate(movingBefore, movingAfter, 3, 1,
                FrameGenerationMode.X2, movingField).get(0);
        require(motionMidpoint[1] == 0xFF800000 && motionMidpoint[2] == 0xFF800000,
                "motion vectors should place a moving pixel between its two source positions");

        FrameGenerationPipeline opticalFlowPipeline = new FrameGenerationPipeline(FrameGenerationMethod.OPTICAL_FLOW);
        int[] opticalFrame = opticalFlowPipeline.generate(previous, previous, 2, 1, FrameGenerationMode.X2).get(0);
        require(Arrays.equals(opticalFrame, previous), "optical flow should preserve identical frames");

        int width = 24;
        int height = 12;
        int[] objectBefore = new int[width * height];
        int[] objectAfter = new int[width * height];
        for (int y = 3; y < 9; y++) {
            for (int x = 3; x < 7; x++) objectBefore[y * width + x] = 0xFFFFFFFF;
            for (int x = 4; x < 8; x++) objectAfter[y * width + x] = 0xFFFFFFFF;
        }
        MotionVectorField estimated = new BlockMatchingOpticalFlowEstimator(12, 4, 1)
                .estimate(new FramePair(width, height, objectBefore, objectAfter, null));
        require(Math.abs(estimated.xAt(5 * width + 5) - 1.0f) < 0.01f,
                "optical flow should detect a one-pixel horizontal translation");
    }

    private static void expectIllegalArgument(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
