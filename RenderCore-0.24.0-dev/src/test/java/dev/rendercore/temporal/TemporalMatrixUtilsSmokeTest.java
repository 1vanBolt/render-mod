package dev.rendercore.temporal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Dependency-free verification of temporal view-projection composition and inversion. */
public final class TemporalMatrixUtilsSmokeTest {
    private TemporalMatrixUtilsSmokeTest() { }

    public static void main(String[] args) {
        float[] identity = identity();
        float[] projection = conventionalProjection();
        float[] translatedView = identity();
        translatedView[12] = -1.0f;

        TemporalFrameTracker tracker = new TemporalFrameTracker();
        tracker.record(sample(1_000_000_000L, 0.0, identity, projection));
        tracker.record(sample(1_016_666_667L, 1.0, translatedView, projection));
        TemporalFrameTracker.Snapshot snapshot = tracker.snapshot();
        require(snapshot.metadataHistoryValid(), "two continuous camera samples should form history");

        TemporalMatrixUtils.Bundle matrices = TemporalMatrixUtils.build(snapshot);
        require(matrices != null, "valid matrices should produce reprojection transforms");
        float[] currentViewProjection = TemporalMatrixUtils.multiply(projection, translatedView);
        float[] identityCheck = TemporalMatrixUtils.multiply(currentViewProjection,
                matrices.inverseCurrentViewProjection());
        assertMatrixNear(identity(), identityCheck, 1.0e-5f, "current VP inverse");
        assertMatrixNear(projection, matrices.previousViewProjection(), 1.0e-5f, "previous VP");

        verifyCameraReprojection(matrices, currentViewProjection, projection);
        verifyRotatedCameraReprojection(projection);
        verifyTemporalShaderRejectsNonFiniteSamples();
        verifyOpticalFlowShaderRejectsNonFiniteSamples();
        verifyCameraMotionShaderRejectsNonFiniteDepthAndProjection();
        verifyTemporalMotionThresholdsUseInputResolution();

        TemporalFrameTracker projectionResetTracker = new TemporalFrameTracker();
        projectionResetTracker.record(sample(4_000_000_000L, 0.0, identity, projection));
        projectionResetTracker.record(sample(4_016_666_667L, 0.1, translatedView, projection));
        float[] sprintProjection = projection.clone();
        sprintProjection[0] *= 0.94f;
        projectionResetTracker.record(sample(4_033_333_334L, 0.2, translatedView, sprintProjection));
        TemporalFrameTracker.Snapshot projectionReset = projectionResetTracker.snapshot();
        require(!projectionReset.metadataHistoryValid(),
                "a sprint/FOV projection change must still invalidate temporal blending");
        require(TemporalMatrixUtils.build(projectionReset) == null,
                "normal temporal reprojection must reject a projection reset");
        require(TemporalMatrixUtils.buildForDebug(projectionReset) != null,
                "camera-vector diagnostics must remain available across a projection-only reset");

        TemporalFrameTracker resizeResetTracker = new TemporalFrameTracker();
        resizeResetTracker.record(sample(5_000_000_000L, 0.0, identity, projection));
        resizeResetTracker.record(sample(5_016_666_667L, 0.1, translatedView, projection));
        resizeResetTracker.record(new TemporalFrameTracker.FrameSample(5_033_333_334L, 640, 360,
                "minecraft:overworld", 0.2, 64.0, 0.0, 0.0f, 0.0f, 1, 2, 0,
                0x11L, 0x22L, translatedView, projection));
        require(TemporalMatrixUtils.buildForDebug(resizeResetTracker.snapshot()) == null,
                "debug vectors must not bridge framebuffer resize resets");

        tracker.record(sample(1_033_333_334L, 40.0, identity, projection));
        require(!tracker.snapshot().metadataHistoryValid(), "teleport must invalidate temporal history");
        require(TemporalMatrixUtils.build(tracker.snapshot()) == null,
                "invalidated history must not produce reprojection matrices");

        float[] reversedDepthProjection = conventionalProjection();
        reversedDepthProjection[10] = 1.0002f;
        reversedDepthProjection[14] = 0.20002f;
        TemporalFrameTracker reversedTracker = new TemporalFrameTracker();
        reversedTracker.record(sample(2_000_000_000L, 0.0, identity, reversedDepthProjection));
        reversedTracker.record(sample(2_016_666_667L, 0.1, identity, reversedDepthProjection));
        require(TemporalMatrixUtils.build(reversedTracker.snapshot()) == null,
                "reversed-Z projection must fail closed instead of sampling depth incorrectly");
        require(TemporalMatrixUtils.invert(new float[16]) == null,
                "singular view-projection matrices must fail closed");
        System.out.println("TemporalMatrixUtilsSmokeTest: PASS");
    }

