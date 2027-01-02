package dev.rendercore.engine.flywheel;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Inspects the exact Iris artifact selected by iris_target_maven_version.
 *
 * <p>This is deliberately a bytecode-only test: it does not initialize Iris or
 * require an OpenGL context. It guards the constructor seam before a Mixin is
 * allowed to depend on it.</p>
 */
public final class IrisExtendedShaderBytecodeSmokeTest {
    private static final String TARGET_CLASS =
            "net/irisshaders/iris/pipeline/programs/ExtendedShader.class";
    private static final String SAMPLERS_OWNER =
            "net/irisshaders/iris/gl/program/ProgramSamplers";
    private static final String RESERVED_FIELD_OWNER =
            "net/irisshaders/iris/samplers/IrisSamplers";
    private static final String RESERVED_FIELD_NAME = "WORLD_RESERVED_TEXTURE_UNITS";
    private static final String RESERVED_FIELD_DESC =
            "Lcom/google/common/collect/ImmutableSet;";
    private static final String BUILDER_DESC =
            "(ILjava/util/Set;)Lnet/irisshaders/iris/gl/program/ProgramSamplers$Builder;";
    private static final String TARGET_CONSTRUCTOR_DESC =
            "(Lnet/minecraft/server/packs/resources/ResourceProvider;Ljava/lang/String;"
                    + "Lcom/mojang/blaze3d/vertex/VertexFormat;Z"
                    + "Lnet/irisshaders/iris/gl/framebuffer/GlFramebuffer;"
                    + "Lnet/irisshaders/iris/gl/framebuffer/GlFramebuffer;"
                    + "Lnet/irisshaders/iris/gl/blending/BlendModeOverride;"
                    + "Lnet/irisshaders/iris/gl/blending/AlphaTest;"
                    + "Ljava/util/function/Consumer;Ljava/util/function/BiConsumer;Z"
                    + "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;"
                    + "Ljava/util/List;Lnet/irisshaders/iris/uniforms/custom/CustomUniforms;)V";

    private IrisExtendedShaderBytecodeSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        ClassLoader loader = IrisExtendedShaderBytecodeSmokeTest.class.getClassLoader();
        try (InputStream stream = loader.getResourceAsStream(TARGET_CLASS)) {
            if (stream == null) {
                throw new AssertionError("Target Iris ExtendedShader class is absent from test runtime: "
                        + TARGET_CLASS + ". Ensure the exact Iris target artifact is on testRuntimeClasspath.");
            }

            ClassNode type = new ClassNode();
            new ClassReader(stream).accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

            if (!"net/irisshaders/iris/pipeline/programs/ExtendedShader".equals(type.name)) {
                throw new AssertionError("Unexpected ExtendedShader class identity: " + type.name);
            }

            List<String> constructors = new ArrayList<>();
            int builderCalls = 0;
            List<String> staticFieldLoads = new ArrayList<>();

            for (MethodNode method : type.methods) {
                if (!"<init>".equals(method.name)) continue;

                int callsInConstructor = 0;
                boolean loadsWorldReservedUnits = false;
                for (AbstractInsnNode instruction : method.instructions) {
                    if (instruction instanceof FieldInsnNode field
                            && field.getOpcode() == Opcodes.GETSTATIC) {
                        staticFieldLoads.add(field.owner + "." + field.name + " : " + field.desc);
                        if (RESERVED_FIELD_OWNER.equals(field.owner)
                                && RESERVED_FIELD_NAME.equals(field.name)
                                && RESERVED_FIELD_DESC.equals(field.desc)) {
                            loadsWorldReservedUnits = true;
                        }
                    }
                    if (instruction instanceof MethodInsnNode call
                            && call.getOpcode() == Opcodes.INVOKESTATIC
                            && SAMPLERS_OWNER.equals(call.owner)
                            && "builder".equals(call.name)) {
                        callsInConstructor++;
                        builderCalls++;
                        constructors.add(method.desc + " -> " + call.desc);
                        if (!loadsWorldReservedUnits) {
                            throw new AssertionError("ProgramSamplers.builder is reached before the "
                                    + RESERVED_FIELD_OWNER + "." + RESERVED_FIELD_NAME + " GETSTATIC load");
                        }
                        if (!TARGET_CONSTRUCTOR_DESC.equals(method.desc)) {
                            throw new AssertionError("ProgramSamplers.builder moved to an unexpected "
                                    + "ExtendedShader constructor: " + method.desc);
                        }
                        if (!BUILDER_DESC.equals(call.desc)) {
                            throw new AssertionError("ProgramSamplers.builder descriptor changed: " + call.desc);
                        }
                    }
                }
                if (callsInConstructor == 1 && !loadsWorldReservedUnits) {
                    throw new AssertionError("The builder constructor no longer loads "
                            + RESERVED_FIELD_OWNER + "." + RESERVED_FIELD_NAME);
                }
                if (callsInConstructor > 1) {
                    throw new AssertionError("ExtendedShader constructor contains multiple ProgramSamplers.builder calls: "
                            + method.desc + " (" + callsInConstructor + ")");
                }
            }

            if (builderCalls != 1) {
                throw new AssertionError("Expected exactly one ProgramSamplers.builder call across ExtendedShader "
                        + "constructors, found " + builderCalls + "; observed=" + constructors);
            }
            System.out.println("IrisExtendedShaderBytecodeSmokeTest: PASS");
            System.out.println("  class=" + type.name);
            System.out.println("  constructor seam=" + constructors.get(0));
            System.out.println("  constructor GETSTATIC loads=" + staticFieldLoads);
        }
    }
}
