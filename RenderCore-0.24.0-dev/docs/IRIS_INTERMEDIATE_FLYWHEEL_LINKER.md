# Iris intermediate Flywheel compilation and program linker

## What this adds

The Flywheel compilation path normally turns each assembled stage into a real OpenGL shader, then `ProgramLinker` creates and links a standalone GL program. That is not the correct ownership path for a shaderpack: Iris must own final preprocessing, shader compilation, program creation and pipeline lifetime.

This change adds three narrow primitives:

1. `IrisIntermediateCompilation` assembles Flywheel source and preserves Flywheel's generated/file `#line` mappings, but returns an `IrisIntermediateGlShader` source token instead of calling OpenGL shader compilation.
2. `IrisIntermediateShaderCache` mirrors Flywheel's component expansion and key caching while keeping those source tokens free of native GL objects.
3. `IrisIntermediateProgramLinker` receives the vertex/fragment source tokens and delegates final program creation to an injected Iris `ShaderInstanceFactory`. The resulting `ShaderInstance` is wrapped by the existing `IrisShaderInstanceGlProgram`.
4. `IrisIntermediateCompilationHarness` subclasses Flywheel's concrete `CompilationHarness`, overriding `get()` and `delete()` so it can be installed into existing `PipelineCompiler` instances without changing their field type. A per-key factory provider binds the resolved Iris program role before each compile.

## Important linker distinction

Flywheel's `ProgramStitcher` invokes its pre-link callback before calling the linker. The current pipeline's callback binds attribute and fragment-output locations. Iris has already compiled/linked the returned ShaderInstance by the time the custom linker returns, so replaying that callback would be too late and unsafe. The intermediate linker deliberately does not invoke it. Iris must own vertex-format and fragment-output binding through its own program creation path.

The post-link callback still runs after the linker returns. The wrapper exposes the Iris program handle to Flywheel's uniform helpers, while `bind()` delegates to `ShaderInstance.apply()`.

## Factory integration contract

A caller must provide a `ShaderInstanceFactory` tied to a specific active Iris pipeline and Flywheel program role. It should:

- Resolve the corresponding Iris `ProgramSource` with `IrisProgramSourceResolver`.
- Compose the resolved Iris vertex source with the intermediate Flywheel vertex source using `FlywheelIrisShaderFactory.createFromPreprocessedSources`.
- Keep the original Iris fragment/geometry/directive metadata; the Flywheel fragment source is retained in the intermediate pair for validation and diagnostics, not used to replace the shaderpack fragment stage.
- Reject stale pipeline generations, unsupported tessellation and any source/layout preflight failure.
- Return only an Iris-owned `ShaderInstance`; never compile or delete a separate GL program.

`IrisIntermediateShaderInstanceFactory.forResolvedProgram` now supplies the concrete bridge: it preprocesses both the resolved Iris vertex source and assembled Flywheel vertex source with Iris `StandardMacros` / `JcppProcessor`, then calls the existing AST composition and Iris ShaderInstance factory. It rejects missing stage sources and mismatched shadow role.

The factory closure captures a resolved pipeline generation, but `IrisFlywheelShaderFactory.create` rechecks active pipeline identity and generation immediately before creation. It must still be rebuilt when the program role or active pipeline changes.

## Deliberate limitations

This is not yet connected to Flywheel's live `PipelineCompiler`, `InstancedDrawManager`, `IndirectDrawManager` or backend registration. No custom DrawManager exists yet, and no shaderpack-aware per-draw material, matrix, lighting, shadow or OIT state is supplied. The harness is a reusable compilation primitive, not an activated renderer.

The cache and harness are render-thread confined. Their invalidation must run on the render thread because the wrapper invalidates Flywheel handles and Iris owns actual shader destruction. Iris pipeline replacement must invalidate wrappers before the old pipeline is destroyed.

No runtime tests on the target NeoForge 1.21.1 / Iris / MakeUp stack are claimed.