    /**
     * Guards against regressions where NaN/Inf depth, motion, or history samples
     * enter the reprojection math and poison an otherwise valid output frame.
     */
    private static void verifyTemporalShaderRejectsNonFiniteSamples() {
        String resource = "assets/rendercore/shaders/upscale/temporal_reproject.fsh";
        try (InputStream stream = TemporalMatrixUtilsSmokeTest.class.getClassLoader().getResourceAsStream(resource)) {
            require(stream != null, "temporal reprojection shader resource must be packaged");
            String shader = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            require(shader.contains("isnan(value)") && shader.contains("isinf(value)"),
                    "temporal shader must define finite-value guards");
            require(shader.contains("!finiteFloat(currentDepth)") && shader.contains("!finiteVec4(cameraMotion)"),
                    "invalid current depth/motion must fall back to current color");
            require(shader.contains("!finiteFloat(observedPreviousDepth)"),
                    "invalid history depth must be rejected");
            require(shader.contains("!finiteVec3(sampledHistory)"),
                    "invalid history color must be rejected");
            require(shader.contains("finiteVec4(flowMotion)"),
                    "invalid optical-flow vectors must not be selected");
            require(shader.indexOf("if (MotionVectorDebugMode != 0)")
                            < shader.indexOf("if (HistoryValid == 0)"),
                    "vector debug output must run before temporal history blending is gated");
        } catch (IOException exception) {
            throw new AssertionError("Could not read temporal shader resource", exception);
        }
    }

    /** Optical-flow matching must discard invalid camera vectors and color costs. */
    private static void verifyOpticalFlowShaderRejectsNonFiniteSamples() {
        String resource = "assets/rendercore/shaders/upscale/optical_flow_blockmatch.fsh";
        try (InputStream stream = TemporalMatrixUtilsSmokeTest.class.getClassLoader().getResourceAsStream(resource)) {
            require(stream != null, "optical-flow shader resource must be packaged");
            String shader = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            require(shader.contains("isnan(value)") && shader.contains("isinf(value)"),
                    "optical-flow shader must define finite-value guards");
            require(shader.contains("!finiteVec4(cameraMotion)"),
                    "invalid camera seed vectors must not enter block matching");
            require(shader.contains("!finiteFloat(c0)") && shader.contains("!finiteFloat(c4)"),
                    "invalid current patch luminance must be rejected");
            require(shader.contains("!finiteFloat(cost)") && shader.contains("!finiteFloat(reverseCost)"),
                    "invalid forward/reverse match costs must be rejected");
        } catch (IOException exception) {
            throw new AssertionError("Could not read optical-flow shader resource", exception);
        }
    }

    /** Camera reprojection must reject invalid depth and non-finite projected coordinates. */
    private static void verifyCameraMotionShaderRejectsNonFiniteDepthAndProjection() {
        String resource = "assets/rendercore/shaders/upscale/camera_motion_vectors.fsh";
        try (InputStream stream = TemporalMatrixUtilsSmokeTest.class.getClassLoader().getResourceAsStream(resource)) {
            require(stream != null, "camera motion-vector shader resource must be packaged");
            String shader = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            require(shader.contains("isnan(value)") && shader.contains("isinf(value)"),
                    "camera motion-vector shader must define finite-value guards");
            require(shader.contains("!finiteFloat(currentDepth)"),
                    "non-finite depth must not enter world-position reconstruction");
            require(shader.contains("!finiteVec4(worldPosition)") && shader.contains("!finiteVec4(previousClip)"),
                    "non-finite projected positions must produce invalid vectors");
        } catch (IOException exception) {
            throw new AssertionError("Could not read camera motion-vector shader resource", exception);
        }
    }

