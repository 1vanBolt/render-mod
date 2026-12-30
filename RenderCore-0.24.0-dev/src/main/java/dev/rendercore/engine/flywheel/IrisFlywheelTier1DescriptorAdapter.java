package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.layout.ArrayElementType;
import dev.engine_room.flywheel.api.layout.ElementType;
import dev.engine_room.flywheel.api.layout.FloatRepr;
import dev.engine_room.flywheel.api.layout.IntegerRepr;
import dev.engine_room.flywheel.api.layout.Layout;
import dev.engine_room.flywheel.api.layout.MatrixElementType;
import dev.engine_room.flywheel.api.layout.ScalarElementType;
import dev.engine_room.flywheel.api.layout.UnsignedIntegerRepr;
import dev.engine_room.flywheel.api.layout.ValueRepr;
import dev.engine_room.flywheel.api.layout.VectorElementType;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.engine_room.flywheel.backend.glsl.SourceFile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Extracts real Flywheel 1.0.7-48 program/material values into the pure Tier 1 policy descriptors.
 *
 * <p>Source attestation is performed over the resolved resource contents supplied by the
 * caller. Material bridge capabilities default to false; they must not be enabled until
 * the corresponding GL texture/output paths are actually implemented and validated.</p>
 */
public final class IrisFlywheelTier1DescriptorAdapter {
    private IrisFlywheelTier1DescriptorAdapter() {
    }

    public record BridgeCapabilities(boolean diffuseTextureBridgeReady,
                                     boolean shaderpackOutputBridgeReady) {
        public static BridgeCapabilities unavailable() {
            return new BridgeCapabilities(false, false);
        }
    }

    /**
     * Resolve source bytes through Flywheel's actual ResourceManager-backed source cache.
     * This observes active resource-pack overrides and fails closed when any required
     * source cannot be loaded.
     */
    public static IrisFlywheelTier1Eligibility.ProgramDescriptor program(
            PipelineProgramKey key, ShaderSources sources) {
        if (key == null) return null;
        if (sources == null || key.instanceType() == null || key.instanceType().vertexShader() == null) {
            return program(key, Map.of());
        }

        String instanceShader = key.instanceType().vertexShader().toString();
        Map<String, String> resolved = new java.util.HashMap<>();
        for (String resourceId : IrisFlywheelTier1SourceAttestor.requiredResourceIds(instanceShader)) {
            try {
                SourceFile source = sources.get(ResourceLocation.parse(resourceId));
                resolved.put(resourceId, source.source.raw);
            } catch (RuntimeException missingOrInvalidSource) {
                // Missing/overridden source is represented as an absent attestation entry.
            }
        }
        return program(key, resolved);
    }

    public static IrisFlywheelTier1Eligibility.ProgramDescriptor program(
            PipelineProgramKey key, Map<String, String> resolvedSourceContents) {
        if (key == null) return null;
        InstanceType<?> instanceType = key.instanceType();
        if (instanceType == null || instanceType.vertexShader() == null || instanceType.layout() == null) {
            return new IrisFlywheelTier1Eligibility.ProgramDescriptor(
                    null, null, null, null, null, true, true, null, null);
        }

        String instanceShader = instanceType.vertexShader().toString();
        String layoutSignature;
        try {
            layoutSignature = layoutSignature(instanceType.layout());
        } catch (IllegalArgumentException unsupportedLayout) {
            layoutSignature = "unsupported-layout";
        }
        IrisFlywheelTier1SourceAttestor.Result attestation =
                IrisFlywheelTier1SourceAttestor.inspect(
                        resolvedSourceContents == null ? Map.of() : resolvedSourceContents,
                        instanceShader, layoutSignature);

        return new IrisFlywheelTier1Eligibility.ProgramDescriptor(
                instanceShader,
                key.contextShader() == null ? null : key.contextShader().name(),
                key.light() == null || key.light().source() == null ? null : key.light().source().toString(),
                key.materialShaders() == null || key.materialShaders().vertexSource() == null
                        ? null : key.materialShaders().vertexSource().toString(),
                key.materialShaders() == null || key.materialShaders().fragmentSource() == null
                        ? null : key.materialShaders().fragmentSource().toString(),
                key.useCutout(),
                key.debugEnabled(),
                key.oit() == null ? null : key.oit().name(),
                attestation);
    }

