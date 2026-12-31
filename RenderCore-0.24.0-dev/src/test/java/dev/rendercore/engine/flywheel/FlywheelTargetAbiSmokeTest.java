package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.ProgramLinker;
import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;

import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Consumer;

/**
 * ABI smoke test compiled and run against the exact Flywheel target dependency.
 * This verifies the members RenderCore's adapter relies on, not upstream source parity.
 */
public final class FlywheelTargetAbiSmokeTest {
    private FlywheelTargetAbiSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        Method link = ProgramLinker.class.getDeclaredMethod("link", List.class, Consumer.class);
        require(GlProgram.class.isAssignableFrom(link.getReturnType()),
                "ProgramLinker.link returns Flywheel GlProgram");
        require(GlObject.class.isAssignableFrom(GlProgram.class),
                "GlProgram participates in Flywheel GlObject lifecycle");

        requireMethod(GlProgram.class, "bindAttribLocation", String.class, int.class);
        requireMethod(GlProgram.class, "bindFragDataLocation", String.class, int.class);
        requireMethod(GlProgram.class, "setSamplerBinding", String.class, int.class);
        requireMethod(GlProgram.class, "setUniformBlockBinding", String.class, int.class);
        requireMethod(GlProgram.class, "bind");
        requireMethod(GlObject.class, "delete");

        System.out.println("FlywheelTargetAbiSmokeTest: PASS");
    }

    private static void requireMethod(Class<?> owner, String name, Class<?>... parameters)
            throws NoSuchMethodException {
        Method method = owner.getMethod(name, parameters);
        require(method.getReturnType() == void.class,
                owner.getSimpleName() + "." + name + " returns void");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
