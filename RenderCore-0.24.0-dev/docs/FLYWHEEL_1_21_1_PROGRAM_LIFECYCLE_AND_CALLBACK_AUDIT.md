# Flywheel 1.21.1 program lifecycle and callback contract audit

## Evidence boundary

RenderCore targets `dev.engine-room.flywheel:flywheel-neoforge-1.21.1:1.0.7-48`. The source cross-check below was read from the upstream Flywheel 1.21.1 release-line source revision `dbc2c6318e7626298948e6d75734350a2cd99044`. The new `FlywheelTargetBytecodeSmokeTest` additionally inspects class bytes loaded from the resolved test-runtime dependency. It verifies the target `PipelineCompiler` registers `ProgramStitcher.preLink` and contains the exact six vertex and seven fragment-output bindings; `ProgramStitcher.compile` forwards the pre-link lambda before `ProgramLinker.link` and reaches post-link afterward; `ProgramLinker.linkInternal` invokes the callback before `glLinkProgram`; and the cached-program deletion path reaches `GlProgram.deleteInternal` / `glDeleteProgram`. It does not prove artifact provenance or every method in the source audit.

Upstream files inspected:
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/CompilationHarness.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java`

## Ownership findings

1. `ProgramLinker.link` creates a stock `GlProgram` only on its own stock path. It attaches compiled shaders, calls the supplied `preLink` callback, links, and deletes the stock wrapper on link failure.
2. `CompilationHarness` owns the `GlProgram` instances returned by its `KeyCompiler`, stores them in its `programs` map, and calls `GlObject.delete()` for each cached value during `delete()`.
3. `GlObject.delete()` calls `deleteInternal(handle)` and then invalidates the wrapper. Stock `GlProgram.deleteInternal` calls `glDeleteProgram(handle)`.
4. RenderCore's `IrisIntermediateProgramLinker` does not call `super.link`; it creates an Iris `ShaderInstance` through the factory and returns an `IrisShaderInstanceGlProgram`. Therefore it does not create a temporary stock `GlProgram` and does not transfer a native handle out of one.
5. `IrisShaderInstanceGlProgram.delete()` intentionally invalidates only the Flywheel-facing wrapper. It does not call `ShaderInstance.close()` or `glDeleteProgram`. Iris remains the native program owner.

Conclusion: the current Iris intermediate path has no stock-GlProgram-to-Iris-wrapper handle handoff. The added `FlywheelGlProgramHandleLease` is an isolated ownership primitive, not a fix for the current linker path. Do not wire it into this path unless a future design actually transfers a native handle between wrappers.

## Callback contract findings

`Compile.ProgramStitcher.compile` passes its `preLink` callback to `ProgramLinker.link`, then calls `postLink` on the returned program. The upstream `PipelineCompiler` configures both callbacks:

### preLink — currently not preserved by IrisIntermediateProgramLinker

The stock callback binds six vertex attributes before link:
- `_flw_aPos` -> 0
- `_flw_aColor` -> 1
- `_flw_aTexCoord` -> 2
- `_flw_aOverlay` -> 3
- `_flw_aLight` -> 4
- `_flw_aNormal` -> 5

It also binds the Flywheel fragment outputs before link:
- `_flw_outputColor` -> 0
- `_flw_depthRange_out` -> 0
- `_flw_coeffs0` -> 0
- `_flw_coeffs1` -> 1
- `_flw_coeffs2` -> 2
- `_flw_coeffs3` -> 3
- `_flw_accumulate` -> 0

`IrisIntermediateProgramLinker.link` currently ignores its `Consumer<GlProgram> preLink` argument. Calling it after the Iris `ShaderInstance` has already been created would be too late. This is a real compatibility gap for the six Flywheel vertex inputs unless the composed Iris vertex program and its `IrisVertexFormats.TERRAIN` path independently guarantee the same locations. The seven Flywheel fragment outputs are not part of the current composed Iris program: `IrisProgramSourceAdapter` retains Iris' original fragment source and directives. Do not treat Flywheel's output bindings as an Iris fragment-output requirement in this architecture.

A new isolated `FlywheelPreLinkBindingRecorder` prototype now executes the callback against a `GlProgram` recorder that captures attribute/output bindings without native GL calls and rejects unsupported operations. Its smoke test covers all six attributes, all seven fragment outputs, conflict rejection, and fail-closed behavior. This is only a contract-capture step: it does not yet apply the recorded locations to Iris GLSL and is not wired into the live linker.

The target callback is known from the audited source to contain only these binding calls. The recorder is not a sandbox for arbitrary callback code; direct static LWJGL calls cannot be intercepted. Its safety depends on the trusted target callback continuing to use only these `GlProgram` methods.

### postLink — invoked, but must be verified semantically

`Compile.ProgramStitcher.compile` does call `postLink.accept(key, out)` after the custom linker returns. Flywheel's post-link callback:
- calls `Uniforms.setUniformBlockBindings(program)`;
- binds the program;
- sets sampler bindings for `flw_diffuseTex`, `flw_overlayTex`, `flw_lightTex`, `_flw_depthRange`, `_flw_coefficients`, and `_flw_blueNoise`;
- invokes `pipeline.onLink()` and `contextShader.onLink(program)`;
- unbinds the program.

RenderCore's Iris wrapper inherits Flywheel's uniform-block and sampler helper methods while overriding `bind()` to call `ShaderInstance.apply()`. The callback is therefore reached by the existing `ProgramStitcher`, but the exact behavior must be checked against Iris' post-link uniform/sampler ownership and binding semantics. A Java call being made is not proof that the GL state is equivalent.

## Required next steps before enabling

1. Complete any additional bytecode checks needed for lifecycle paths not covered by the current smoke test.
2. Prove the final Iris vertex shader's input locations match all six Flywheel attribute bindings, including extended layout variants.
3. Keep Flywheel fragment-output/OIT bindings out of the current Iris fragment stage. If a future backend owns Flywheel fragment shaders, separately prove its active output/draw-buffer mapping for every OIT mode.
4. Trace the post-link uniform-block bindings, six sampler assignments, `pipeline.onLink`, and `contextShader.onLink` under Iris' program bind/apply semantics.
5. Add a guarded runtime probe for the post-link state before enabling the backend.
6. Keep the existing backend gate closed until all of the above and OpenGL integration validation pass.

## Current status

No renderer activation, gate bypass, or default change is included. The ABI and bytecode smoke tests run against the resolved test-runtime Flywheel dependency; the broader ownership and Iris integration conclusions remain partly source-contract analysis. No runtime validation with Iris, MakeUp, Create/Flywheel instancing, DH, or a real OpenGL driver is claimed.