    public static IrisFlywheelTier1Eligibility.MaterialDescriptor material(Material material) {
        return material(material, BridgeCapabilities.unavailable());
    }

    public static IrisFlywheelTier1Eligibility.MaterialDescriptor material(
            Material material, BridgeCapabilities capabilities) {
        if (material == null || capabilities == null) return null;
        var shaders = material.shaders();
        var fog = material.fog();
        var cutout = material.cutout();
        var light = material.light();

        return new IrisFlywheelTier1Eligibility.MaterialDescriptor(
                shaders == null || shaders.vertexSource() == null ? null : shaders.vertexSource().toString(),
                shaders == null || shaders.fragmentSource() == null ? null : shaders.fragmentSource().toString(),
                fog == null || fog.source() == null ? null : fog.source().toString(),
                cutout == null || cutout.source() == null ? null : cutout.source().toString(),
                light == null || light.source() == null ? null : light.source().toString(),
                material.texture() != null && InventoryMenu.BLOCK_ATLAS.equals(material.texture()),
                capabilities.diffuseTextureBridgeReady(),
                capabilities.shaderpackOutputBridgeReady(),
                material.blur(),
                material.mipmap(),
                material.backfaceCulling(),
                material.polygonOffset(),
                enumName(material.depthTest()),
                enumName(material.transparency()),
                enumName(material.writeMask()),
                material.useOverlay(),
                material.useLight(),
                enumName(material.cardinalLightingMode()),
                material.ambientOcclusion());
    }

    /**
     * Stable signature including each element's type, byte offset, padded size,
     * padding, total byte size and alignment. This catches layout drift that a
     * field-name/type-only signature would miss.
     */
    public static String layoutSignature(Layout layout) {
        if (layout == null) throw new IllegalArgumentException("layout is required");
        StringJoiner elements = new StringJoiner("|");
        for (Layout.Element element : layout.elements()) {
            elements.add(element.name() + ":" + typeSignature(element.type())
                    + "@" + element.byteOffset() + "+" + element.paddedByteSize()
                    + "/" + element.paddingByteSize());
        }
        return "size=" + layout.byteSize() + ";align=" + layout.byteAlignment()
                + ";" + elements;
    }

    private static String typeSignature(ElementType type) {
        if (type instanceof ArrayElementType array) {
            return typeSignature(array.innerType()) + "[" + array.length() + "]";
        }
        if (type instanceof ScalarElementType scalar) {
            return reprSignature(scalar.repr());
        }
        if (type instanceof VectorElementType vector) {
            return reprSignature(vector.repr()) + "[" + vector.size() + "]";
        }
        if (type instanceof MatrixElementType matrix) {
            String dimensions = matrix.rows() == matrix.columns()
                    ? Integer.toString(matrix.rows())
                    : matrix.rows() + "x" + matrix.columns();
            return reprSignature(matrix.repr()) + "_mat" + dimensions;
        }
        throw new IllegalArgumentException("unsupported Flywheel layout element type: "
                + type.getClass().getName());
    }

    private static String reprSignature(ValueRepr repr) {
        if (repr instanceof FloatRepr value) {
            return switch (value) {
                case NORMALIZED_UNSIGNED_BYTE -> "normalized_ubyte";
                case UNSIGNED_SHORT -> "ushort";
                case FLOAT -> "float";
                default -> "unsupported_" + value.name().toLowerCase(Locale.ROOT);
            };
        }
        if (repr instanceof IntegerRepr value) {
            return value.name().toLowerCase(Locale.ROOT);
        }
        if (repr instanceof UnsignedIntegerRepr value) {
            return value.name().toLowerCase(Locale.ROOT);
        }
        throw new IllegalArgumentException("unsupported Flywheel value representation: "
                + repr.getClass().getName());
    }

    private static String enumName(Enum<?> value) {
        return value == null ? null : value.name();
    }
}
