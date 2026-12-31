# Flywheel indirect backend: Iris activation seam audit

## Status

Source/API audit only. No backend registration, mixin, DrawManager replacement, shader gate change, or runtime activation.

Target source snapshot: Flywheel 1.0.7-48, pinned to `dbc2c6318e7626298948e6d75734350a2cd99044`. RenderCore helper references are from the existing stacked PR branches.

## Executive decision

Do not try to activate Iris/Flywheel by registering a new Flywheel Backend first, and do not treat the existing `IrisFlywheelDrawSubmission` helper as a ready-made hook for the active shaderpack path.

With a shaderpack active, Flywheel's normal instancing backend is explicitly unsupported. The selected path is the **indirect backend**, whose draw ABI is materially different from the per-draw wrapper contract currently modeled in RenderCore:

- indirect material values are packed into each 36-byte draw command in an SSBO;
- the indirect vertex shader reads those values using `gl_DrawID`, unpacks them, and forwards a flat `uvec2 _flw_packedMaterial` varying;
- the fragment shader unpacks fog/cutout/material properties from that varying;
- indirect draws are issued through multi-draw-indirect, not one callback per material wrapper submission.

The existing RenderCore wrapper uploads `_flw_packedMaterial` as a uniform and carries `baseVertex/baseInstance` values. Those are not the indirect shader's material transport or draw-index ABI. On the indirect path, the queried `_flw_packedMaterial` uniform may simply be inactive, while the actual material is sourced from the draw SSBO. Therefore a future activation must bridge the indirect SSBO/varying contract, not just call the current wrapper helper.

## 1. Backend selection and registration

Flywheel's public `BackendManager` only exposes the selected backend, on/off state, and default backend. Registration is through `Backend.REGISTRY`; `SimpleBackend.Builder.register(id)` inserts a backend. `BackendManagerImpl` chooses the highest-priority supported registered backend on resource reload.

The built-in backend definitions are in `Backends`:

- `INSTANCING` is supported only when instancing capability/programs are ready **and** `!ShadersModHelper.isShaderPackInUse()`.
- `INDIRECT` is supported only when indirect capability/programs are ready **and** `!ShadersModHelper.isShaderPackInUse()`.

Therefore, when a shaderpack is active, **neither built-in GPU backend is supported** by these predicates; Flywheel falls back to its off backend unless a separate compatibility backend is registered by another integration. Do not assume the stock indirect backend is currently active under Iris.

A custom backend registration is possible, but it must supply a real `Engine`. The built-in `EngineImpl` accepts a `DrawManager`; the latter owns instancer creation/initialization, mesh pool, frame submission, crumbling, cleanup and fallback. Registering a high-priority `SimpleBackend` without a complete compatible engine/draw manager would not activate a functioning renderer.

