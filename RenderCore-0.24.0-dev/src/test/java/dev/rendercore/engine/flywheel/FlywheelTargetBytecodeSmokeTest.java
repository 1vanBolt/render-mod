package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.ProgramLinker;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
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
        MethodNode compile = method(read(stitcherType), "compile");
        int callbackField = fieldIndex(compile, "preLink");
        int linkerCall = callIndex(compile,
                "dev/engine_room/flywheel/backend/compile/core/ProgramLinker", "link");
        require(callbackField >= 0, "target ProgramStitcher.compile reads its stored preLink callback");
        require(linkerCall >= 0, "target ProgramStitcher.compile delegates to ProgramLinker.link");
        require(callbackField < linkerCall,
                "target ProgramStitcher captures preLink before delegating to ProgramLinker");
    }

    private static int fieldIndex(MethodNode method, String name) {
        int index = 0;
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof FieldInsnNode field && field.name.equals(name)) return index;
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
