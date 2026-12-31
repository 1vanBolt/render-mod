package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.gl.shader.GlShader;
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
        compilation.define(ShaderType.VERTEX.define);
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
        require(shader.invalidated(), "deleting an intermediate token must invalidate its sentinel");

        IrisIntermediateGlShader vertex =
                new IrisIntermediateGlShader("void main() {}", ShaderType.VERTEX, "vertex");
        IrisIntermediateGlShader fragment =
                new IrisIntermediateGlShader("void main() {}", ShaderType.FRAGMENT, "fragment");
        IrisIntermediateStagePair pair =
                IrisIntermediateStagePair.inspect(List.of(vertex, fragment));
        require(pair.vertex() == vertex && pair.fragment() == fragment,
                "stage pair must preserve exactly one vertex and fragment token");
        expectFailure(() -> IrisIntermediateStagePair.inspect(List.of(vertex, vertex, fragment)),
                "duplicate vertex stage must fail closed");
        expectFailure(() -> IrisIntermediateStagePair.inspect(List.of(vertex)),
                "missing fragment stage must fail closed");
        vertex.delete();
        fragment.delete();

        IrisIntermediateShaderCache cache = new IrisIntermediateShaderCache();
        var cached = cache.compile(GlslVersion.V150, ShaderType.VERTEX, "cached",
                ignored -> { }, List.of(component("cache_component", "void main() {}")));
        require(cached instanceof IrisIntermediateGlShader,
                "shader cache must return source token instead of a GL shader");
        require(((IrisIntermediateGlShader) cached).source().contains("void main() {}"),
                "shader cache must preserve assembled source");
        require(cache.compile(GlslVersion.V150, ShaderType.VERTEX, "cached",
                ignored -> { throw new AssertionError("cache hit must not rerun compiler callback"); },
                List.of(component("cache_component", "void main() {}"))) == cached,
                "shader cache must reuse the source token");
        cache.delete();

        testHarnessDeleteRemainsReusable();
        testHarnessFallsBackToStockCompiler();
        testHarnessFallsBackWhenFactoryProviderThrows();
    }

    private static void testHarnessDeleteRemainsReusable() {
        CompilationHarness.KeyCompiler<String> compiler = (key, loader, shaderCache, programLinker) -> {
            GlShader vertex = shaderCache.compile(GlslVersion.V150, ShaderType.VERTEX,
                    "vertex_" + key, ignored -> { },
                    List.of(component("vertex_" + key, "void main() {}")));
            GlShader fragment = shaderCache.compile(GlslVersion.V150, ShaderType.FRAGMENT,
                    "fragment_" + key, ignored -> { },
                    List.of(component("fragment_" + key, "void main() {}")));
            return programLinker.link(List.of(vertex, fragment), ignored -> { });
        };
        IrisIntermediateCompilationHarness<String> harness =
                new IrisIntermediateCompilationHarness<>("instancing", compiler,
                        ignored -> ignoredSources -> java.util.Optional.empty());

        GlProgram first = harness.get("first");
        require(first == IrisUnavailableGlProgram.INSTANCE,
                "empty Iris factory must return the unavailable sentinel");
        harness.delete();

        GlProgram second = harness.get("second");
        require(second == IrisUnavailableGlProgram.INSTANCE,
                "Flywheel deleteAll cache clear must leave the harness reusable");
        harness.delete();
    }


    private static void testHarnessFallsBackToStockCompiler() {
        java.util.concurrent.atomic.AtomicInteger fallbackCalls = new java.util.concurrent.atomic.AtomicInteger();
        CompilationHarness.KeyCompiler<String> irisCompiler = (key, loader, shaderCache, programLinker) -> {
            GlShader vertex = shaderCache.compile(GlslVersion.V150, ShaderType.VERTEX,
                    "fallback_vertex_" + key, ignored -> { },
                    List.of(component("fallback_vertex_" + key, "void main() {}")));
            GlShader fragment = shaderCache.compile(GlslVersion.V150, ShaderType.FRAGMENT,
                    "fallback_fragment_" + key, ignored -> { },
                    List.of(component("fallback_fragment_" + key, "void main() {}")));
            return programLinker.link(List.of(vertex, fragment), ignored -> { });
        };
        CompilationHarness.KeyCompiler<String> stockCompiler = (key, loader, shaderCache, programLinker) -> {
            fallbackCalls.incrementAndGet();
            return IrisUnavailableGlProgram.INSTANCE;
        };
        CompilationHarness<String> stock =
                new CompilationHarness<>("instancing", null, stockCompiler);
        IrisIntermediateCompilationHarness<String> harness =
                new IrisIntermediateCompilationHarness<>("instancing", irisCompiler,
                        ignored -> ignoredSources -> java.util.Optional.empty(), stock);

        GlProgram result = harness.get("unsupported");
        require(result == IrisUnavailableGlProgram.INSTANCE,
                "fallback must return the original Flywheel compiler result");
        require(fallbackCalls.get() == 1,
                "unsupported Iris program must invoke the original Flywheel compiler");
        harness.delete();

        // Flywheel's PipelineCompiler.deleteAll() is a reusable cache clear.
        // The Iris wrapper and its stock fallback must both remain usable after it.
        GlProgram afterCacheClear = harness.get("unsupported-after-cache-clear");
        require(afterCacheClear == IrisUnavailableGlProgram.INSTANCE,
                "stock fallback must remain available after the wrapper cache is cleared");
        require(fallbackCalls.get() == 2,
                "a post-clear unsupported key must be compiled by the stock fallback again");
        harness.delete();
    }


    private static void testHarnessFallsBackWhenFactoryProviderThrows() {
        java.util.concurrent.atomic.AtomicInteger fallbackCalls = new java.util.concurrent.atomic.AtomicInteger();
        CompilationHarness.KeyCompiler<String> irisCompiler = (key, loader, shaderCache, programLinker) -> {
            throw new AssertionError("Iris compiler must not run when factory resolution fails");
        };
        CompilationHarness.KeyCompiler<String> stockCompiler = (key, loader, shaderCache, programLinker) -> {
            fallbackCalls.incrementAndGet();
            return IrisUnavailableGlProgram.INSTANCE;
        };
        CompilationHarness<String> stock =
                new CompilationHarness<>("instancing", null, stockCompiler);
        IrisIntermediateCompilationHarness<String> harness =
                new IrisIntermediateCompilationHarness<>("instancing", irisCompiler,
                        ignored -> { throw new IllegalStateException("synthetic factory failure"); }, stock);

        GlProgram result = harness.get("factory-failure");
        require(result == IrisUnavailableGlProgram.INSTANCE,
                "factory failure must preserve the stock Flywheel result");
        require(fallbackCalls.get() == 1,
                "factory resolution failure must invoke the original Flywheel compiler");
        harness.delete();
    }

    private static SourceComponent component(String name, String source) {
        return new SourceComponent() {
            @Override public Collection<? extends SourceComponent> included() { return List.of(); }
            @Override public String source() { return source; }
            @Override public String name() { return name; }
        };
    }


    private static void expectFailure(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
