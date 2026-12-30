# Iris/Flywheel Tier 1 classifier audit

## Status

Audit/design only. The existing `IrisFlywheelFragmentStageGate` remains fail-closed. This document does not accept a fragment program, change shader output, register a backend, or enable DrawManager submission.

Target: Minecraft 1.21.1, NeoForge, Flywheel 1.0.7-48, Iris 1.8.14, OpenGL 3.3. Flywheel source was checked at release-related commit `dbc2c6318e7626298948e6d75734350a2cd99044`.

## Executive finding

A useful Tier 1 classifier must be **two-stage**: compile-key eligibility plus per-draw material eligibility. It cannot safely classify the assembled fragment source alone, and it cannot safely classify only `StandardMaterialShaders.DEFAULT`.

The current linker forwards the full assembled Flywheel fragment translation unit. More importantly, Flywheel's `PipelineProgramKey` does not contain all material state:

- It contains `instanceType`, `contextShader`, `light`, `materialShaders`, `useCutout`, `debugEnabled`, and `oit`.
- It does **not** contain the material's fog shader, exact cutout shader, texture, overlay/light flags, cardinal-lighting mode, ambient occlusion, transparency, or write mask. `useCutout` is only a boolean indicating whether cutout is enabled; it is not the selected cutout source.
- `PipelineCompiler.get(..., Material material, ...)` indexes both `material.fog().source()` and `material.cutout().source()` into shared source tables, but does not put either selected source into `PipelineProgramKey`.
- The generated fog and cutout components are switches over all currently indexed sources. `MaterialEncoder.packUberShader()` packs both selected indices into `_flw_packedMaterial`; the per-instance material data selects the branch, not a unique program key.

Therefore, a program-level allow decision can never prove that every later draw using that cached program has compatible material state. The draw path already receives a `Material` in `IrisFlywheelDrawSubmission.submit(...)`; that is the correct second checkpoint.

## Source audit: exact compiler contract

At the target Flywheel release source:

1. `PipelineCompiler` builds the fragment unit from `internal/api_impl.frag`, selected material fragment, backend fragment components, the generated fog uber-component, selected light shader, selected/default cutout component, and the pipeline fragment main.
2. It defines `_FLW_DEBUG` when debug mode is active, `_FLW_USE_DISCARD` when the selected material uses cutout, and `_FLW_OIT` plus a pass define for non-OFF OIT modes.
3. `_flw_main()` samples diffuse texture, initializes fragment color/overlay/light, calls `flw_materialFragment()`, optionally handles crumbling, calls `flw_shaderLight()`, optionally discards, applies cardinal diffuse lighting, optionally samples overlay and lightmap, optionally replaces color for debug views, calls `flw_fogFilter()`, and writes either Flywheel OIT outputs or `_flw_outputColor`.
4. The linker receives this complete translation unit. A non-empty source check cannot distinguish the neutral default callback from the rest of the required pipeline.

