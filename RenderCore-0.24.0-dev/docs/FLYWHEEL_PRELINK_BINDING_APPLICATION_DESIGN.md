# Flywheel pre-link binding application design

## Decision

Do not replay Flywheel's `preLink` callback against an Iris-owned `ShaderInstance`. The callback is a pre-link contract: OpenGL attribute and fragment-output bindings must be established before the native program is linked. Calling it after Iris has linked the program cannot repair locations and may target a program that is not current.

The existing `FlywheelPreLinkBindingRecorder` is the correct first boundary: execute the callback against a recorder, capture only declarative name/location pairs, and reject every operation outside that contract. It must remain disconnected from the live linker until the source transformation is proven.

## Callback execution and recorder trust boundary

The audited Flywheel source revision calls `preLink.accept(out)` after attaching both shader objects and immediately before `glLinkProgram(handle)` in the stock `ProgramLinker`. `ProgramStitcher.compile` supplies the stored callback to that linker, then invokes `postLink` on the returned program. The custom `IrisIntermediateProgramLinker` overrides `link` and never invokes the supplied callback; this is the exact point where the contract is currently dropped.

The target `PipelineCompiler` callback body in the audited source contains only the six `bindAttribLocation` and seven `bindFragDataLocation` calls recorded by the prototype. `GlProgram` implements those through GL calls on its native handle. The recorder overrides the GL-touching instance methods on `GlProgram`, but it is not a general sandbox: it cannot intercept direct static LWJGL calls or unrelated side effects inside an arbitrary callback. Do not treat `capture(Consumer<GlProgram>)` as safe for untrusted callbacks. Its current safety argument is limited to the inspected target Flywheel callback body.

## Safe application point

The only viable integration point for the current vertex-only composition path is before Iris compiles/links the composed vertex source:

1. Capture the callback at the start of `IrisIntermediateProgramLinker.link`, using the recorder only for the trusted target Flywheel callback.
2. Pass the immutable binding snapshot alongside the intermediate stage pair to the shader factory.
3. Apply only the six Flywheel vertex attribute locations to the final composed vertex translation unit, after Flywheel source composition but before Iris compiles/links it.
4. Leave the Iris-owned fragment source, output declarations, and framebuffer directives untouched. Do not apply Flywheel's seven standalone fragment-output bindings to this stage.
5. Reparse and validate the transformed vertex translation unit. Reject the program if any required vertex binding cannot be represented unambiguously.
6. Only then construct the Iris `ShaderInstance`.

This requires extending the factory input contract; it must not be implemented by calling `bindAttribLocation` or `bindFragDataLocation` on the returned `GlProgram`.

## Exact resolved-artifact bytecode verification

In addition to the reflective ABI/member-presence test, `FlywheelTargetBytecodeSmokeTest` now reads class bytes from the resolved test-runtime Flywheel dependency using ASM. It checks that:

- `PipelineCompiler` registers a `ProgramStitcher.preLink` callback; the test follows the invokedynamic handle to that exact lambda body and verifies it contains only the 13 expected `GlProgram.bindAttribLocation` / `bindFragDataLocation` calls with their exact names and locations;
- `Compile$ProgramStitcher.compile` passes its stored `preLink` callback before delegating to `ProgramLinker.link`;
- `ProgramLinker.linkInternal` invokes the supplied `Consumer.accept` before `GL20.glLinkProgram`;
- `GlProgram.bindAttribLocation` and `bindFragDataLocation` delegate to the expected LWJGL OpenGL entry points;
- `CompilationHarness.delete` iterates cached programs through `GlObject.delete`, `GlObject.delete` dispatches native deletion before invalidating its handle, and `GlProgram.deleteInternal` delegates to `GL20.glDeleteProgram`.

This proves those narrow bytecode properties for the jar actually resolved on the smoke-test runtime classpath. It does not prove the artifact's provenance, suffix-to-source-commit mapping, shader declaration contract, or the correctness of a live Iris integration. Keep those claims separate.

## Current Iris fragment-stage boundary

