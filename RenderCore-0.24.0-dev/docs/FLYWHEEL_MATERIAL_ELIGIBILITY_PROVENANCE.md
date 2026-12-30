# Flywheel material eligibility: provenance and gate placement

## Status

Source/API audit only. This document does not change renderer behavior, open the Iris/Flywheel fragment gate, register a backend, or claim runtime compatibility.

Target: Minecraft 1.21.1, Flywheel 1.0.7-48, Iris 1.8.14. Flywheel source references below are pinned to commit `dbc2c6318e7626298948e6d75734350a2cd99044`.

## Decision

A Tier 1 eligibility classifier cannot safely live only in `IrisIntermediateProgramLinker` and inspect the final GLSL strings. The linker receives neither the original `Material` nor the `PipelineProgramKey`; some material semantics are packed as runtime instance data, and fog selection is indirect through a shared uber shader. A source-only classifier would therefore have incomplete evidence and could accept a shader program while one of its submitted materials uses unsupported semantics.

Keep the current fail-closed fragment gate. Do not replace it with a GLSL-name or source-fingerprint heuristic.

## Exact API boundary

Flywheel's `PipelineCompiler.get(InstanceType, ContextShader, Material, OitMode)` receives the full material and extracts its light, cutout, material shader pair and fog. It indexes the fog source, then asks the compilation harness for a program using this key:

```java
new PipelineProgramKey(
    instanceType, contextShader, light, shaders,
    cutout != CutoutShaders.OFF, FrameUniforms.debugOn(), oit
)
```

The key does not contain the full Material, the selected fog source, texture, overlay/light flags, cardinal-lighting mode, ambient-occlusion flag, transparency, or write mask.

The fragment source name does encode some compile-time identity (material fragment resource, light resource, context, cutout/debug/OIT suffixes), but it is not a complete material capability record.

The custom linker boundary is narrower still:

```java
GlProgram link(List<GlShader> shaders, Consumer<GlProgram> preLink)
```

There is no material, instance type, pipeline key, or fog selection argument. RenderCore's `IrisIntermediateProgramLinker` receives only the stage names and source strings extracted from those shader tokens.

