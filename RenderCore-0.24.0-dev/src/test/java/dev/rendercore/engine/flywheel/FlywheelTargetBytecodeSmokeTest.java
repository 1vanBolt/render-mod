package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.compile.core.ProgramLinker;
import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Verifies critical call ordering in the resolved Flywheel artifact, rather than
 * relying only on an upstream source revision or reflective ABI presence.
 */
public final class FlywheelTargetBytecodeSmokeTest {
    private FlywheelTargetBytecodeSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        verifiesStitcherPassesItsPreLinkCallback();
        verifiesPreLinkRunsBeforeNativeLink();
        verifiesBindingMethodsReachOpenGl();
        verifiesTargetPipelineBindingContract();
        verifiesCachedProgramDeletionOwnership();
        System.out.println("FlywheelTargetBytecodeSmokeTest: PASS");
    }

    private static void verifiesStitcherPassesItsPreLinkCallback() throws IOException {
        Class<?> stitcherType;
        try {
            stitcherType = Class.forName(
                    "dev.engine_room.flywheel.backend.compile.core.Compile$ProgramStitcher");
        } catch (ClassNotFoundException exception) {
            throw new AssertionError("Missing target Flywheel ProgramStitcher class", exception);
        }
        ClassNode stitcher = read(stitcherType);
        MethodNode compile = method(stitcher, "compile");
        int linkerCall = callIndex(compile,
                "dev/engine_room/flywheel/backend/compile/core/ProgramLinker", "link");
        require(linkerCall >= 0, "target ProgramStitcher.compile delegates to ProgramLinker.link");
        int preLinkLambda = invokedLambdaFieldIndex(stitcher, compile, "preLink");
        require(preLinkLambda >= 0,
                "target ProgramStitcher passes a lambda that reads its stored preLink callback");
        require(preLinkLambda < linkerCall,
                "target ProgramStitcher constructs its preLink callback before delegating to ProgramLinker");
        int postLinkAccess = fieldIndex(compile, stitcher.name, "postLink");
        int postLinkCall = callIndex(compile, "java/util/function/BiConsumer", "accept");
        require(postLinkAccess > linkerCall && postLinkCall > postLinkAccess,
                "target ProgramStitcher invokes its postLink callback after ProgramLinker returns");
    }

    private static int invokedLambdaFieldIndex(ClassNode owner, MethodNode caller, String fieldName) {
        int index = 0;
        for (AbstractInsnNode instruction : caller.instructions) {
            if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                for (Object argument : dynamic.bsmArgs) {
                    if (!(argument instanceof Handle handle) || !handle.getOwner().equals(owner.name)) continue;
                    MethodNode target = owner.methods.stream()
                            .filter(candidate -> candidate.name.equals(handle.getName())
                                    && candidate.desc.equals(handle.getDesc()))
                            .findFirst().orElse(null);
                    if (target != null && fieldIndex(target, owner.name, fieldName) >= 0) return index;
                }
            }
            index++;
        }
        return -1;
    }

    private static int fieldIndex(MethodNode method, String owner, String name) {
        int index = 0;
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof FieldInsnNode field
                    && field.owner.equals(owner) && field.name.equals(name)) return index;
            index++;
        }
        return -1;
    }

    private static void verifiesPreLinkRunsBeforeNativeLink() throws IOException {
        ClassNode programLinker = read(ProgramLinker.class);
        MethodNode linkInternal = method(programLinker, "linkInternal");
        int callback = callIndex(linkInternal,
                "java/util/function/Consumer", "accept");
        int nativeLink = callIndex(linkInternal,
                "org/lwjgl/opengl/GL20", "glLinkProgram");
        require(callback >= 0, "target ProgramLinker.linkInternal invokes the supplied preLink callback");
        require(nativeLink >= 0, "target ProgramLinker.linkInternal invokes native glLinkProgram");
        require(callback < nativeLink,
                "preLink callback must execute before native glLinkProgram in the resolved target jar");
    }

    private static void verifiesBindingMethodsReachOpenGl() throws IOException {
        ClassNode glProgram = read(GlProgram.class);
        MethodNode attribute = method(glProgram, "bindAttribLocation");
        MethodNode output = method(glProgram, "bindFragDataLocation");
        require(callIndex(attribute, "org/lwjgl/opengl/GL20", "glBindAttribLocation") >= 0,
                "target GlProgram.bindAttribLocation delegates to OpenGL");
        require(callIndex(output, "org/lwjgl/opengl/GL30", "glBindFragDataLocation") >= 0,
                "target GlProgram.bindFragDataLocation delegates to OpenGL");
    }

    private static void verifiesTargetPipelineBindingContract() throws IOException {
        ClassNode pipeline = read(PipelineCompiler.class);
        MethodNode callback = pipelinePreLinkCallback(pipeline);
        Map<String, Integer> attributes = new LinkedHashMap<>();
        Map<String, Integer> outputs = new LinkedHashMap<>();
        for (AbstractInsnNode instruction : callback.instructions) {
            if (!(instruction instanceof MethodInsnNode call)) continue;
            if (!call.owner.equals("dev/engine_room/flywheel/backend/gl/shader/GlProgram")
                    || (!call.name.equals("bindAttribLocation") && !call.name.equals("bindFragDataLocation"))) {
                throw new AssertionError("Unexpected method call in target preLink callback: "
                        + call.owner + "." + call.name);
            }
            AbstractInsnNode locationInstruction = previousOpcode(instruction);
            AbstractInsnNode nameInstruction = previousOpcode(locationInstruction);
            if (!(nameInstruction instanceof LdcInsnNode nameConstant)
                    || !(nameConstant.cst instanceof String name)) {
                throw new AssertionError("Target PipelineCompiler binding name is not a string constant");
            }
            int location = integerConstant(locationInstruction);
            Map<String, Integer> target = call.name.equals("bindAttribLocation") ? attributes : outputs;
            if (target.putIfAbsent(name, location) != null) {
                throw new AssertionError("Duplicate target PipelineCompiler binding: " + name);
            }
        }

        Map<String, Integer> expectedAttributes = Map.of(
                "_flw_aPos", 0,
                "_flw_aColor", 1,
                "_flw_aTexCoord", 2,
                "_flw_aOverlay", 3,
                "_flw_aLight", 4,
                "_flw_aNormal", 5);
        Map<String, Integer> expectedOutputs = Map.of(
                "_flw_outputColor", 0,
                "_flw_depthRange_out", 0,
                "_flw_coeffs0", 0,
                "_flw_coeffs1", 1,
                "_flw_coeffs2", 2,
                "_flw_coeffs3", 3,
                "_flw_accumulate", 0);
        require(attributes.equals(expectedAttributes),
                "resolved PipelineCompiler preLink lambda contains the exact six Flywheel attribute bindings");
        require(outputs.equals(expectedOutputs),
                "resolved PipelineCompiler preLink lambda contains the exact seven Flywheel fragment-output bindings");
    }

    private static MethodNode pipelinePreLinkCallback(ClassNode pipeline) {
        for (MethodNode method : pipeline.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call)
                        || !call.owner.equals("dev/engine_room/flywheel/backend/compile/core/Compile$ProgramStitcher")
                        || !call.name.equals("preLink")) continue;
                AbstractInsnNode previous = previousOpcode(instruction);
                if (!(previous instanceof InvokeDynamicInsnNode dynamic)) {
                    throw new AssertionError("PipelineCompiler preLink argument is not a lambda");
                }
                for (Object argument : dynamic.bsmArgs) {
                    if (!(argument instanceof Handle handle) || !handle.getOwner().equals(pipeline.name)) continue;
                    return pipeline.methods.stream()
                            .filter(candidate -> candidate.name.equals(handle.getName())
                                    && candidate.desc.equals(handle.getDesc()))
                            .findFirst().orElseThrow(() -> new AssertionError(
                                    "Missing PipelineCompiler preLink lambda body"));
                }
            }
        }
        throw new AssertionError("Resolved PipelineCompiler does not register ProgramStitcher.preLink");
    }

    private static AbstractInsnNode previousOpcode(AbstractInsnNode instruction) {
        AbstractInsnNode previous = instruction == null ? null : instruction.getPrevious();
        while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
        if (previous == null) throw new AssertionError("Missing bytecode operand before Flywheel binding call");
        return previous;
    }

    private static int integerConstant(AbstractInsnNode instruction) {
        int opcode = instruction.getOpcode();
        if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.ICONST_5) {
            return opcode - Opcodes.ICONST_0;
        }
        if (instruction instanceof IntInsnNode value) return value.operand;
        if (instruction instanceof LdcInsnNode value && value.cst instanceof Number number) {
            return number.intValue();
        }
        throw new AssertionError("Unsupported integer constant in Flywheel binding bytecode");
    }

    private static void verifiesCachedProgramDeletionOwnership() throws IOException {
        MethodNode harnessDelete = method(read(CompilationHarness.class), "delete");
        boolean deletesCachedPrograms = false;
        for (AbstractInsnNode instruction : harnessDelete.instructions) {
            if (!(instruction instanceof InvokeDynamicInsnNode dynamic)) continue;
            for (Object argument : dynamic.bsmArgs) {
                if (argument instanceof Handle handle
                        && handle.getOwner().equals("dev/engine_room/flywheel/backend/gl/GlObject")
                        && handle.getName().equals("delete")) {
                    deletesCachedPrograms = true;
                }
            }
        }
        require(deletesCachedPrograms,
                "target CompilationHarness.delete iterates cached programs through GlObject.delete");

        MethodNode objectDelete = method(read(GlObject.class), "delete");
        int nativeDeleteDispatch = callIndex(objectDelete,
                "dev/engine_room/flywheel/backend/gl/GlObject", "deleteInternal");
        int invalidate = callIndex(objectDelete,
                "dev/engine_room/flywheel/backend/gl/GlObject", "invalidateHandle");
        require(nativeDeleteDispatch >= 0 && invalidate > nativeDeleteDispatch,
                "target GlObject.delete releases the native object before invalidating its handle");

        MethodNode programDelete = method(read(GlProgram.class), "deleteInternal");
        require(callIndex(programDelete, "org/lwjgl/opengl/GL20", "glDeleteProgram") >= 0,
                "target GlProgram.deleteInternal delegates to OpenGL program deletion");
    }

    private static ClassNode read(Class<?> type) throws IOException {
        String resource = "/" + type.getName().replace('.', '/') + ".class";
        try (InputStream stream = type.getResourceAsStream(resource)) {
            if (stream == null) throw new AssertionError("Missing target class bytes: " + resource);
            ClassNode node = new ClassNode(Opcodes.ASM9);
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static MethodNode method(ClassNode owner, String name) {
        return owner.methods.stream().filter(candidate -> candidate.name.equals(name))
                .findFirst().orElseThrow(() -> new AssertionError(
                        "Missing method " + owner.name + "." + name));
    }

    private static int callIndex(MethodNode method, String owner, String name) {
        int index = 0;
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call
                    && call.owner.equals(owner) && call.name.equals(name)) {
                return index;
            }
            index++;
        }
        return -1;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
