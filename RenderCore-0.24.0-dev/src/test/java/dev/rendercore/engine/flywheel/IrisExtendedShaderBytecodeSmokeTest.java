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
    private static final String IRIS_SAMPLERS_OWNER =
            "net/irisshaders/iris/gl/sampler/IrisSamplers";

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
            boolean reservedConstantLoaded = false;

            for (MethodNode method : type.methods) {
                if (!"<init>".equals(method.name)) continue;

                int callsInConstructor = 0;
                for (AbstractInsnNode instruction : method.instructions) {
                    if (instruction instanceof FieldInsnNode field
                            && field.getOpcode() == Opcodes.GETSTATIC
                            && IRIS_SAMPLERS_OWNER.equals(field.owner)
                            && "WORLD_RESERVED_TEXTURE_UNITS".equals(field.name)) {
                        reservedConstantLoaded = true;
                    }
                    if (instruction instanceof MethodInsnNode call
                            && call.getOpcode() == Opcodes.INVOKESTATIC
                            && SAMPLERS_OWNER.equals(call.owner)
                            && "builder".equals(call.name)) {
                        callsInConstructor++;
                        builderCalls++;
                        constructors.add(method.desc + " -> " + call.desc);
                    }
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
            if (!reservedConstantLoaded) {
                throw new AssertionError("ExtendedShader constructor no longer loads "
                        + "IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS; re-audit the Mixin seam.");
            }

            System.out.println("IrisExtendedShaderBytecodeSmokeTest: PASS");
            System.out.println("  class=" + type.name);
            System.out.println("  constructor seam=" + constructors.get(0));
            System.out.println("  Iris reserved-unit constant load=present");
        }
    }
}
