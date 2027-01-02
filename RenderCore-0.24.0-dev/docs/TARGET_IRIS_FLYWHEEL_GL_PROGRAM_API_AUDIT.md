# Target Iris/Flywheel GL Program API Audit

## Scope and pinned source identities

This audit checks whether the runtime-program integration model observed in Celeritas is supported by the source snapshots RenderCore actually targets.

- Iris source: `IrisShaders/Iris`, release-aligned source commit `eb7afb99f747cc8ed5ee4072119539035d33cefd`, corresponding to the Iris 1.8.14 line used for the 1.8.14 beta.1 target.
- Flywheel source: `Engine-Room/Flywheel`, pinned source commit `b6181168d8669210eb22ab094b000dae244da704`, Flywheel 1.0.7 source line.
- Celeritas reference: `GTNewHorizons/Celeritas`, commit `9817bae4a5c14418ab7cc502727f697fa2512534`.

This is a source/API audit, not bytecode inspection of the exact published Iris NeoForge or Flywheel 1.0.7-48 JARs. The source identities and version metadata should be rechecked against the exact runtime artifacts before implementation is merged.

## Finding: target Iris exposes the runtime builders Celeritas uses

The inspected Iris source contains the same public APIs used by Celeritas' `ClrwlProgram.postLink(...)`:

- `ProgramUniforms.builder(name, programId)` and `Builder.buildUniforms()`;
- `ProgramSamplers.builder(programId, reservedTextureUnits)`, `Builder.addExternalSampler(...)`, and `Builder.build()`;
- `ProgramImages.builder(programId)` and `Builder.build()`;
- `CommonUniforms.addDynamicUniforms(uniformBuilder, FogMode)`;
- `IrisRenderingPipeline.getCustomUniforms()`;
- `CustomUniforms.assignTo(uniformBuilder)` and `mapholderToPass(uniformBuilder, program)`;
- public `IrisRenderingPipeline.addGbufferOrShadowSamplers(samplers, images, flipped, isShadowPass, hasTexture, hasLightmap, hasOverlay)`.

The target pipeline's `addGbufferOrShadowSamplers` implementation wires render-target samplers, custom textures, Iris level/depth/noise samplers, custom images, and shadow samplers/images. This is the important supported seam for a custom Flywheel GL program to participate in the active shaderpack's resource ecosystem without pretending it is an Iris `ShaderInstance`.

The relevant source paths are:

- `common/src/main/java/net/irisshaders/iris/gl/program/ProgramUniforms.java`
- `common/src/main/java/net/irisshaders/iris/gl/program/ProgramSamplers.java`
- `common/src/main/java/net/irisshaders/iris/gl/program/ProgramImages.java`
- `common/src/main/java/net/irisshaders/iris/pipeline/IrisRenderingPipeline.java`
- `common/src/main/java/net/irisshaders/iris/uniforms/CommonUniforms.java`
- `common/src/main/java/net/irisshaders/iris/uniforms/custom/CustomUniforms.java`

## Finding: Flywheel's existing linker can provide the program handle and preserve pre-link behavior

The pinned Flywheel source has:

- non-final `GlProgram(int handle)`, with public `bind()`, `handle()`, uniform setters, and inherited `delete()`;
- public `GlObject.handle()`;
- `ProgramLinker.link(List<GlShader>, Consumer<GlProgram> preLink)`, which creates the GL program, attaches the compiled shaders, invokes the supplied `preLink` callback, links, validates link status, and deletes the handle on link failure.

This means the existing Flywheel link path already has the correct pre-link callback for attribute/output binding. A custom Iris-aware program must not skip that callback (the existing RenderCore intermediate linker intentionally does not replay it after Iris has already linked a different program).

A narrow wrapper design is technically possible without copying Flywheel's GL link implementation:

1. Let Flywheel's `ProgramLinker.link(...)` run normally, including its pre-link callback and link validation.
2. On successful return, read the returned wrapper's public `handle()`.
3. Construct an Iris-aware subclass of Flywheel `GlProgram` around that same handle.
4. Abandon the temporary plain `GlProgram` wrapper without calling `delete()`; `GlObject` has no finalizer or automatic native deletion. The new subclass becomes the sole live owner and sole object through which the linked handle is deleted.
5. In a post-link initialization method, build Iris `ProgramUniforms`, `ProgramSamplers`, and `ProgramImages` against that handle, attach the active pipeline's custom uniforms and G-buffer/shadow resources, and establish Flywheel uniform-block bindings.
6. Override `bind()` to call `super.bind()`, then update Iris samplers, dynamic uniforms, custom uniforms, and images. Provide a paired unbind path that clears Iris' active uniform/sampler listener state as well as unbinding the GL program.

This wrapper is an ownership-transfer pattern, not a second GL program and not two owners. The implementation must ensure the original plain wrapper is never deleted after the Iris-aware wrapper is created. If that invariant cannot be guaranteed in the actual linker integration, use a dedicated linker that constructs the subclass before linking instead.

## Why Iris ProgramBuilder is not the preferred integration seam

Iris `ProgramBuilder.begin(...)` compiles and links its own GL program through `ProgramCreator`, then returns an Iris `ProgramBuilder` which builds an Iris `Program`. It does not wrap an already linked Flywheel handle. Its `bindAttributeLocation` method is exposed after `begin()` has already linked the program, so it is not a substitute for Flywheel's pre-link callback.

For the Flywheel integration, the lower-level Iris builders (`ProgramUniforms`, `ProgramSamplers`, `ProgramImages`) are the correct pieces to attach Iris runtime state to the existing Flywheel-linked program. Do not route the program through Iris `ProgramBuilder` unless the ownership and pre-link contract is deliberately redesigned.

