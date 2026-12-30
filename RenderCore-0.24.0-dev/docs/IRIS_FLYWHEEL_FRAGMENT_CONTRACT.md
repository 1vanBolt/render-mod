# Iris/Flywheel fragment contract proposal

## Status

Design/audit only. This document does not enable the fragment gate, register a backend, or claim runtime compatibility. The current `IrisFlywheelFragmentStageGate` must remain closed.

Target stack: Minecraft 1.21.1, NeoForge, Flywheel 1.0.7-48, Iris 1.8.14. The Flywheel behavior below is checked against the release-related source commit `dbc2c6318e7626298948e6d75734350a2cd99044`. Iris implementation details must be revalidated against the exact 1.8.14 artifact before code relies on internal APIs; the upstream source links below are architectural references, not a declaration that the current default branch equals 1.8.14.

## Executive decision

Do not try to concatenate the Flywheel fragment source after the Iris shaderpack fragment, and do not replace the Iris fragment with Flywheel's `main.frag`.

The two fragment programs have different owners and different output contracts:

- Iris owns the G-buffer program identity, shaderpack preprocessing/patching, render-target directives, alpha/blend policy, shaderpack uniforms/samplers, and the final writes into Iris render targets.
- Flywheel owns per-instance decoding and its material fragment pipeline: material callback, light shader, cutout predicate, fog callback, crumbling, debug path, and optional OIT passes.
- RenderCore must bridge the inputs and explicitly decide which Flywheel material operations are supported by the selected Iris program role. It must not silently run both pipelines or silently discard one.

The first useful implementation should be a deliberately narrow Iris-native G-buffer path, not a general-purpose Flywheel fragment compiler. Custom Flywheel material fragments, custom light/fog shaders, Flywheel cutout, crumbling and Flywheel OIT remain unsupported until separately implemented and tested.

## Why naive composition is wrong

Flywheel 1.0.7-48's instancing fragment entry point:

1. Includes `internal/common.frag` and the instancing light implementation.
2. Unpacks `_flw_packedMaterial` into fog/cutout indices and material properties.
3. Calls `_flw_main()`.

The shared `_flw_main()` then samples the Flywheel diffuse texture, invokes `flw_materialFragment()`, applies crumbling, calls `flw_shaderLight()`, evaluates cutout, cardinal diffuse lighting, overlay/lightmap, debug output, fog, and one of the OIT output modes or `_flw_outputColor`.

Sources:
- [Flywheel 1.0.7-48 instancing fragment entry point](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/main.frag)
- [Flywheel 1.0.7-48 shared fragment implementation](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag)
- [Flywheel 1.0.7-48 PipelineCompiler](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)

The compiler assembles a fragment program from API implementation declarations, the selected material fragment, fragment components, fog, light, cutout and the pipeline's fragment entry point. OIT defines and fragment output bindings are part of that compilation contract, not optional decoration.

Iris' shaderpack fragment is not a generic output function that can be appended to Flywheel's `main`. It may declare its own inputs, uniforms, alpha behavior, render-target directives and outputs, and Iris patches/preprocesses it as part of the selected G-buffer program. A second `main`, conflicting output declarations, or a guessed output mapping is not acceptable.

Iris-Flywheel-Compat is useful architectural evidence, but not proof that fragment semantics are solved: its linker defaults `PATCH_FRAG=false` and selects the Iris fragment in that mode. Its optional patcher must not be treated as a complete Flywheel fragment-entry/output integration without tests for the actual generated shader and render targets.

## Ownership contract

| Concern | Owner | Rule for the first supported subset |
| --- | --- | --- |
| Shaderpack program role (terrain/block/shadow/damaged) | Iris resolver + RenderCore role mapper | Resolve against the active pipeline generation; no guessed fallback role. |
| Shaderpack fragment source and preprocessing | Iris | Preserve Iris source as the final fragment program. Run the exact Iris preprocessing/patch path for the selected program. |
| Flywheel instance fetch/decode | Flywheel vertex/pipeline ABI, adapted by RenderCore | Preserve instance attributes and base offsets; validate generated varyings against the selected Iris vertex/fragment pair. |
| Terrain attributes (UV, light, overlay, normal, entity ID, Iris extensions) | RenderCore vertex adapter | Every consumed Iris input must have a proven source and matching type/location. |
| Default material texture/color behavior | Iris G-buffer path, only after equivalence proof | Do not also sample/apply it in Flywheel if Iris already does so. |
| Custom `MaterialShaders.fragmentSource()` | Flywheel | Reject until a documented adapter contract exists. |
| Custom `LightShader` | Flywheel | Reject unless translated into Iris-compatible inputs/operations with parity tests. |
| Flywheel fog callback | Flywheel | Do not apply on top of Iris shaderpack fog. Either prove a neutral/default callback or reject. |
| Cutout predicate | Flywheel material | Do not silently drop. First subset must prove it is neutral/default or map it to Iris alpha-test semantics without changing shaderpack directives. |
| Iris alpha test, blend and render-target directives | Iris | Never overwrite with Flywheel's standalone output or blend assumptions. |
| Flywheel overlay/lightmap sampling | Flywheel material pipeline | Map required coordinates/flags into Iris inputs and let the Iris fragment consume them; no duplicate sampling. |
| Crumbling | Flywheel + Minecraft breaking pass | Reject for initial subset until texture, UV, alpha and render-state path are implemented. |
| Flywheel OIT | Flywheel | Disable/reject. Iris shaderpack transparency and its targets remain owned by Iris. No Flywheel OIT output may be bound to Iris attachments by assumption. |
| Shadow program | Iris shadow pipeline + RenderCore role mapper | Separate program role and shadow lifecycle; do not infer shadow from a generic material flag. |
| Samplers/uniforms | Iris owns pack bindings; RenderCore supplies only documented Flywheel bridge uniforms | Detect unit collisions and absent uniforms; never stomp Iris-owned sampler assignments. |