    /** Motion thresholds are measured in source pixels because vectors use source-normalized UVs. */
    private static void verifyTemporalMotionThresholdsUseInputResolution() {
        String resource = "assets/rendercore/shaders/upscale/temporal_reproject.fsh";
        try (InputStream stream = TemporalMatrixUtilsSmokeTest.class.getClassLoader().getResourceAsStream(resource)) {
            require(stream != null, "temporal reprojection shader resource must be packaged");
            String shader = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            require(shader.contains("(flowMotion.xy - cameraMotion.xy) * vec2(inputSize)"),
                    "flow-vs-camera displacement must use source resolution");
            require(shader.contains("length(motion.xy * vec2(inputSize))"),
                    "motion rejection must use source-resolution pixel displacement");
        } catch (IOException exception) {
            throw new AssertionError("Could not read temporal reprojection shader resource", exception);
        }
    }

    /**
     * Exercises the exact convention used by the GPU pass:
     * current depth -> inverse current VP -> world -> previous VP.
     * A camera translated one world unit to the right must move a static
     * world point one unit left in current clip space and reproject it back
     * to its previous-frame UV/depth.
     */
    private static void verifyCameraReprojection(TemporalMatrixUtils.Bundle matrices,
                                                 float[] currentViewProjection,
                                                 float[] previousViewProjection) {
        float[] world = {0.0f, 0.0f, -5.0f, 1.0f};
        float[] currentClip = transform(currentViewProjection, world);
        float currentDepth = (currentClip[2] / currentClip[3]) * 0.5f + 0.5f;
        float[] currentClipFromDepth = {
                currentClip[0] / currentClip[3],
                currentClip[1] / currentClip[3],
                currentDepth * 2.0f - 1.0f,
                1.0f
        };
        float[] reconstructedWorld = transform(matrices.inverseCurrentViewProjection(), currentClipFromDepth);
        divideByW(reconstructedWorld);
        assertVectorNear(world, reconstructedWorld, 1.0e-4f, "depth unprojection");

        float[] previousClip = transform(matrices.previousViewProjection(), reconstructedWorld);
        divideByW(previousClip);
        float expectedPreviousU = previousClip[0] * 0.5f + 0.5f;
        float expectedPreviousV = previousClip[1] * 0.5f + 0.5f;
        float currentU = currentClip[0] / currentClip[3] * 0.5f + 0.5f;
        float currentV = currentClip[1] / currentClip[3] * 0.5f + 0.5f;
        require(expectedPreviousU > currentU,
                "rightward camera translation should produce positive previousUV-currentUV X motion");
        require(Math.abs(expectedPreviousV - currentV) < 1.0e-5f,
                "horizontal camera translation must not introduce vertical reprojection motion");
        require(expectedPreviousU >= 0.0f && expectedPreviousU <= 1.0f
                        && expectedPreviousV >= 0.0f && expectedPreviousV <= 1.0f,
                "reprojected static point should remain inside the previous frame");
        require(Math.abs(previousClip[2] * 0.5f + 0.5f - 0.980098f) < 1.0e-4f,
                "previous depth should follow conventional OpenGL [0,1] mapping");
    }

