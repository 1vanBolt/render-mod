package dev.rendercore.engine.flywheel;

import java.util.Map;
import java.util.Objects;

/**
 * Composes the isolated AST passes into one fail-closed Flywheel/Iris vertex
 * source transformation.
 *
 * <p>This is a pure source adapter. The Iris input must be JCPP-expanded but still
 * pre-Iris-TransformPatcher, with legacy built-ins intact. The Flywheel template
 * must be preprocessed for the active program. This class does not invoke Iris/JCPP
 * preprocessing, compile or link GLSL, create an Iris ShaderInstance, bind GL state,
 * or register a Flywheel backend.</p>
 */
public final class FlywheelIrisVertexSourcePipeline {
    private FlywheelIrisVertexSourcePipeline() {
    }

    /**
     * @param shadowPass true when composing the shadow vertex program
     * @param useLightLut true when Iris' active material path uses the light LUT
     */
    public record Options(boolean shadowPass, boolean useLightLut) {
    }

    public record Result(String source, Map<String, Integer> originalExtendedDimensions) {
        public Result {
            Objects.requireNonNull(source, "source");
            originalExtendedDimensions = Map.copyOf(originalExtendedDimensions);
        }
    }

    /**
     * Applies the complete source transformation in dependency order:
     *
     * <ol>
     *   <li>Remove/remap shaderpack extended terrain attributes.</li>
     *   <li>Rewrite legacy vertex built-ins using world/shadow and light-LUT context.</li>
     *   <li>Mirror Flywheel helper normal/UV mutations into extended tangent/mid-UV.</li>
     *   <li>Inject Flywheel declarations and main-body statements into Iris main.</li>
     *   <li>Run final lexical preflight on the composed translation unit.</li>
     * </ol>
     *
     * <p>No intermediate source is returned if any stage rejects the input.</p>
     */
    public static Result compose(String irisVertexSource,
                                 String preprocessedFlywheelTemplate,
                                 Options options) {
        Objects.requireNonNull(irisVertexSource, "irisVertexSource");
        Objects.requireNonNull(preprocessedFlywheelTemplate, "preprocessedFlywheelTemplate");
        Objects.requireNonNull(options, "options");

        IrisFlywheelVertexSourceBoundary.Result boundary =
                IrisFlywheelVertexSourceBoundary.inspect(irisVertexSource);
        if (!boundary.accepted()) {
            throw new IllegalArgumentException("Iris/Flywheel vertex source boundary rejected "
                    + boundary.failure() + (boundary.identifier() == null ? "" : ": " + boundary.identifier()));
        }

        FlywheelVertexExtendedAttributeRewriter.Result extended =
                FlywheelVertexExtendedAttributeRewriter.rewrite(irisVertexSource);

        String withBuiltins = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(
                extended.source(), options.shadowPass(), options.useLightLut());

        String floatCompatibleTemplate =
                FlywheelExtendedAttributeInputRewriter.rewrite(preprocessedFlywheelTemplate);

        String flywheelWithMutations =
                FlywheelVertexMutationPropagator.propagate(floatCompatibleTemplate);

        String composed = FlywheelVertexTemplateMerger.mergeDeclarationsAndMainBody(
                withBuiltins, flywheelWithMutations);

        IrisFlywheelVertexSourcePreflight.Result preflight =
                IrisFlywheelVertexSourcePreflight.inspect(composed);
        if (!preflight.accepted()) {
            throw new IllegalArgumentException(
                    "composed Flywheel/Iris vertex source rejected by preflight: " + preflight.failure());
        }

        return new Result(composed, extended.originalDimensions());
    }
}
