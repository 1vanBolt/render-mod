package dev.rendercore.engine.flywheel;

import java.util.EnumSet;
import java.util.Set;

/**
 * Pure, fail-closed Tier 1 policy for the Iris/Flywheel bridge.
 *
 * <p>The policy is deliberately detached from Flywheel internals: the integration
 * adapter must extract the actual PipelineProgramKey and Material values and
 * attest the resolved source contents/layout before creating these descriptors.
 * A positive result is only semantic eligibility; it does not open the separate
 * fragment-composition gate or authorize a draw by itself.</p>
 */
public final class IrisFlywheelTier1Eligibility {
    private static final Set<String> INSTANCE_VERTEX_SHADERS = Set.of(
            "flywheel:instance/transformed.vert",
            "flywheel:instance/posed.vert",
            "flywheel:instance/oriented.vert");
    private static final String DEFAULT_VERTEX = "flywheel:material/default.vert";
    private static final String DEFAULT_FRAGMENT = "flywheel:material/default.frag";
    private static final String EMBEDDED_LIGHT = "flywheel:light/smooth_when_embedded.glsl";
    private static final String NO_FOG = "flywheel:fog/none.glsl";
    private static final String CUTOUT_OFF = "flywheel:cutout/off.glsl";

    private IrisFlywheelTier1Eligibility() {
    }

    public record ProgramDescriptor(
            String instanceVertexShader,
            String contextShader,
            String lightShader,
            String materialVertexShader,
            String materialFragmentShader,
            boolean cutoutEnabled,
            boolean debugEnabled,
            String oitMode,
            IrisFlywheelTier1SourceAttestor.Result attestation) {
    }

    public record MaterialDescriptor(
            String materialVertexShader,
            String materialFragmentShader,
            String fogShader,
            String cutoutShader,
            String lightShader,
            boolean blockAtlasTexture,
            boolean diffuseTextureBridgeReady,
            boolean shaderpackOutputBridgeReady,
            boolean blur,
            boolean mipmap,
            boolean backfaceCulling,
            boolean polygonOffset,
            String depthTest,
            String transparency,
            String writeMask,
            boolean useOverlay,
            boolean useLight,
            String cardinalLightingMode,
            boolean ambientOcclusion) {
    }

    public enum ProgramFailure {
        UNSUPPORTED_INSTANCE_SHADER,
        UNSUPPORTED_CONTEXT,
        UNSUPPORTED_LIGHT_SHADER,
        NON_DEFAULT_MATERIAL_SHADERS,
        CUTOUT_ENABLED,
        DEBUG_ENABLED,
        OIT_ENABLED,
        RELEASE_SOURCE_NOT_ATTESTED,
        INSTANCE_LAYOUT_NOT_ATTESTED
    }

    public enum MaterialFailure {
        PROGRAM_NOT_ELIGIBLE,
        NON_DEFAULT_MATERIAL_SHADERS,
        FOG_NOT_NEUTRAL,
        CUTOUT_NOT_OFF,
        LIGHT_SHADER_NOT_SUPPORTED,
        NON_BLOCK_ATLAS_TEXTURE,
        DIFFUSE_TEXTURE_BRIDGE_MISSING,
        SHADERPACK_OUTPUT_BRIDGE_MISSING,
        BLUR_UNSUPPORTED,
        MIPMAP_POLICY_UNSUPPORTED,
        BACKFACE_CULLING_UNSUPPORTED,
        POLYGON_OFFSET_UNSUPPORTED,
        DEPTH_TEST_UNSUPPORTED,
        TRANSPARENCY_UNSUPPORTED,
        WRITE_MASK_UNSUPPORTED,
        OVERLAY_ENABLED,
        LIGHTMAP_ENABLED,
        CARDINAL_LIGHTING_ENABLED,
        AMBIENT_OCCLUSION_ENABLED
    }

    public record ProgramResult(Set<ProgramFailure> failures) {
        public ProgramResult {
            failures = Set.copyOf(failures);
        }

        public boolean eligible() {
            return failures.isEmpty();
        }
    }

    public record MaterialResult(Set<MaterialFailure> failures) {
        public MaterialResult {
            failures = Set.copyOf(failures);
        }

        public boolean eligible() {
            return failures.isEmpty();
        }
    }

