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

## PipelineCompiler installation seam — verified against Flywheel 1.0.7-48

The Flywheel source revision used for the 1.0.7-48 release-line ABI audit is `dbc2c6318e7626298948e6d75734350a2cd99044`. The artifact-suffix-to-commit mapping has not been independently confirmed from published Maven metadata, so this is a source-revision reference for the target release line, not a claim that the suffix mapping is proven. In that source:

- `PipelineCompiler` is final and stores a private `CompilationHarness<PipelineProgramKey>`.
- Its package-private static `create(...)` builds a `Compile.ProgramStitcher<PipelineProgramKey>` and ends by calling `ProgramStitcher.harness(marker, sources)`.
- `ProgramStitcher` implements `CompilationHarness.KeyCompiler`; its `compile(key, loader, shaderCache, programLinker)` method compiles both stages through the supplied cache and links them through the supplied linker.
- `PipelineProgramKey` exposes `contextShader()` and `light()`, which are sufficient to derive the non-shadow Flywheel program role and the light-LUT vertex rewrite mode.

This gives a narrow future installation seam: a version-gated Mixin redirect of the `ProgramStitcher.harness(String, ShaderSources)` invocation inside `PipelineCompiler.create`. The redirect can pass the original stitcher directly as the `KeyCompiler` to `IrisIntermediateCompilationHarness`; it does not need reflection into Flywheel's private harness fields or a copied implementation of Flywheel's large pipeline builder.

The per-key role mapping is:

- `ContextShader.DEFAULT` → `FlywheelProgramRole.BLOCK`
- `ContextShader.EMBEDDED` → `FlywheelProgramRole.EMBEDDED`
- `ContextShader.CRUMBLING` → `FlywheelProgramRole.CRUMBLING`

The IrisFLW reference's `useLightLut` rule is also derivable from public Flywheel key data: true for `LightShaders.FLAT` and `LightShaders.SMOOTH`, or for `LightShaders.SMOOTH_WHEN_EMBEDDED` when the context is `EMBEDDED`; false otherwise. This is a material/light-mode decision, not a Sable-presence toggle.

Important boundary: `PipelineProgramKey` does not carry a shadow-pass flag. Shadow program resolution must remain a separate explicit path; do not infer shadow rendering from a material or context enum.

**Do not install or activate this harness on its own.** The stock Flywheel DrawManager does not yet supply Iris G-buffer/shadow matrices, Flywheel per-draw material/base-instance uniforms, the correct texture state, or OIT integration. A harness-only redirect would hand an Iris-owned program to a draw path that is not yet Iris-aware. Keep the installation gated until the custom DrawManager is implemented and its sentinel skip, uniform binding, state restoration, and shadow/OIT behavior are connected.

## Deliberate limitations

This is not yet connected to Flywheel's live `PipelineCompiler`, `InstancedDrawManager`, `IndirectDrawManager` or backend registration. No custom DrawManager exists yet, and no shaderpack-aware per-draw material, matrix, lighting, shadow or OIT state is supplied. The harness is a reusable compilation primitive, not an activated renderer.

The cache and harness are render-thread confined. Their invalidation must run on the render thread because the wrapper invalidates Flywheel handles and Iris owns actual shader destruction. Iris pipeline replacement must invalidate wrappers before the old pipeline is destroyed.

No runtime tests on the target NeoForge 1.21.1 / Iris / MakeUp stack are claimed.

## Next DrawManager binding contract

The existing IrisFLW reference draw path demonstrates that `ShaderInstance.apply()` alone is insufficient. A real RenderCore DrawManager/program adapter must supply at least:

- Iris G-buffer projection, model-view and derived normal matrices for world rendering; shadow projection/model-view matrices for shadow rendering.
- Flywheel `_flw_baseVertex`, `_flw_baseInstance`, packed material uniforms and atlas dimensions.
- Sable-aware signed/unsigned uniform types for `_flw_baseVertex` and `_flw_packedMaterial`; do not assume one GLSL integer representation for both Sable states.
- The active environment's per-draw setup, instance-buffer sampler binding, diffuse/overlay/light textures, and Flywheel material GL state.
- A separate crumbling path using the breaking texture and base-instance selection.
- OIT's depth-range, coefficient-generation, evaluation and composite passes. These must be shaderpack-compatible; Flywheel's standalone OIT programs cannot be reused blindly with Iris.

The draw loop must skip `IrisUnavailableGlProgram.INSTANCE` before binding or submitting a mesh. It must restore GL state on every exit path and invalidate cached Iris wrappers before their owning pipeline is destroyed.


### Sable boundary

When Sable is loaded, the intermediate vertex preprocessing now adds the IrisFLW-compatible `IRISFLW_SABLE_COMPAT` define. This only enables conditional source branches that explicitly consume that define; it is not a claim of complete Sable lighting integration. The current RenderCore source composition does not yet port IrisFLW's Sable lighting-scene ID/matrix, render-origin and sky-light-scale handling, nor its `flw_light` / `flw_lightFetch` return-value guards. Until those semantics are implemented and tested, Sable shaderpack rendering must remain fail-closed rather than treating signed integer uniform uploads alone as full compatibility.