## Proposed capability tiers

### Tier 0 — current state

- No Flywheel fragment source is accepted.
- No Iris/Flywheel instanced program is made available.
- The backend cannot register or submit geometry.
- This is the current behavior and must remain the default.

### Tier 1 — candidate for first implementation (not yet enabled)

A candidate narrow path may be considered only when all checks below pass:

- Iris active program role resolves unambiguously to the expected terrain/block/shadow shader.
- Flywheel material uses the exact standard/default shader pair and default material behavior verified for the target Flywheel build.
- No custom material fragment, custom light shader, custom fog callback or custom cutout behavior is present.
- No crumbling pass.
- No Flywheel OIT mode; only an Iris-owned G-buffer pass.
- Required Iris terrain varyings are produced with correct type, interpolation qualifier, location and semantic mapping.
- Iris fragment source remains the sole final fragment entry point and retains its own directives, outputs, alpha/blend behavior, samplers and shaderpack-specific effects.
- A generated shader fixture proves that Flywheel's instance data reaches the Iris fragment without a duplicate texture/light/fog application.

If Flywheel's standard material cannot be proven equivalent to the Iris terrain input contract, Tier 1 remains unavailable. Do not infer support merely because `StandardMaterialShaders.DEFAULT` is selected.

### Important correction: Flywheel's builder defaults are not neutral

Flywheel 1.0.7-48 `SimpleMaterial.Builder` defaults to:

- `StandardMaterialShaders.DEFAULT`;
- `FogShaders.LINEAR` (not `NONE`);
- `CutoutShaders.OFF`;
- `LightShaders.SMOOTH_WHEN_EMBEDDED` (not a no-op);
- block atlas texture, `useOverlay=true`, `useLight=true`, `CardinalLightingMode.ENTITY`, and ambient occlusion enabled;
- opaque transparency and color+depth write mask.

Source: [Flywheel 1.0.7-48 SimpleMaterial](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java), [FogShaders](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/material/FogShaders.java), [LightShaders](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java), and [StandardMaterialShaders](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java).

Consequently, a Tier 1 gate that checks only the material vertex/fragment identifiers is insufficient. It must also inspect fog, light, cutout, texture, overlay/light flags, cardinal-lighting mode, ambient occlusion, transparency and write mask. In particular, Iris fog/light must not be double-applied against Flywheel's non-neutral default callbacks. Either implement a proven translation for these exact defaults or reject them. This means Tier 1 may initially support fewer materials than Create's common builder defaults; correctness takes priority over coverage.

The exact Flywheel 1.0.7-48 resource sources sharpen this further:

- `material/default.frag` is an empty `flw_materialFragment()` (neutral callback).
- `cutout/off.glsl` always returns `false` (neutral discard predicate).
- `fog/linear.glsl` performs linear distance fog; it is not neutral and must not run on top of Iris shaderpack fog.
- `light/smooth_when_embedded.glsl` is a no-op unless `FLW_EMBEDDED` is defined; in the embedded path it calls `flw_light(...)`, updates fragment light and can multiply color by ambient occlusion.
- Independently of that light callback, Flywheel's common fragment path applies cardinal diffuse lighting according to `CardinalLightingMode.ENTITY`, and samples overlay/lightmap because the builder defaults enable both.

Exact 1.0.7-48 sources: [default material fragment](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/material/default.frag), [linear fog](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/fog/linear.glsl), [smooth-when-embedded light](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/light/smooth_when_embedded.glsl), and [cutout off](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/cutout/off.glsl).

