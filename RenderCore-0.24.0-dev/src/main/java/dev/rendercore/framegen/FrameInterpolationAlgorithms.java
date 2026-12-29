package dev.rendercore.framegen;

import dev.rendercore.config.FrameGenerationMethod;

/** Creates built-in CPU interpolation prototypes for the selected method. */
public final class FrameInterpolationAlgorithms {
    private FrameInterpolationAlgorithms() { }

    public static FrameInterpolationAlgorithm create(FrameGenerationMethod method) {
        return switch (method) {
            case FRAME_BLEND -> new FrameBlendInterpolator();
            case MOTION_VECTORS -> new MotionVectorInterpolator();
            case OPTICAL_FLOW -> new OpticalFlowInterpolator();
        };
    }
}
