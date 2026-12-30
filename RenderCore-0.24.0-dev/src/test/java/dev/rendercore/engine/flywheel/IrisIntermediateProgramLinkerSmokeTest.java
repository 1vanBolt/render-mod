package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.ShaderType;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Verifies the linker forwards exactly one source pair and fails closed on Iris rejection. */
public final class IrisIntermediateProgramLinkerSmokeTest {
    private IrisIntermediateProgramLinkerSmokeTest() {
    }

    public static void main(String[] args) {
        AtomicReference<IrisIntermediateProgramLinker.IntermediateProgramSources> observed =
                new AtomicReference<>();
        IrisIntermediateProgramLinker linker = new IrisIntermediateProgramLinker(sources -> {
            observed.set(sources);
            return java.util.Optional.empty();
        });

        IrisIntermediateGlShader vertex =
                new IrisIntermediateGlShader("#version 150\nvoid main() {}", ShaderType.VERTEX, "v");
        IrisIntermediateGlShader fragment =
                new IrisIntermediateGlShader("#version 150\nout vec4 c; void main() { c = vec4(1.0); }",
                        ShaderType.FRAGMENT, "f");

        var rejected = linker.link(List.of(vertex, fragment), ignored -> {
            throw new AssertionError("pre-link callback must not run after Iris compilation");
        });
        require(rejected == IrisUnavailableGlProgram.INSTANCE,
                "Iris rejection must return the no-op sentinel, not a standalone GL program");
        rejected.bind();
        rejected.setUniformBlockBinding("unused", 0);
        rejected.setSamplerBinding("unused", 0);
        rejected.delete();

        var sources = observed.get();
        require(sources != null, "shader factory was not invoked");
        require(sources.vertexSource().contains("void main"), "vertex source was not forwarded");
        require(sources.fragmentSource().contains("out vec4 c"), "fragment source was not forwarded");
        require(sources.vertexName().equals("v") && sources.fragmentName().equals("f"),
                "stage names were not preserved");

        vertex.delete();
        fragment.delete();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