Practical implication: the default fragment callback and cutout are easy to classify as neutral, but the default fog, embedded-light, cardinal-light, overlay and lightmap behavior are not automatically compatible with Iris. Tier 1 must explicitly bypass or translate those operations so the Iris fragment remains the only owner of shaderpack lighting/fog. A plain `StandardMaterialShaders.DEFAULT` check is nowhere near sufficient.

### Tier 2 — extended material support

Requires a deliberate adapter for each custom material family:

- Material callback ABI and supported symbols.
- Material texture and vertex-color semantics.
- Light shader ABI and lightmap/overlay behavior.
- Fog callback composition and ordering.
- Cutout predicate/alpha-test mapping.
- Output ownership and blend behavior.

A material is supported only when its required operations are represented in the generated Iris-compatible shader and its output is validated. Unknown custom shader identifiers fail closed.

### Tier 3 — separate rendering paths

These are not incremental toggles on Tier 1:

- Crumbling: dedicated role, breaking texture, UV and blend-state handling.
- OIT: Iris-owned render targets and pass graph, or a fully separate Flywheel OIT implementation with explicit target ownership.
- Shadow: separate shadow source/program mapping, shadow uniforms, lifecycle and state restoration.
- Sable: dedicated shader template, scene uniforms and light-fetch semantics. Existing Sable gate remains independent.

## Required validation before opening the gate

### Source-level fixtures

Create deterministic fixtures for:
- Default Flywheel material + Iris terrain fragment.
- Custom material fragment (must reject until Tier 2).
- Custom light shader (must reject until implemented).
- Non-default fog shader (must reject until implemented).
- Non-default cutout (must reject or map explicitly).
- Crumbling and all Flywheel OIT modes (must reject in Tier 1).
- Shadow role versus normal terrain role.
- Iris fragment with multiple render targets / explicit draw-buffer directives.
- Shaderpack with absent/optimized-out optional uniforms.

For every fixture, assert:
- Exactly one fragment entry point.
- No duplicate/conflicting output declarations.
- Every Iris fragment input is produced by the selected vertex path with matching type and interpolation.
- No Flywheel helper is referenced unless its implementation is included.
- Iris directives and output locations are unchanged.
- No duplicate diffuse, overlay, lightmap or fog operation is introduced.
- Unsupported semantics produce a typed rejection reason, not a partially valid program.

### Compiler validation

- Run the exact Iris 1.8.14 preprocessing and shader transformation sequence.
- Compile and link on the target OpenGL 3.3 NVIDIA path; do not rely solely on text-level AST checks.
- Capture shader compile/link logs and the final preprocessed sources.
- Verify actual fragment output attachment locations and active draw buffers.
- Verify sampler-unit assignments after Iris binds its program.
- Test shaderpack reload and pipeline replacement; stale wrappers must be invalidated before the old Iris program is destroyed.

### Runtime matrix

1. Iris with shaderpack disabled / vanilla fallback.
2. Iris + MakeUp Ultra Fast.
3. Create static instanced blocks.
4. Create moving contraptions.
5. Aeronautics moving assemblies.
6. Opaque, cutout and translucent materials as separate cases.
7. Shadow rendering.
8. Shaderpack reload and world re-entry.
9. Distant Horizons enabled as a separate compatibility axis.

Do not claim MakeUp support from a generic Iris test. Do not claim Create/Aeronautics support from a static block fixture.

## Implementation sequence

1. Freeze Tier 1 as a written capability contract and enumerate the exact standard material, light, fog and cutout identifiers for Flywheel 1.0.7-48.
2. Verify the Iris 1.8.14 fragment inputs, outputs, directives and transformation path from the exact runtime artifact/source revision.
3. Implement a source adapter that produces one Iris-owned fragment program while explicitly bridging only the approved Flywheel semantics.
4. Add fixtures and negative tests for every rejected semantic.
5. Add an OpenGL compile/link probe with real Iris program creation.
6. Only after these pass, allow the fragment gate to accept Tier 1.
7. Implement DrawManager submission after fragment compilation is usable; OIT, crumbling and Sable remain separate gates.

## Non-goals

This proposal does not:
- Flip `PATCH_FRAG` or copy Iris-Flywheel-Compat internals.
- Claim all Flywheel materials can run in shaderpacks.
- Replace Iris' fragment stage with Flywheel's standalone fragment stage.
- Enable the current fragment gate.
- Register or activate the Flywheel backend.
- Change user configs, installed mods, or the user's Minecraft instance.


## Exact Iris target artifact

The user's target is the NeoForge build `iris-neoforge-1.8.14-beta.1+mc1.21.1.jar`, Modrinth version ID `KduFYu4t` (Maven coordinate `maven.modrinth:YL57xq9U:KduFYu4t`). This is the artifact that must be used for final ABI/source validation. The upstream Iris source snapshot cited in this design note is not a substitute for inspecting this exact JAR and its matching source revision.