Pinned references:
- [Backend.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [BackendManager.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [BackendManagerImpl.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [SimpleBackend.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java)
- [Backends.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [EngineImpl.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)

## 2. Shader compiler replacement seam

The resource reload path rebuilds Flywheel programs:

1. `FlwPrograms.reload(ResourceManager)` creates `ShaderSources`.
2. It calls `IndirectPrograms.reload(...)` (and instancing reload).
3. `IndirectPrograms.reload` calls `PipelineCompiler.create(...)`.
4. `PipelineCompiler.create` constructs the `CompilationHarness<PipelineProgramKey>` and returns a `PipelineCompiler`.
5. `PipelineCompiler.get(instanceType, contextShader, material, oit)` computes a `PipelineProgramKey` and calls `harness.get(key)`.

RenderCore already has a source-only `IrisIntermediateCompilationHarness<K>` that accepts a key-aware factory provider, but the audit did not find a live caller replacing Flywheel's harness in this reload path. The current source resolver/factory helpers are likewise not sufficient by themselves: `IrisIntermediateShaderInstanceFactory.forResolvedProgram` captures a resolved Iris program and its role before the Flywheel key reaches the provider. The key must be validated and mapped to an Iris role at the harness-provider boundary, not inferred after the linker receives only stage strings.

This points to a surgical integration seam around the `PipelineCompiler.create` harness construction/return, or around the exact `IndirectPrograms.reload` call site. A Mixin/transform must be descriptor-pinned and guarded; do not mutate a private final harness after construction or assume a standalone helper is already installed. The culling, apply, utility and OIT programs are separate compilers and must remain Flywheel-owned unless a dedicated implementation exists for them.

Reference:
- [PipelineCompiler.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [IndirectPrograms.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java)
- [FlwPrograms.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)

## 3. Actual indirect draw ABI

`IndirectCullingGroup.submit` groups draws by embedded state and `MaterialRenderState.materialEquals`, gets one program per group, binds it when it changes, applies `MaterialRenderState.setup(material)`, then submits the group's multi-draw-indirect commands.

`IndirectDraw.write` writes a 36-byte command:
- bytes 0–19: indexed indirect draw command (count, instance count, first index, base vertex, base instance);
- bytes 20–27: model index and matrix index;
- bytes 28–31: packed fog/cutout;
- bytes 32–35: packed material properties.

The indirect vertex shader computes `drawIndex = gl_DrawID + _flw_baseDraw`, reads `MeshDrawCommand` from the draw SSBO, unpacks material properties, and emits `flat out uvec2 _flw_packedMaterial`. The fragment shader reads that varying and unpacks fog/cutout/material state before calling the Flywheel fragment main.

The current Flywheel `IndirectCullingGroup.submit` path calls `drawProgram.bind()` directly and does not call RenderCore's `IrisFlywheelDrawSubmission.submit` or `IrisShaderInstanceGlProgram.setAdditionUniform`. Consequently, the wrapper's `pendingMaterial` remains null on this path and its `IrisFlywheelDrawUniforms.apply` is not invoked. The helper is not just ABI-incomplete for indirect draws; it is also not wired into the indirect submission call site.

Consequences for RenderCore:
- `IrisFlywheelDrawUniforms.apply(Material, baseVertex, baseInstance, shadowPass)` does not reproduce this transport. It uploads a uniform named `_flw_packedMaterial`, but the indirect pipeline declares a **varying** with that name, not a uniform.
- `baseInstance` is supplied by the indirect draw command and consumed through `gl_BaseInstance[ARB]`; it is not the wrapper's pending per-draw uniform.
- `_flw_baseDraw` is a distinct uniform for draw-ID rebasing (not the same as baseVertex/baseInstance). It is explicitly set for crumbling.
- The indirect vertex shader's material data must remain synchronized with the draw SSBO layout and multi-draw grouping. A per-material CPU uniform shortcut would be wrong for a batched multi-draw.

Pinned references:
- [IndirectCullingGroup.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java)
- [IndirectDraw.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java)
- [IndirectBuffers.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java)
- [indirect/main.vert](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/main.vert)
- [indirect/main.frag](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/main.frag)

## 4. Iris ownership and draw-state order

The built-in indirect submit path binds the program and then applies Flywheel material render state. That ordering can overwrite Iris blend/depth/write-mask state after `ShaderInstance.apply()`. The previous fragment-contract audit already identified this as a hazard; this path confirms it at the concrete multi-draw site.

A correct Iris adapter must define which state is Iris-owned and which Flywheel state is still allowed. Do not simply call the current submission helper around a whole multi-draw group: it has no representation for the indirect draw command stream, and its `materialSetup` callback runs after the shader is applied.

OIT is another separate path: three program modes are rendered through Flywheel's own OIT framebuffer/composite chain. It must remain unsupported until framebuffer ownership and Iris shaderpack output contracts are explicitly handled. Crumbling uses a distinct program role, material override and draw-buffer path; keep it rejected in the first tier.

## 5. Recommended next implementation plan

1. **Resolve backend reality first.** Determine whether a separate Iris integration in the target modpack registers a backend; otherwise the stock Flywheel backend predicates both reject shaderpack mode. Do not assume a Flywheel indirect DrawManager is running.
2. **Choose the smallest viable activation seam.** Prefer a narrowly guarded shader-program integration in the actual active backend if its lifecycle and draw ABI are compatible. A new backend requires a full Engine/DrawManager and is not a small registration task.
3. **Carry `PipelineProgramKey` into program creation.** Map context, instance type, light/material shader identity, cutout/debug and OIT explicitly before building an Iris ShaderInstance.
4. **Preserve indirect draw ABI if indirect is the selected engine.** Iris program stages must consume the indirect SSBO/draw-ID/varying contract; do not upload packed material as a scalar per-draw uniform.
5. **Add preflight before GL mutation.** Validate the actual material and draw mode at the group/submission boundary, and keep unknown materials, OIT, crumbling, Sable and unsupported shader roles fail-closed.
6. **Preserve Iris state.** Establish explicit texture/material-state responsibilities; do not run the full Flywheel `MaterialRenderState.setup` after Iris apply without proving the state subset safe.
7. Add source/fixture tests for draw ABI and gate decisions, then test on OpenGL 3.3+ with Iris + MakeUp in Minecraft. CI build success alone is not shader runtime validation.

## Validation boundary

This document is a source/API audit of the pinned Flywheel code and the existing RenderCore helper contracts. It does not claim that a custom Iris backend is registered in the user's instance, that an indirect manager is active under Iris, that the target Iris binary has been bytecode-attested, or that any shader compiles/links on the NVIDIA driver.