Primary source references:
- [PipelineCompiler at the target release commit](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [SimpleMaterial defaults](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java)
- [Shared fragment main](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag)
- [Instancing fragment entry point](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/main.frag)

## Why the standard material identifier is insufficient

The default `SimpleMaterial.Builder` values are:

| Property | Default | Tier 1 implication |
| --- | --- | --- |
| Material shaders | `StandardMaterialShaders.DEFAULT` | Necessary, not sufficient. Verify resource contents as well as IDs. |
| Fog | `FogShaders.LINEAR` | Non-neutral. Cannot be blindly layered over Iris shaderpack fog. |
| Cutout | `CutoutShaders.OFF` | Neutral predicate, but still verify `useCutout == false`. |
| Light shader | `LightShaders.SMOOTH_WHEN_EMBEDDED` | Conditional embedded lighting; not universally no-op. |
| Texture | Block atlas | Must map to Iris albedo semantics without duplicate sampling. |
| `useOverlay` | `true` | Overlay sampling is active in Flywheel's common fragment path. |
| `useLight` | `true` | Lightmap sampling is active. |
| Cardinal lighting | `ENTITY` | Diffuse factor is applied in the common fragment path. |
| Ambient occlusion | `true` | Embedded light callback can multiply fragment RGB by AO. |
| Transparency | `OPAQUE` | Only candidate mode; still preserve Iris blend/output directives. |
| Write mask | `COLOR_DEPTH` | Do not blindly apply Flywheel state after Iris has applied shaderpack state. |

The default material fragment callback is empty and the default cutout-off predicate returns false. That does not neutralize the linear fog, conditional embedded light, cardinal diffuse lighting, overlay, or lightmap behavior.

Exact default resources:
- [Default material fragment](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/material/default.frag)
- [Linear fog](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/fog/linear.glsl)
- [Smooth-when-embedded light](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/light/smooth_when_embedded.glsl)
- [Cutout off](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/cutout/off.glsl)

## Proposed classifier architecture

### Stage A — program-key classification

Use the actual `PipelineProgramKey` supplied to `IrisIntermediateCompilationHarness<K>`'s existing `factoryProvider.apply(key)` seam. Do not attempt to reconstruct the key by parsing the completed GLSL.

The classifier should reject unless all are true:

- The expected instancing `instanceType` and supported context are positively identified.
- `materialShaders.fragmentSource()` and `vertexSource()` match the audited standard pair, with resource-content fingerprints checked against the actual Flywheel shader source set.
- `light.source()` is the exact audited supported light source. Initially, the safer first implementation may reject embedded context entirely until T5/T6 and the light-fetch semantics are bridged.
- `useCutout == false`.
- `debugEnabled == false`.
- `oit == OitMode.OFF`.
- The selected pipeline's fragment entry point and component set are known and supported.
- No crumbling or alternate indirect/SSBO ABI is inferred from the instancing sampler path.

A resource path/name alone is not proof: resource packs or mod resources can override shader content. Compare normalized source content or a verified content digest against the exact target resource fixture. Unknown source is rejected.

### Stage B — per-draw material classification

Run this check immediately before submission, using the actual `Material` argument. Reject unless every property used by the draw is explicitly supported.

At minimum inspect:

- `shaders().fragmentSource()` and `shaders().vertexSource()`;
- `fog().source()` (the program key does not include it);
- `cutout().source()`;
- `light().source()`;
- `texture()`;
- `useOverlay()`, `useLight()`;
- `cardinalLightingMode()`, `ambientOcclusion()`;
- `transparency()`, `writeMask()`;
- `depthTest()`, `backfaceCulling()`, `polygonOffset()`.

This must be a positive allow-list, not a deny-list of known bad IDs. A custom `Material` implementation is valid Flywheel API usage and can return arbitrary combinations. Any unrecognized value/source fails closed.

### Fog is a special case

The fog source is indexed globally and folded into an uber-switch shared by compiled programs. `PipelineProgramKey` does not retain the selected fog source. The draw-time packed material selects the fog branch through `_flw_uberFogIndex`.

Consequences:
- A program-level check cannot declare “linear fog supported” or “cutout off” for all draws that share the same program.
- The per-draw material must be checked before its packed fog/cutout indices are uploaded/used.
- Tier 1 must either prove a specific fog mapping to Iris, or reject all fog callbacks other than an explicitly audited neutral callback. The current default `LINEAR` must not be assumed neutral.
- If the bridge bypasses Flywheel fog and delegates fog to Iris, the packed fog branch must be proven not to execute; merely accepting the material while leaving the Flywheel fog call active would double-apply fog.

## Draw-time material state is a separate ownership boundary

The current draw wrapper runs the Flywheel material setup callback after Iris `bind()`. A full Flywheel `MaterialRenderState.setup()` can change blend mode and color/depth write masks after Iris has applied shaderpack directives.

The Tier 1 adapter must split operations by ownership:
- Iris remains owner of fragment outputs, shaderpack alpha/blend policy, per-target blend, and shaderpack render-target directives.
- Texture binding can be retained only where exact Iris reserved-unit semantics are proven.
- Depth function, culling, polygon offset and write masks need explicit pass-aware policy and state restoration; do not invoke the full standalone Flywheel state setup by default.
- Material transparency other than a specifically validated opaque subset is rejected.
- Shadow, crumbling, OIT, Sable and indirect SSBO paths remain separate gates.

## Required tests before implementation

### Pure classifier tests

Positive candidate:
- Exact target standard shader source fingerprint.
- Supported instancing type and context.
- No debug, cutout, OIT or crumbling.
- Every per-draw material property matches the explicitly supported contract.

Negative fixtures:
- Same resource identifier but altered/overridden fragment content.
- Custom material fragment with a helper call or fragment-global write.
- Custom vertex shader.
- Fog source changed while the program key remains identical.
- A single program key used with two materials whose fog/light/overlay/transparency settings differ.
- Custom light shader.
- Cutout enabled and non-default cutout source.
- Debug enabled.
- Every non-OFF OIT mode.
- Translucent/additive/glint/crumbling material state.
- Overlay/light disabled or cardinal lighting/AO changed where unsupported.
- Custom `Material` implementation with otherwise plausible IDs.
- Embedded context before embedded light and T5/T6 are implemented.

Assert typed rejection reasons and verify that no unsupported draw reaches Iris bind, material setup, sampler setup or geometry submission.

### Shader fixture tests

- Exactly one final fragment `main`, owned by Iris.
- Iris fragment outputs and draw-buffer directives remain unchanged.
- Every Iris fragment input is produced by the composed vertex with matching type and interpolation.
- No Flywheel-only `_flw_outputColor`, OIT output, duplicate diffuse sample, duplicate lightmap/overlay sample, or second fog operation is introduced.
- Compile/link the final pair using the exact Iris 1.8.14 preprocessing path on OpenGL 3.3. Source-only smoke tests are necessary but not sufficient.

### Runtime matrix

Start with ordinary opaque static Create instances, then moving contraptions, then Aeronautics. Keep MakeUp, shadow pass, shader reload, world re-entry, and Distant Horizons as separate test axes. Do not report broad compatibility from a single static fixture.

## Implementation decision

Do not change `IrisFlywheelFragmentStageGate` from unconditional rejection in this audit PR. The next code change should introduce a typed program descriptor and per-draw material descriptor, with pure tests for both stages. Only after the fragment adapter has proven it delegates each supported semantic to Iris exactly once should the gate return accepted for a narrow Tier 1 subset.

## Non-goals

- No backend registration or DrawManager activation.
- No shaderpack fragment replacement or blind source concatenation.
- No OIT, crumbling, shadow, Sable, or indirect SSBO support.
- No installed-mod/config changes.
- No claim of runtime Iris/MakeUp compatibility.


## Additional packed-material confirmation

The release `MaterialEncoder` confirms the split directly: `packUberShader(material)` packs both fog and cutout indices, while `packProperties(material)` packs transparency, write mask, overlay/light flags, cardinal-lighting mode, ambient occlusion, depth test, culling and polygon offset. This makes the per-draw `Material` gate mandatory even when the program key has already passed. The release `MaterialRenderState.setup()` also changes texture, culling, polygon offset, depth test, blend and write masks; it is not a harmless callback to run after Iris applies its shaderpack state.

Source references: [MaterialEncoder](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java), [MaterialShaderIndices](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java), and [MaterialRenderState](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java).