    /**
     * Exercises reprojection with simultaneous camera rotation and translation.
     * The simple translation-only case above cannot catch all matrix-order,
     * rotation-sign, or homogeneous-coordinate regressions.
     */
    private static void verifyRotatedCameraReprojection(float[] projection) {
        float angle = (float) Math.toRadians(17.0);
        float cosine = (float) Math.cos(angle);
        float sine = (float) Math.sin(angle);
        float[] currentView = identity();
        currentView[0] = cosine;
        currentView[2] = -sine;
        currentView[8] = sine;
        currentView[10] = cosine;
        currentView[12] = -0.75f;
        currentView[13] = 0.25f;
        currentView[14] = 0.5f;

        TemporalFrameTracker tracker = new TemporalFrameTracker();
        tracker.record(sample(3_000_000_000L, 0.0, identity(), projection));
        tracker.record(sample(3_016_666_667L, 0.1, currentView, projection));
        TemporalFrameTracker.Snapshot snapshot = tracker.snapshot();
        require(snapshot.metadataHistoryValid(), "small rotated camera motion should preserve metadata history");

        TemporalMatrixUtils.Bundle bundle = TemporalMatrixUtils.build(snapshot);
        require(bundle != null, "rotated camera matrices should produce reprojection transforms");
        float[] currentViewProjection = TemporalMatrixUtils.multiply(projection, currentView);
        float[] inverseCheck = TemporalMatrixUtils.multiply(currentViewProjection,
                bundle.inverseCurrentViewProjection());
        assertMatrixNear(identity(), inverseCheck, 2.0e-5f, "rotated current VP inverse");

        float[] world = {1.1f, 0.3f, -6.0f, 1.0f};
        float[] currentClip = transform(currentViewProjection, world);
        float currentDepth = currentClip[2] / currentClip[3] * 0.5f + 0.5f;
        float[] clipFromDepth = {
                currentClip[0] / currentClip[3],
                currentClip[1] / currentClip[3],
                currentDepth * 2.0f - 1.0f,
                1.0f
        };
        float[] reconstructedWorld = transform(bundle.inverseCurrentViewProjection(), clipFromDepth);
        divideByW(reconstructedWorld);
        assertVectorNear(world, reconstructedWorld, 2.0e-4f, "rotated-camera depth unprojection");

        float[] previousClip = transform(bundle.previousViewProjection(), reconstructedWorld);
        divideByW(previousClip);
        float expectedPreviousU = previousClip[0] * 0.5f + 0.5f;
        float expectedPreviousV = previousClip[1] * 0.5f + 0.5f;
        float expectedPreviousDepth = previousClip[2] * 0.5f + 0.5f;
        require(Float.isFinite(expectedPreviousU) && Float.isFinite(expectedPreviousV)
                        && Float.isFinite(expectedPreviousDepth),
                "rotated-camera reprojection must produce finite UV/depth values");
        require(expectedPreviousU >= 0.0f && expectedPreviousU <= 1.0f
                        && expectedPreviousV >= 0.0f && expectedPreviousV <= 1.0f,
                "rotated-camera static point should remain inside the previous frame");
        require(expectedPreviousDepth > 0.0f && expectedPreviousDepth < 1.0f,
                "rotated-camera previous depth should remain in conventional OpenGL range");
    }

    /** Multiplies a column-major 4x4 matrix by a column vector. */
    private static float[] transform(float[] matrix, float[] vector) {
        float[] result = new float[4];
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 4; column++) {
                result[row] += matrix[column * 4 + row] * vector[column];
            }
        }
        return result;
    }

    private static void divideByW(float[] vector) {
        require(Math.abs(vector[3]) > 1.0e-7f, "homogeneous coordinate W must be non-zero");
        float inverseW = 1.0f / vector[3];
        for (int i = 0; i < 4; i++) vector[i] *= inverseW;
    }

    private static void assertVectorNear(float[] expected, float[] actual, float tolerance, String label) {
        for (int i = 0; i < 3; i++) {
            if (Math.abs(expected[i] - actual[i]) > tolerance) {
                throw new AssertionError(label + " differs at " + i + ": expected=" + expected[i] + ", actual=" + actual[i]);
            }
        }
    }

    private static TemporalFrameTracker.FrameSample sample(long time, double cameraX, float[] view, float[] projection) {
        return new TemporalFrameTracker.FrameSample(time, 1280, 720, "minecraft:overworld",
                cameraX, 64.0, 0.0, 0.0f, 0.0f, 1, 2, 0,
                TemporalFrameTracker.matrixHash(view), TemporalFrameTracker.matrixHash(projection),
                view, projection);
    }

    private static float[] conventionalProjection() {
        float[] matrix = new float[16];
        matrix[0] = matrix[5] = 1.0f;
        matrix[10] = -1.0002f;
        matrix[14] = -0.20002f;
        matrix[11] = -1.0f;
        return matrix;
    }

    private static float[] identity() {
        float[] matrix = new float[16];
        matrix[0] = matrix[5] = matrix[10] = matrix[15] = 1.0f;
        return matrix;
    }

    private static void assertMatrixNear(float[] expected, float[] actual, float tolerance, String label) {
        for (int i = 0; i < 16; i++) {
            if (Math.abs(expected[i] - actual[i]) > tolerance) {
                throw new AssertionError(label + " differs at " + i + ": expected=" + expected[i] + ", actual=" + actual[i]);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