Pinned source references:
- [PipelineCompiler.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [ProgramLinker.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java)
- [CompilationHarness.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/CompilationHarness.java)
- [Material.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [SimpleMaterial.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java)

## What is and is not represented in compiled source

| Material property | Pipeline program key / GLSL evidence | Consequence |
| --- | --- | --- |
| Material vertex/fragment shader pair | Included in key; fragment resource appears in generated program name/source | Can be part of a compile-time allowlist, but name matching alone is not sufficient. |
| Light shader | Included in key; selected light source is compiled | Can be checked as compile-time identity if exact source identity is available. |
| Cutout enabled | Reduced to a boolean in key and `_FLW_USE_DISCARD` define | Can be rejected from the generated stage define, subject to exact source validation. |
| OIT mode | Included in key and represented by OIT defines/output declarations | Can be rejected from the generated stage. |
| Debug mode | Included in key and represented by `_FLW_DEBUG` | Can be rejected from the generated stage. |
| Fog shader | Source is indexed into a shared `FOG` uber component; selected fog is represented by a per-material packed index, not by the program key | Link-time GLSL does not identify which fog a given material selects. Needs per-material provenance or draw-time validation. |
| `useOverlay`, `useLight`, cardinal lighting, AO | Not in `PipelineProgramKey`; carried through Flywheel material/instance data and consumed by the common fragment path | A program may be shared across differing material values. Link-time source inspection cannot prove one fixed behavior. |
| Texture, transparency, depth/write state | Material/render state, not a complete shader-stage identity | Must be handled by the material/draw-state adapter, not inferred from fragment source. |

Important detail: `PipelineCompiler` builds the fog uber component from all indexed fog sources and dispatches through `_flw_uberFogIndex`. The chosen fog is therefore not equivalent to a single statically selected fragment resource. The default `SimpleMaterial.Builder` also enables overlay and light, uses `CardinalLightingMode.ENTITY`, and selects `FogShaders.LINEAR` plus `LightShaders.SMOOTH_WHEN_EMBEDDED`; those defaults are not a neutral fragment contract.

## Required gate architecture

Separate two decisions that must not be conflated:

1. **Program capability** — whether a compiled Iris/Flywheel shader program can represent a supported shader family. This may inspect exact material shader/light identities, stage defines, source components, Iris role, and validated varying contract.
2. **Submission/material capability** — whether this particular material instance and draw state use only semantics implemented by that program. This must see the actual `Material` or an immutable capability descriptor derived from it before submission.

A safe initial design should:

- Capture an immutable material capability descriptor at the point where Flywheel still has the full `Material` and the selected `OitMode`.
- Preserve that descriptor through the program/material cache and draw submission path; do not try to reconstruct it from shader names later.
- Validate fog source identity and all runtime material flags at the per-material/per-draw boundary.
- Reject unsupported materials before any GL state mutation or draw callback.
- Ensure program-cache reuse cannot make a program accepted for one material silently serve another material with unsupported flags.
- Keep unknown/custom shader sources and unknown material implementations fail-closed.
- Add tests proving that two materials sharing the same compiled program key but differing in fog/overlay/light/cardinal/AO state do not accidentally inherit one another's eligibility.

Do not simply add fields to `PipelineProgramKey` without checking the consequences: some of these values are deliberately runtime instance data and may be intended to share a program. The correct fix may be a per-draw capability token rather than expanding the shader cache key.

## Implementation sequence

1. Map the exact RenderCore hook that still sees the original `Material`, selected `OitMode`, and the draw submission object.
2. Define a typed immutable capability descriptor with explicit unknown/unsupported states.
3. Prove descriptor propagation across program caching and material batching.
4. Add a pre-submission gate that runs before Iris/Flywheel GL state changes.
5. Only then implement a narrow Tier 1 program classifier for source-level properties.
6. Add fixtures for same-program-key/different-material cases, dynamic fog indices, and unsupported material flags.
7. Keep the global backend/DrawManager activation disabled until OpenGL 3.3 compile/link and in-game Iris + MakeUp tests pass.

## Validation boundary

This audit is based on the pinned Flywheel source/API and RenderCore's current intermediate linker shape. It does not claim that the current RenderCore branch has a complete material-aware hook, that the target Iris binary has been bytecode-attested, or that any shader compiles on the NVIDIA OpenGL driver. Runtime validation remains outstanding.


## Per-draw material handoff modeled by the wrapper helper (not yet wired live)

The audit also identified a useful existing helper contract: the stacked draw-submission wrapper accepts the original Flywheel `Material` per draw. This helper is not yet connected to an active DrawManager/backend, so this is a viable integration point, not a live runtime gate.

- `IrisFlywheelDrawSubmission.submit(..., material, ...)` receives the material before environment/material GL setup.
- `IrisShaderInstanceGlProgram.setAdditionUniform(Material, ...)` receives it and stages it as `pendingMaterial`.
- `IrisShaderInstanceGlProgram.bind()` calls `ShaderInstance.apply()`, then `IrisFlywheelDrawUniforms.apply(pendingMaterial, ...)`.
- `IrisFlywheelDrawUniforms.apply` packs the actual material with `MaterialEncoder.packUberShader(material)` and `MaterialEncoder.packProperties(material)`, then uploads those values to `_flw_packedMaterial` when the uniform is active.

The pinned `MaterialEncoder` source confirms that the packed property word includes overlay, light, cardinal-lighting, AO, transparency, write mask, depth test and raster-state flags; the other packed word carries the selected fog and cutout indices.

References:
- [RenderCore IrisFlywheelDrawSubmission](https://github.com/1vanBolt/render-mod/blob/agent/iris-flywheel-draw-submission-guard/RenderCore-0.24.0-dev/src/main/java/dev/rendercore/engine/flywheel/IrisFlywheelDrawSubmission.java)
- [RenderCore IrisShaderInstanceGlProgram](https://github.com/1vanBolt/render-mod/blob/agent/iris-flywheel-draw-submission-guard/RenderCore-0.24.0-dev/src/main/java/dev/rendercore/engine/flywheel/IrisShaderInstanceGlProgram.java)
- [RenderCore IrisFlywheelDrawUniforms](https://github.com/1vanBolt/render-mod/blob/agent/iris-flywheel-draw-submission-guard/RenderCore-0.24.0-dev/src/main/java/dev/rendercore/engine/flywheel/IrisFlywheelDrawUniforms.java)
- [Flywheel MaterialEncoder.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)

This narrows the implementation plan: once the DrawManager is wired, RenderCore does not need to invent a route to recover `Material` for the draw-level check. The helper's `setAdditionUniform` handoff is already ordered before `bind()` and before the draw callbacks. A dedicated non-mutating `supportsMaterial(Material)` preflight on the program wrapper, invoked by `IrisFlywheelDrawSubmission.submit` before `setAdditionUniform`, is a viable place to reject unsupported material semantics. The exact OIT mode remains a program-compilation property and must be rejected/accepted by the program-capability gate using the generated stage defines; it must not be inferred from `Material`.

Do not mistake this helper for an implemented or active gate: it only models the handoff and packs/uploads the fields. It does not yet verify that the Iris-owned fragment program consumes them with Flywheel-equivalent semantics, and the DrawManager path is not connected. Runtime GL validation is still required.


## Additional program-key provenance available before the linker

There is one important refinement to the linker-only boundary: RenderCore's `IrisIntermediateCompilationHarness<K>` overrides `get(K key)` and calls `factoryProvider.apply(key)` before invoking the compiler and custom linker. In the Flywheel pipeline, `K` is `PipelineCompiler.PipelineProgramKey`. Therefore the factory-provider boundary can inspect the compile-time key directly; the integration does not need to reverse-engineer every compile-time property from the generated GLSL filename.

This supports a cleaner two-stage design:

- At `factoryProvider.apply(PipelineProgramKey)`, validate the material shader pair, selected light shader, cutout boolean, debug flag, OIT mode, context role, and instance type. This is the right program-capability boundary.
- At `IrisFlywheelDrawSubmission.submit(..., Material, ...)` / `IrisShaderInstanceGlProgram.setAdditionUniform(Material, ...)`, validate the per-material values that are not in the key, especially fog selection and packed material flags. This is the right submission-capability boundary.
- Keep the linker focused on stage pairing, source adaptation, and Iris-owned program creation. It should not be forced to infer missing semantic metadata from GLSL text.

The generic harness alone does not make this safe automatically: the provider must retain and validate the actual `PipelineProgramKey`, and the draw wrapper must independently validate the actual `Material` used for each submission. Cache reuse means both checks are required.