    public static ProgramResult inspectProgram(ProgramDescriptor descriptor) {
        if (descriptor == null) {
            return new ProgramResult(EnumSet.allOf(ProgramFailure.class));
        }
        EnumSet<ProgramFailure> failures = EnumSet.noneOf(ProgramFailure.class);
        if (!INSTANCE_VERTEX_SHADERS.contains(descriptor.instanceVertexShader())) {
            failures.add(ProgramFailure.UNSUPPORTED_INSTANCE_SHADER);
        }
        if (!"DEFAULT".equals(descriptor.contextShader())) {
            failures.add(ProgramFailure.UNSUPPORTED_CONTEXT);
        }
        if (!EMBEDDED_LIGHT.equals(descriptor.lightShader())) {
            failures.add(ProgramFailure.UNSUPPORTED_LIGHT_SHADER);
        }
        if (!DEFAULT_VERTEX.equals(descriptor.materialVertexShader())
                || !DEFAULT_FRAGMENT.equals(descriptor.materialFragmentShader())) {
            failures.add(ProgramFailure.NON_DEFAULT_MATERIAL_SHADERS);
        }
        if (descriptor.cutoutEnabled()) failures.add(ProgramFailure.CUTOUT_ENABLED);
        if (descriptor.debugEnabled()) failures.add(ProgramFailure.DEBUG_ENABLED);
        if (!"OFF".equals(descriptor.oitMode())) failures.add(ProgramFailure.OIT_ENABLED);
        IrisFlywheelTier1SourceAttestor.Result attestation = descriptor.attestation();
        if (attestation == null || !attestation.sourceAttested()) {
            failures.add(ProgramFailure.RELEASE_SOURCE_NOT_ATTESTED);
        }
        if (attestation == null || !attestation.instanceLayoutAttested()
                || !java.util.Objects.equals(descriptor.instanceVertexShader(), attestation.instanceVertexShader())) {
            failures.add(ProgramFailure.INSTANCE_LAYOUT_NOT_ATTESTED);
        }
        return new ProgramResult(failures);
    }

    public static MaterialResult inspectMaterial(ProgramResult program, MaterialDescriptor material) {
        if (program == null || !program.eligible() || material == null) {
            return new MaterialResult(EnumSet.of(MaterialFailure.PROGRAM_NOT_ELIGIBLE));
        }
        EnumSet<MaterialFailure> failures = EnumSet.noneOf(MaterialFailure.class);
        if (!DEFAULT_VERTEX.equals(material.materialVertexShader())
                || !DEFAULT_FRAGMENT.equals(material.materialFragmentShader())) {
            failures.add(MaterialFailure.NON_DEFAULT_MATERIAL_SHADERS);
        }
        if (!NO_FOG.equals(material.fogShader())) failures.add(MaterialFailure.FOG_NOT_NEUTRAL);
        if (!CUTOUT_OFF.equals(material.cutoutShader())) failures.add(MaterialFailure.CUTOUT_NOT_OFF);
        if (!EMBEDDED_LIGHT.equals(material.lightShader())) {
            failures.add(MaterialFailure.LIGHT_SHADER_NOT_SUPPORTED);
        }
        if (!material.blockAtlasTexture()) failures.add(MaterialFailure.NON_BLOCK_ATLAS_TEXTURE);
        if (!material.diffuseTextureBridgeReady()) {
            failures.add(MaterialFailure.DIFFUSE_TEXTURE_BRIDGE_MISSING);
        }
        if (!material.shaderpackOutputBridgeReady()) {
            failures.add(MaterialFailure.SHADERPACK_OUTPUT_BRIDGE_MISSING);
        }
        if (material.blur()) failures.add(MaterialFailure.BLUR_UNSUPPORTED);
        if (!material.mipmap()) failures.add(MaterialFailure.MIPMAP_POLICY_UNSUPPORTED);
        if (!material.backfaceCulling()) failures.add(MaterialFailure.BACKFACE_CULLING_UNSUPPORTED);
        if (material.polygonOffset()) failures.add(MaterialFailure.POLYGON_OFFSET_UNSUPPORTED);
        if (!"LEQUAL".equals(material.depthTest())) failures.add(MaterialFailure.DEPTH_TEST_UNSUPPORTED);
        if (!"OPAQUE".equals(material.transparency())) failures.add(MaterialFailure.TRANSPARENCY_UNSUPPORTED);
        if (!"COLOR_DEPTH".equals(material.writeMask())) failures.add(MaterialFailure.WRITE_MASK_UNSUPPORTED);
        if (material.useOverlay()) failures.add(MaterialFailure.OVERLAY_ENABLED);
        if (material.useLight()) failures.add(MaterialFailure.LIGHTMAP_ENABLED);
        if (!"OFF".equals(material.cardinalLightingMode())) {
            failures.add(MaterialFailure.CARDINAL_LIGHTING_ENABLED);
        }
        if (material.ambientOcclusion()) failures.add(MaterialFailure.AMBIENT_OCCLUSION_ENABLED);
        return new MaterialResult(failures);
    }
}
