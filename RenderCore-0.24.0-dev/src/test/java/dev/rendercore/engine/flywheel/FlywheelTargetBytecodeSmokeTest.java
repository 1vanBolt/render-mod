package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.compile.core.ProgramLinker;
import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;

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
        int postLinkLambda = invokedLambdaFieldIndex(stitcher, compile, "postLink");
        require(postLinkLambda > linkerCall,
                "target ProgramStitcher constructs its postLink callback after ProgramLinker returns");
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
