package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;

import java.util.Collection;
import java.util.List;

/** Verifies Flywheel source assembly is retained without creating GL shader objects. */
public final class IrisIntermediateCompilationSmokeTest {
    private IrisIntermediateCompilationSmokeTest() {
    }

    public static void main(String[] args) {
        IrisIntermediateCompilation compilation = new IrisIntermediateCompilation();
        compilation.version(GlslVersion.V150);
        compilation.define("FLW_TEST");
        compilation.requireExtension("GL_ARB_explicit_attrib_location");
        compilation.appendComponent(component("generated_header", "struct TestVertex { vec3 pos; };"));
        compilation.appendComponent(component("generated_main", "void main() { gl_Position = vec4(0.0); }"));

        IrisIntermediateGlShader shader = (IrisIntermediateGlShader)
                compilation.compile(ShaderType.VERTEX, "smoke").unwrap();
        String source = shader.source();

        require(source.startsWith("#version 150\n"), "GLSL version must be preserved");
        require(source.contains("#define VERTEX_SHADER\n"), "Flywheel stage define must be preserved");
        require(source.contains("#define FLW_TEST\n"), "compiler callback define must be preserved");
        require(source.contains("#extension GL_ARB_explicit_attrib_location : require"),
                "required extension must be preserved");
        require(source.contains("#line 0 0 // (generated) generated_header"),
                "first generated component line mapping missing");
        require(source.contains("#line 1 0 // (generated) generated_main"),
                "generated line mapping must advance by component line count");
        require(source.contains("void main() { gl_Position = vec4(0.0); }"),
                "component source must be preserved");
        require(shader.handle() == 0, "intermediate token must not allocate a GL shader");
        shader.delete();
        require(shader.isInvalidForTest(), "deleting an intermediate token must invalidate its sentinel");
    }

    private static SourceComponent component(String name, String source) {
        return new SourceComponent() {
            @Override public Collection<? extends SourceComponent> included() { return List.of(); }
            @Override public String source() { return source; }
            @Override public String name() { return name; }
        };
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