## Required post-link setup contract

A candidate `IrisFlywheelGlProgram` should perform the following once per linked program:

1. Capture the owning `IrisRenderingPipeline` identity and the correct pass context (normal G-buffer vs shadow; before- vs after-translucent flip supplier).
2. Build Iris dynamic common uniforms with the correct Flywheel fog mode.
3. Assign the pipeline's `CustomUniforms` to the uniform builder and map the holder to the linked program.
4. Register only active Flywheel external samplers at collision-free texture units. Preserve RenderCore's active-uniform-based T4/T5/T6 reservation policy; do not copy Celeritas' unconditional reservation of all sampler units.
5. Call `addGbufferOrShadowSamplers` with pass-correct flipped-target supplier and verified texture/lightmap/overlay flags.
6. Build uniform, sampler, and image bindings only after all registrations are complete.
7. Apply Flywheel uniform-block bindings after successful link.
8. During bind, update Iris samplers/uniforms/custom uniforms/images and Flywheel per-draw uniforms in a deterministic order.
9. During unbind/reload/delete, clear active Iris uniform/sampler listener state and release the GL handle exactly once.

## What this does not solve

This confirms a viable target-version runtime integration seam, not a working renderer. It does not compose Flywheel material/light/fog/cutout logic with shaderpack fragment code, define final fragment outputs, implement OIT, crumbling, shadows, Sable, or indirect rendering, or establish that a MakeUp shaderpack provides the required programs. Fragment source composition and program cache identity remain separate blockers.

The existing RenderCore fragment gate must remain fail-closed. No backend support predicate should be enabled based on this API audit alone.

## Verification limits

- No exact published Iris or Flywheel JAR was bytecode-inspected.
- No source code was compiled against the exact runtime dependencies in this audit.
- No OpenGL driver compile/link, Iris/MakeUp/DH/Create, FPS, or in-game test is claimed.
- Documentation only; no runtime behavior or capability gate changes.

## Relationship to the current RenderCore linker

The current `IrisIntermediateProgramLinker` deliberately routes Flywheel stage sources into `IrisIntermediateShaderInstanceFactory`. That factory creates an Iris `ShaderInstance` through the pipeline's `ShaderCreator` path and returns an `IrisShaderInstanceGlProgram` adapter. Its `link(...)` override does not invoke Flywheel's `preLink` callback because the Iris shader has already been linked by the time the adapter receives it.

That behavior is correct for the current Iris-owned ShaderInstance experiment, but it is not the linker to evolve into a Flywheel-owned GL program by simply adding Iris runtime builders. The two paths have different link ownership and pre-link contracts.

Keep the existing intermediate ShaderInstance path separate and fail-closed. A future Flywheel-owned path should have its own linker/factory and its own program type. It can use the stock Flywheel `ProgramLinker` to preserve pre-link behavior, then wrap the returned raw handle in an Iris-aware `GlProgram` subclass as described above. Its post-link initializer must receive the exact active pipeline and pass-specific flipped-target supplier; it must not reuse stale pipeline state from a prior reload.

The first useful implementation milestone is not backend registration. It is an isolated source-level program wrapper with deterministic post-link setup, bind/unbind, and single-owner deletion tests, followed by a composed GLSL fixture that exercises the real Flywheel fragment ABI. Only after those pass should the instancing Engine/DrawManager path be connected.


## Runtime sampler-reservation hook and ABI regression guard

The constructor seam is now implemented as a narrowly scoped client Mixin in `IrisExtendedShaderSamplerReservationMixin`.

- It targets only the exact `ExtendedShader` constructor descriptor and the exact `ProgramSamplers.builder(int, Set)` invocation.
- MixinExtras `@Local(argsOnly = true)` captures the constructor's `String name` parameter at that invocation. The helper requires both that exact name and the active same-thread `FlywheelIrisShaderCreationScope`.
- Ordinary Iris shader construction retains the original `WORLD_RESERVED_TEXTURE_UNITS`; only the positively scoped RenderCore Flywheel program receives T4/T5/T6.
- The Mixin plugin additionally requires the exact reserved field, the exact builder call, and the `SamplerLimits.get()` / `getMaxTextureUnits()` ABI before applying the Mixin.
- NeoForge 21.1.265 supplies MixinExtras 0.5.5 at runtime; RenderCore uses a compile-only dependency and does not bundle it.

### Important argument correction

The exact Iris source shows that `ProgramSamplers.builder(int, Set)` receives `this.getId()` as its first argument. That value is the OpenGL program handle, **not** a texture-unit count. The hook therefore reads the allocator limit from Iris' own `SamplerLimits.get().getMaxTextureUnits()` singleton and modifies only the second argument (the reserved-unit set).

A dedicated `IrisExtendedShaderSamplerMixinBytecodeSmokeTest` now guards this distinction against the resolved target artifact and the compiled Mixin class. It verifies:
- the exact target constructor calls `ProgramSamplers.builder` with `ShaderInstance.getId()` as its first argument;
- the handler obtains the texture-unit limit from `SamplerLimits`, never from `Args[0]`;
- the handler reads/replaces only the reserved-set argument `Args[1]`;
- the exact constructor/invocation descriptors remain pinned; and
- the shader-name parameter is captured with `@Local(argsOnly = true)`.

The test is wired into Gradle `check`. This is a bytecode/ABI regression guard, not a live Mixin application or GL test. The hook still requires in-game validation of sampler assignments, repeated `ShaderInstance.apply()`, active shaderpack sampler capacity, and Flywheel texture bindings before any renderer gate may be enabled.