The target Flywheel 1.0.7-48 release-line `PipelineCompiler` source revision audited for this branch (`dbc2c6318e7626298948e6d75734350a2cd99044`) confirms that the callback binds six vertex attributes and seven fragment-output names. The seven output bindings intentionally include alternatives that share locations: `_flw_outputColor`, `_flw_depthRange_out`, `_flw_coeffs0`, and `_flw_accumulate` all bind to location 0; coefficient outputs 1–3 bind to locations 1–3. The upstream comment explicitly says the OIT output groups are guarded by compile-time defines and only one group is declared by each OIT pass. Binding absent names is a no-op in the stock GL linker.

That stock behavior must not be copied mechanically into the current Iris intermediate path:

- `IrisIntermediateProgramLinker` receives both Flywheel stage sources, but the current factory contract uses the Flywheel vertex source to compose an Iris vertex program.
- The Iris `ProgramSource` retains ownership of the shaderpack fragment stage. The Flywheel fragment source is retained for validation/diagnostics and is not substituted as Iris's fragment shader.
- Therefore, the six Flywheel vertex attribute locations are the only part of this callback that is a candidate for the current composed Iris program.
- The seven Flywheel fragment-output locations belong to Flywheel's standalone fragment program and must not be applied to the shaderpack's Iris fragment stage. Iris's fragment outputs and framebuffer routing remain Iris-owned.
- This does not solve Flywheel OIT integration. OIT requires the corresponding pass graph, framebuffer attachments, and draw/state behavior; adding output qualifiers alone would be incorrect.

The fragment-stage branch in `FlywheelPreLinkBindingApplier` is consequently an isolated GLSL utility/test surface, not an approved integration step for `IrisIntermediateProgramLinker`. Keep it disconnected unless a future renderer deliberately composes and owns the Flywheel fragment stage as well.

The source cross-check is against the recorded upstream revision above. The published artifact suffix-to-commit mapping remains unverified; do not describe this as decompilation or bytecode proof of the resolved jar.

## AST transformation rules

The transformation must be declaration-aware, not regex replacement:

- Match only top-level vertex `in` declarations by exact identifier.
- Match only top-level fragment `out` declarations by exact identifier.
- Add `layout(location = N)` to a declaration only when it has no explicit location.
- If an explicit location already exists, accept only an exact match; otherwise reject.
- Reject missing declarations for bindings that are required by the composed stage. Do not silently drop a binding.
- Reject location collisions between distinct active declarations in the same stage, except where the GLSL interface explicitly permits a shared location (no such exception is assumed by this prototype).
- Preserve interpolation qualifiers, precision qualifiers, arrays, interface blocks, and preprocessor directives.
- Handle multiple declarators in one declaration only if the AST can assign and validate each identifier independently; otherwise fail closed.
- Do not infer a binding from a declaration's order.

## Output bindings and OIT

The seven Flywheel fragment output bindings include several alternative OIT outputs that are not necessarily declared simultaneously. The transformation must distinguish inactive/absent alternative outputs from an active required output. It must not synthesize missing output variables or assume all seven outputs coexist. The selected OIT pipeline/program mode must provide the expected active output set, or the factory must reject the source pair.

## Validation gates

Before wiring this into the live factory:

1. Add AST tests for absent declarations, matching and conflicting explicit locations, duplicate locations, arrays, multiple declarators, interface blocks, and preserved qualifiers/directives.
2. Feed the actual callback produced by the target Flywheel `PipelineCompiler` into the recorder; do not rely only on a hand-written copy of the expected bindings.
3. Compare the transformed declarations against the six Flywheel vertex attributes and each supported OIT output variant.
4. Verify the exact resolved `1.0.7-48` artifact's callback and declaration contract. The upstream `1.21.1/dev` source cross-check is not a substitute for this.
5. Keep the Iris/Flywheel runtime gate closed until OpenGL integration tests pass with shaderpacks and without shaderpacks.

## Current safety boundary

No runtime linker, shader factory, renderer gate, or default configuration is changed by this design note. The GL handle lease remains unrelated to the current Iris-owned program path and must not be wired into it.