## Reproducible target artifact fingerprint

The exact NeoForge artifact can be independently identified without relying on a filename alone:

- Modrinth project: `YL57xq9U`
- Modrinth version: `KduFYu4t`
- Filename: `iris-neoforge-1.8.14-beta.1+mc1.21.1.jar`
- Published size: `2,540,723` bytes
- SHA-1: `1bd129cf7bce65d6b1c0543045f0620c98a0f885`
- SHA-512: `33fddb430e16222902eac75b8b3d57c381b0f3cc729f3b56c4628df12ca108f23a0b11e2feb167923d6d14d1fc7e8ee1a977ec421b19d1951bdca74c4092b9c5`
- Published download: [Modrinth CDN artifact](https://cdn.modrinth.com/data/YL57xq9U/versions/KduFYu4t/iris-neoforge-1.8.14-beta.1%2Bmc1.21.1.jar)
- Alternate published mirror: [CurseForge CDN artifact](https://edge.forgecdn.net/files/8242/804/iris-neoforge-1.8.14-beta.1%2bmc1.21.1.jar)

These values are a provenance/fingerprint record from the published version metadata, **not** evidence that the JAR's bytecode or bundled source has been inspected. Before implementation, acquire the artifact, verify its size and digest, inventory the relevant classes/resources, and record the exact class/member descriptors and shader transformation call path. Do not treat a matching filename or Maven coordinate as ABI proof.

## External Iris 1.8.14 shadow-path caution

Iris issue [#3172](https://github.com/IrisShaders/Iris/issues/3172), opened June 23, 2026, reports block-entity shadows not rendering with Iris 1.8.14 on Minecraft 1.21.1 and Complementary Reimagined 5.8.1. The report is still open and contains no maintainer diagnosis or resolution in the inspected issue page. It is a single-user report on a different GPU, without logs, so it is a test warning rather than proof of a general Iris defect.

Test consequence: keep shadow-role validation independent from the ordinary terrain/block G-buffer path. First establish a vanilla Iris + shaderpack shadow baseline for the exact target artifact and pack, then test Flywheel block entities/contraptions. A failure in the shaderpack baseline must not be misattributed to RenderCore's Flywheel bridge, and a passing opaque G-buffer fixture must not be presented as evidence that the shadow path works.

## Best-matching upstream source snapshot (not binary attestation)

The Iris 1.21.1 branch contains a strong release-aligned source candidate:

- Commit: [`eb7afb99f747cc8ed5ee4072119539035d33cefd`](https://github.com/IrisShaders/Iris/commit/eb7afb99f747cc8ed5ee4072119539035d33cefd)
- Commit time: 2026-06-13 15:38:07 UTC
- Commit message: `Update to latest Sodium 1.21.1 beta`
- The commit changes `MOD_VERSION` from `1.8.13` to `1.8.14` and the NeoForge Sodium dependency to `0.8.12-beta.1+mc1.21.1`.
- Its successful push CI run is #5852 (run ID `27471189877`); this was the ordinary `./gradlew build` CI workflow, not the release-publishing workflow.
- The Modrinth target artifact was published on the same date, shortly after this version-bump commit.

This is the best-matching public source snapshot found for the target release and is suitable for a release-aligned source audit. It is **not** yet a cryptographic source-to-binary attestation: the published Modrinth JAR has not been downloaded and inspected, and the CI run above is not itself proof that its output is the published NeoForge artifact. Keep bytecode/member-descriptor verification pending.

### Source findings at this commit

1. `ProgramSource.withDirectiveOverride()` creates a new `ProgramSource` preserving the original name, vertex/geometry/tessellation/fragment source strings and parent `ProgramSet`, replacing only the `ProgramDirectives` object. This supports a vertex-only source adapter, but does not permit treating directives as incidental metadata.
2. `ProgramDirectives` parses `DRAWBUFFERS` / `RENDERTARGETS` from the fragment source. If neither exists, it records `unknownDrawBuffers=true` and defaults the draw-buffer array to `[0]`. It also resolves shader-property viewport scale, alpha-test override, blend override, per-buffer blend information, explicit flips, and mipmap directives.
3. `IrisRenderingPipeline.createShader()` creates separate before-translucent and after-translucent G-buffer framebuffers using the source's draw-buffer array. The shadow shader path is separate: it creates a shadow framebuffer and, when draw buffers are unknown, uses `[0, 1]` rather than the G-buffer default `[0]`.
4. Both G-buffer and shadow paths call `ShaderCreator.create()`. That method passes the selected Iris vertex, geometry, tessellation and fragment sources through `TransformPatcher.patchVanilla()`; the transform receives the selected alpha test, line state, `ShaderAttributeInputs`, and Iris texture map. It then builds the Minecraft shader resource and returns an `ExtendedShader`.
5. `ExtendedShader.apply()` owns program activation, Iris texture-unit binding, matrix/uniform/sampler/image updates, blend overrides, and framebuffer selection. `clear()` clears Iris uniform/sampler state and binds Minecraft's main render target. It is not a generic stateless GL program wrapper.
6. `ExtendedShader.getUniform(name)` prefixes lookups with `iris_`; missing `OverlayUV` and `LightUV` lookups receive a fake uniform. A bridge must not assume vanilla unprefixed uniform names or that those two lookups prove a real shader input is active.
7. `TransformPatcher` explicitly rejects unparsed preprocessor directives at this stage (except `#extension` and `#pragma`). Any bridge must enter at the correct Iris source-processing boundary; passing raw, unprocessed shaderpack text to the AST patcher is not equivalent to Iris' normal program creation path.

Relevant source files at this commit: [ProgramSource](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/shaderpack/programs/ProgramSource.java), [ProgramDirectives](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/shaderpack/properties/ProgramDirectives.java), [IrisRenderingPipeline](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/IrisRenderingPipeline.java), [ShaderCreator](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/programs/ShaderCreator.java), [ExtendedShader](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/programs/ExtendedShader.java), and [TransformPatcher](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/TransformPatcher.java).

### Consequences for RenderCore

- Preserve Iris' exact `ProgramSource` fragment and its `ProgramDirectives`; do not synthesize or replace draw-buffer, alpha, blend, flip, or viewport semantics.
- Do not create a Flywheel-only framebuffer for an Iris G-buffer draw. The selected Iris shader instance must remain responsible for choosing the before/after-translucent or shadow target.
- Keep shadow role resolution and validation separate. The unknown-draw-buffer fallback differs between G-buffer and shadow creation.
- Upload bridge uniforms only after the Iris `ShaderInstance.apply()` path has activated the program and performed its sampler/uniform setup; then perform the Flywheel draw and invoke Iris/Flywheel cleanup in a defined order.
- Test missing/optimized-out uniforms explicitly. Uniform-name prefixing and fake overlay/light lookups make name-only preflight insufficient.

## Critical cleanup hazard: Iris `ExtendedShader.clear()` changes the framebuffer

At the release-aligned Iris source snapshot, `ExtendedShader.clear()` does more than clear uniforms/samplers: after clearing active Iris uniform and sampler state and restoring blend overrides, it calls `Minecraft.getInstance().getMainRenderTarget().bindWrite(false)`. Conversely, `ExtendedShader.apply()` activates the program, updates Iris state, and binds either the before-translucent or after-translucent framebuffer. In the shadow path, the same shadow framebuffer is passed for both arguments.

This matters to the current RenderCore draw wrapper: PR #56's `IrisFlywheelDrawSubmission.submit()` calls `program.clear()` in a `finally` block for each submitted draw, and `IrisShaderInstanceGlProgram.clear()` delegates to `shaderInstance.clear()`. For Iris' `ExtendedShader`, that cleanup can therefore switch the active draw target back to Minecraft's main render target after a Flywheel draw, including while a shadow pass is in progress.

This is a concrete framebuffer-state hazard from the source call path, not yet a demonstrated in-game regression. Do not treat Iris `clear()` as a harmless per-draw unbind. Before activating submission, choose and test an explicit policy:

- Capture the currently bound framebuffer, run the required Iris sampler/uniform cleanup, then restore the previously bound framebuffer through Minecraft's GL state wrapper; or
- Defer Iris `clear()` to a lifecycle boundary where switching to the main target is correct, while ensuring no per-draw Iris state leaks between submissions.

The chosen policy must be validated for ordinary G-buffer draws, multiple Flywheel materials in one render pass, shadow rendering, before/after-translucent transitions, exceptions, and shader reload. A simple test that only asserts `clear()` is called in `finally` is insufficient; it proves cleanup execution but not framebuffer preservation.

### Shadow-pass viewport clarification

The same Iris source snapshot's `ShadowRenderer.renderShadows()` establishes a shadow-sized viewport, renders opaque terrain, resets the viewport after terrain (explicitly because Sodium may override it), then renders entities and block entities before the pass-level cleanup.

Important correction: Iris `ExtendedShader.clear()` calls `getMainRenderTarget().bindWrite(false)`. In Minecraft 1.21.1, the boolean is the `setViewport` argument; `false` means this call binds the main framebuffer **without requesting a viewport change**. Therefore the source path supports a framebuffer-binding hazard, but does **not** support the earlier claim that this particular clear call resets the shadow viewport. The next Iris `apply()` rebinds the pass framebuffer; the viewport should remain whatever the pass established unless another operation changes it.

The required regression assertion is therefore the active framebuffer binding after each Flywheel draw/cleanup. Viewport can be recorded as an additional invariant, but it must not be described as a known side effect of `bindWrite(false)`. The framebuffer guard should restore only the framebuffer binding, avoiding an unnecessary viewport query/update.

## Sampler-unit ownership hazard

The release-aligned Iris source reserves world shader texture units `0`, `1`, and `2`:

- `0`: albedo / `tex`
- `1`: overlay / `iris_overlay`
- `2`: lightmap / `lightmap`

`ExtendedShader` constructs `ProgramSamplers` with `IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS`. Iris then assigns any active shaderpack samplers dynamically, beginning at the first non-reserved unit. The active set can include render targets, custom textures, world depth, noise, shadow textures, and other pack-defined samplers. The allocator checks the hardware texture-unit limit and can fail when no units remain.

Consequently, a Flywheel instance sampler must not hardcode unit `3` (or any other supposedly free unit), and must not overwrite an Iris-assigned unit after `ShaderInstance.apply()`. The current draw-submission callback named `instanceSamplerSetup` does not itself prove that the unit is reserved or collision-free.

Before submission can be enabled, the bridge needs an explicit sampler allocation contract. Preferred options are to register the Flywheel sampler through Iris' sampler construction path before `ProgramSamplers.build()`, or to use a separately validated binding mechanism that cannot collide with Iris' sampler units. A fixed unit is acceptable only if the generated program's full active sampler set and the hardware limit are inspected and the allocation is guaranteed for that program—not guessed globally. Add fixtures with shaderpacks using multiple colortex, shadow, custom and DH samplers, including a near-limit texture-unit case.

### Flywheel 1.0.7-48 fixed sampler map refines the collision analysis

Flywheel's exact `Samplers.java` at release commit `dbc2c6318e7626298948e6d75734350a2cd99044` defines fixed units:

| Flywheel unit | Purpose | Tier 1 handling |
| --- | --- | --- |
| `T0` | `DIFFUSE` | Numerically aligns with Iris albedo unit 0; `MaterialRenderState.setupTexture()` must run after Iris apply so the material texture is the texture bound for Iris' `tex`. |
| `T1` | `OVERLAY` | Numerically aligns with Iris overlay unit 1; verify the exact overlay texture/semantic. |
| `T2` | `LIGHT` | Numerically aligns with Iris lightmap unit 2; verify the exact light texture/semantic. |
| `T3` | `CRUMBLING` | Reserved for the separate crumbling path; reject in Tier 1. |
| `T4` | `INSTANCE_BUFFER` | Required by the instanced path; Iris' dynamic sampler allocator must not allocate this unit to a shaderpack sampler. |
| `T5` | `LIGHT_LUT` | May be required by embedded lighting; reserve when that material/context path is enabled. |
| `T6` | `LIGHT_SECTIONS` | May be required by embedded lighting; reserve when that material/context path is enabled. |
| `T7`-`T9` | OIT depth range, coefficients and noise | OIT-specific; reject in Tier 1 and reserve if a later OIT integration explicitly enables them. |

The first three unit numbers line up with Iris' world reservations, which is promising but not sufficient proof of semantic parity. The critical collision is the remaining fixed Flywheel units versus Iris' dynamic allocator, which starts at unit 3 and only skips its own reserved set `{0,1,2}`. The Tier 1 design must explicitly reserve the Flywheel units it actually uses before Iris builds `ProgramSamplers`; otherwise an Iris shaderpack sampler can be assigned to T4/T5/T6 and later overwritten by Flywheel. Do not globally reserve all Flywheel units without checking the active material/context and hardware unit budget.

## Material render-state ordering hazard

The exact Flywheel 1.0.7-48 `MaterialRenderState.setup()` performs texture setup, backface culling, polygon offset, depth-test selection, transparency/blend selection, and color/depth write-mask selection. The `setupTransparency()` branch can call `disableBlend()`, `blendFunc()`, or `blendFuncSeparate()`; `setupWriteMask()` changes both depth and color write masks.

The release-aligned Iris `ExtendedShader.apply()` calls `applyBlendModes()` as part of applying the shaderpack program. The current RenderCore draw helper orders the operations as Iris `bind()` first and the Flywheel `materialSetup` callback afterwards. If that callback invokes Flywheel's full `MaterialRenderState.setup()`, Flywheel will overwrite Iris' shaderpack blend mode and may change depth/cull/write-mask state after Iris has applied its program-specific state. In a shaderpack with per-target blend overrides or multiple G-buffer attachments, a global Flywheel blend/write-mask state is not an equivalent substitute.

Tier 1 must not blindly call the full Flywheel material-state routine after Iris apply. Split material setup into independently audited operations:

- Texture bindings that intentionally map to Iris' reserved units 0/1/2 can be retained after verifying semantic parity.
- Blend state must remain Iris-owned; reject material transparency modes that cannot be represented without overriding Iris' program/buffer blend directives.
- Color/depth write masks, depth function, culling and polygon offset need an explicit pass/material policy and state restoration contract. Do not apply them just because Flywheel's standalone backend does.
- Add a negative fixture proving that an Iris per-buffer blend directive remains active after Flywheel material setup, plus tests for color/depth masks and shadow pass state.

This is a source-derived ordering hazard in the current helper contract; whether a concrete caller invokes the full `MaterialRenderState.setup()` must be checked before activation. Until then, the material setup callback must be treated as potentially destructive to Iris-owned state.

### Exact Flywheel instancing sampler ABI

The release source further identifies the actual shader interface, not just unit constants:

- `BufferTextureInstanceComponent` declares `uniform usamplerBuffer _flw_instances` and fetches per-instance texels with `texelFetch`.
- `Pipelines.INSTANCING.onLink()` assigns `_flw_instances` to T4, `_flw_lightLut` to T5, and `_flw_lightSections` to T6.
- `InstancedDrawManager` activates T4 before submitting the instance texture buffer.
- `TextureBinder.bindLightAndOverlay()` binds the Minecraft overlay texture on T1 and lightmap on T2.
- `MaterialRenderState.setupTexture()` binds the per-material diffuse texture on T0.

This confirms the intended T0-T2 semantic mapping and narrows the Tier 1 instance-data requirement: an Iris-backed instancing program must declare/bind `_flw_instances` as a buffer sampler and reserve T4. If embedded light behavior is enabled, T5/T6 and their uniforms/bindings must also be bridged and reserved. The alternative Flywheel indirect pipeline uses an SSBO instance component rather than `_flw_instances`, so the active pipeline path must be detected and treated as a separate ABI; do not assume one path's sampler contract covers both.

## Concrete sampler bridge candidate: reserve only active Flywheel buffer samplers

The source audit identifies a narrower route than globally reserving every Flywheel texture unit. Iris exposes the necessary hooks through its own sampler builder:

- `ExtendedShader` constructs `ProgramSamplers.Builder` with `IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS`, then calls the program's sampler-creator callback, and only afterwards calls `samplerBuilder.build()`.
- `ProgramSamplers.Builder.addExternalSampler(unit, names...)` accepts a sampler only when that unit is in the builder's reserved set. It writes the sampler uniform's unit but does not create a `SamplerBinding` or bind a texture.
- Flywheel's instancing backend already owns the texture-buffer bindings: `InstancedDrawManager` activates T4 before `draw.render(instanceTexture)`; `InstancedLight.bind()` activates T5/T6 and binds the light LUT and light-section texture buffers.
- Iris' `TextureType` enum has no `TEXTURE_BUFFER` entry. That is not a blocker for this external-sampler route because `addExternalSampler` only assigns the uniform to a reserved unit; Flywheel continues to bind the `GL_TEXTURE_BUFFER` objects itself.

A targeted Mixin implementation can therefore use two small interception points:

1. At the `ProgramSamplers.builder(program, reservedUnits)` call inside `ExtendedShader`, inspect the already-linked GL program's active uniforms. If the stable Flywheel instancing signature is present (`_flw_instances` and `_flw_baseInstance`), copy the Iris reserved set and add T4. Do not require `_flw_baseVertex`: some Flywheel vertex templates can optimize that uniform out while still using the instance buffer. Add T5 and/or T6 only when the corresponding `_flw_lightLut` / `_flw_lightSections` samplerBuffer uniform is active.
2. At `ProgramSamplers.Builder.build()`, call `addExternalSampler(4, "_flw_instances")` and add T5/T6 external uniform assignments only for active `_flw_lightLut` / `_flw_lightSections` uniforms. Reserve each of those units before Iris allocates shaderpack samplers.

This keeps Iris' normal dynamic allocator intact and prevents collisions with shaderpack colortex/depth/shadow/custom/DH samplers. It also avoids consuming T4-T6 for non-Flywheel programs. The registration must occur before `build()`, not after the program has been applied.

### ABI separation and constraints

- The OpenGL 3.3 instancing path uses texture-buffer samplers: T4 for instances, T5/T6 for embedded-light buffers. Flywheel binds T5/T6 before the instancing draw loop even when those samplers are inactive. However, OpenGL keeps per-target bindings on a texture image unit; a GL_TEXTURE_BUFFER binding does not overwrite a GL_TEXTURE_2D binding. The conflict that must be prevented is two active sampler uniforms of different types referring to the same unit. Therefore reserve T5/T6 only when their Flywheel samplerBuffer uniforms are active. See the [Khronos OpenGL sampler documentation](https://wikis.khronos.org/opengl/Sampler_%28GLSL%29). This is the target path for the user's OpenGL-first setup.
- The indirect path is a different ABI: `IndirectDrawManager` uses shader-storage buffers and `glBindBufferRange(GL_SHADER_STORAGE_BUFFER, ...)`; its `BufferBindings` are SSBO binding indices, not texture units. Do not apply the T4-T6 sampler reservation logic to that path.
- T3 crumbling and T7-T9 OIT are separate paths and remain rejected by Tier 1. They need their own explicit ownership/registration rules if implemented later.
- If the required Flywheel instancing signature is partial, if the program lacks one of the expected uniforms, if the active texture-unit limit cannot accommodate the required reserved slots, or if the Mixin target descriptors differ, fail closed. Never silently assign a fixed unit.
- Runtime validation must inspect the linked program's sampler uniforms, confirm Iris dynamic samplers skip T4-T6 as applicable, and assert that Flywheel's actual texture-buffer bindings remain on those slots through multiple draws and shader reload.

## Fragment gate reality check: the current gate rejects the whole assembled Flywheel fragment program

The current intermediate linker does not pass only a material callback to the factory. `IrisIntermediateCompilation` assembles Flywheel's complete fragment translation unit, and `IrisIntermediateProgramLinker` forwards that full source in `IntermediateProgramSources.fragmentSource`. At the exact Flywheel 1.0.7-48 source snapshot, `PipelineCompiler` builds that unit from:

1. Flywheel's `internal/api_impl.frag`;
2. the selected `MaterialShaders.fragmentSource()`;
3. backend fragment components;
4. the generated fog component;
5. the selected `LightShader.source()`;
6. either the selected cutout component or the default no-discard component;
7. the selected pipeline fragment main.

Therefore PR #57's current `IrisFlywheelFragmentStageGate.inspect()` rejects every normal compiled Flywheel fragment program: the source is necessarily non-empty even when the material-specific fragment callback is the default no-op. This is intentional and correct as a safety stop, but it is not yet a useful eligibility classifier.

### Narrow Tier 1 classifier candidate

A future gate should inspect the assembled translation unit structurally, not merely check whether the source is blank. The narrow candidate is:

- Require the default material fragment callback to be present and have an empty body (`flw_materialFragment() { }`). Any statements, calls, discard, writes to fragment globals, or side effects reject.
- Require the default `LightShaders.SMOOTH_WHEN_EMBEDDED` function body and default linear fog function to match their audited source forms. These functions must not be executed on top of the Iris shaderpack fragment; Iris remains the sole owner of shaderpack lighting/fog. A custom light or fog function rejects.
- Require the default cutout-off path. Any active `_FLW_USE_DISCARD` path or non-default cutout predicate rejects.
- Reject OIT defines/outputs, crumbling, debug-only fragment behavior, and custom material shader sources.
- Preserve the Iris fragment as the sole final fragment entry point and output owner. Do not copy Flywheel's `main()`, `_flw_outputColor`, or common fragment main into the Iris program.
- Treat Flywheel's common fragment calculations (diffuse, overlay, lightmap, fog and cutout) as semantics delegated to Iris only after verifying that the adapted vertex stage exposes the exact Iris inputs (texture coordinates, vertex color, overlay/light coordinates, normals, and any shaderpack-required extended terrain attributes).

A source-name suffix or resource path alone is not a sufficient proof of the default shader: the assembled translation unit must be parsed and the relevant function bodies/defines checked. Prefer the already Jar-in-Jar GLSL AST parser used by the source pipeline, with explicit rejection of unknown syntax and duplicate/ambiguous definitions.

### Why the gate must remain closed for now

The current `FlywheelIrisVertexSourcePipeline` composes Flywheel vertex declarations and main-body statements into Iris' vertex shader, but the current factory deliberately does not compose Flywheel's fragment translation unit into Iris' fragment. The existing preflight does not yet prove that the resulting Iris varyings carry the final instanced vertex data with the exact semantics expected by arbitrary shaderpack fragment sources. A no-op material callback is necessary for Tier 1, but not sufficient.

Before changing PR #57's gate, add fixtures for:
- exact default material + default light + default fog + cutout off;
- custom material fragment with a helper call;
- custom light/fog callbacks;
- cutout enabled;
- OIT and crumbling variants;
- shaderpack fragment fixtures consuming UV0, lightmap, overlay, vertex color, normal, tangent and mid-UV inputs.

Then compile/link the Iris-owned fragment against the composed vertex on OpenGL 3.3 and compare a rendered fixture with vanilla Iris terrain for each supported input. Until that is proven, the current fail-closed gate is the correct behavior.
