# RenderCore OpenGL State Audit

## Scope and baseline

- Audited source branch: `rendercore-0.25.0-dev`
- Audited source HEAD: `de29b0c00e17ddab4098575dc63306bf6c028590`
- Audit/report branch: `agent/compatibility-audit`
- Source tree in that revision: `RenderCore-0.24.0-dev/src/main/java/dev/rendercore/`
- Scope: state changed by `WorldRenderScaler`, `DepthAttachmentUpscaler`, `SpatialUpscaler`, temporal capture/reconstruction, camera motion vectors, and optical-flow passes.
- ScalableLux and its compatibility mods are intentionally excluded.
- This is a source-level control-flow/state audit. It does not assert runtime failures that have not been observed.

## Executive summary

The current dev HEAD has materially improved state handling compared with a simple fullscreen-pass implementation: depth, spatial and temporal draw passes use `AutoCloseable` state guards; framebuffer-copy helpers use `finally`; and `GameRendererMixin` wraps the complete `renderLevel` invocation so abnormal world-render completion routes to `abortWorldPass()`.

No unconditional persistent leak of the listed raster state was proven in a normal completed pass. One source-confirmed exceptional-path gap remains: several `GlState` constructors change the active texture unit while still collecting the snapshot, before try-with-resources has acquired a guard. If snapshot construction throws after that mutation, `close()` is never called and the active unit can remain changed. The main target transition is also deliberately a target handoff, not a full snapshot/restore of the state that existed on entry; mods that require an arbitrary pre-existing read/draw FBO and viewport to survive `renderLevel` need a defined integration contract.

The dev branch advanced during the audit. `WorldRenderScaler` was rechecked at HEAD `de29b0c`. Changes since the initially fetched `22ef2da` add native-target recovery/retry and retain the target handle when restoration fails; the latest delta also avoids rebinding a saved target at shutdown if Minecraft no longer references it. These changes improve target-reference/bind recovery but do not add snapshots for arbitrary entry read/draw FBOs or viewport, and they do not change the pass-level state-guard findings below.

Blend functions/equations, cull mode, stencil funcs/ops, polygon-offset parameters, scissor rectangle, pixel-store settings and sample-coverage values are not modified by the audited passes. Those values therefore do not require restoration in these paths. A Minecraft runtime with the actual mod set is still required to establish whether other mods depend on nonstandard state at the `renderLevel` boundary or on the sample count/format of the targets.

## Findings

### F1 — GL-state snapshot construction can leak the active texture unit on failure

- **Severity:** Low; conditional exceptional path.
- **Files/methods:**
  - `engine/DepthAttachmentUpscaler.java`, `DepthAttachmentUpscaler.GlState()` (around lines 216–232)
  - `engine/SpatialUpscaler.java`, `SpatialUpscaler.GlState()` (around lines 378–393)
  - Similar active-unit iteration exists in `temporal/TemporalReconstruction.java`, `CameraMotionVectorPass.java`, and `OpticalFlowPass.java` state-guard constructors.
- **Changed state:** `GL_ACTIVE_TEXTURE`.
- **Source evidence:** The depth and spatial constructors call `glActiveTexture(GL_TEXTURE0)` before collecting texture/sampler bindings and before later capability/memory-stack snapshot work completes. Their callers use `try (GlState ignored = new GlState())`.
- **Scenario:** If any constructor snapshot operation throws after the active unit has changed but before the constructor returns, Java never assigns the resource to the try-with-resources variable and therefore never invokes `GlState.close()`. In the temporal reconstruction, motion-vector and optical-flow guards, an exception during the loop that visits texture units has the same shape: the active unit can remain on the last visited unit.
- **Impact:** Later Minecraft or mod rendering can observe a different active texture unit and bind a texture to the wrong unit if the exceptional snapshot path is reached.
- **Recommendation:** Make construction non-mutating where possible by querying each unit through a helper that snapshots and restores active unit in a local `try/finally`; alternatively use a factory that finishes a reversible snapshot before constructing the guard. Keep the guard close path as the normal body-exception restoration path.
- **Confidence boundary:** The incomplete unwind is proven by Java control flow. The audit does not claim that a particular driver/runtime actually throws during state queries.

### F2 — `renderLevel` target handoff does not restore an arbitrary entry FBO pair/viewport

- **Severity:** Medium; conditional integration-contract risk, not a proven in-game defect.
- **File/methods:** `engine/WorldRenderScaler.java`, `beginWorldPass()`, `bindWorldTargetForHand()`, `endWorldPass()`, `abortWorldPass()`.
- **Changed state:** framebuffer target binding and viewport through `RenderTarget.bindWrite(true)`. The pass changes the target to `worldTarget`, then finishes by binding the native output target.
- **Source evidence:** `beginWorldPass()` replaces the main-target reference and calls `worldTarget.bindWrite(true)`. `endWorldPass()` and `abortWorldPass()` restore the main-target reference and bind the output/native target. The class does not snapshot the read and draw FBO bindings or viewport at wrapper entry.
- **Scenario:** A caller/mod enters `GameRenderer.renderLevel` with intentionally distinct read and draw FBOs, or a custom viewport that is expected to survive the method. RenderCore's world pass and terminal rebind select its world/native target instead of restoring that arbitrary entry state.
- **Impact:** Such a caller's nonstandard framebuffer/viewport setup is not preserved across the wrapped world-render method. The normal Minecraft contract is expected to use the main target, so this is not evidence of a defect in the ordinary path.
- **Recommendation:** Document that `renderLevel` owns the world-pass target/viewport and that callers must rebind their own targets after the call, or add an explicit integration layer that captures/restores only caller-owned state without undoing the intended native-output handoff. Validate this contract with mods that wrap/re-enter world rendering.

### F3 — Restoration guards themselves are sequential, not best-effort

- **Severity:** Low; exceptional GL-call failure only.
- **Files/methods:** `GlState.close()` in `DepthAttachmentUpscaler`, `SpatialUpscaler`, `TemporalReconstruction`, `CameraMotionVectorPass`, and `OpticalFlowPass`; framebuffer restoration `finally` blocks in `WorldRenderScaler` and `TemporalColorHistory`.
- **Changed state:** Any later entries in a restoration sequence are skipped if an earlier restoration call throws a Java runtime exception.
- **Source evidence:** Each close/finally block performs multiple GL restore calls in sequence; there is no nested `finally` or per-state exception aggregation.
- **Scenario:** A GL binding/state restoration call throws while unwinding another exception. Remaining state categories in the same sequence are not restored by that block.
- **Impact:** A failure while restoring one state item can leave additional items at pass values.
- **Recommendation:** If the project intends to guarantee best-effort cleanup when GL calls themselves fail, isolate restoration actions and continue after recording the first failure, then report it. Do not add broad silent catches; preserve the first failure and attach subsequent ones.
- **Confidence boundary:** The skipped-follow-up control flow is source-confirmed. No runtime evidence shows that the OpenGL calls in these restore paths throw in the supported client.

## State-by-state assessment

| State category | Source-level handling | Assessment |
|---|---|---|
| Read/draw framebuffer bindings | `WorldRenderScaler` blit/depth-copy helpers and `TemporalColorHistory` capture snapshot both bindings and restore them in `finally`. Shader passes change draw binding only and restore it in guards. | Safe in normal return, early return and body-exception paths. The world-pass target handoff is intentionally not an entry-state snapshot (F2). |
| Draw/read buffer routing | Copy helpers save/restore both routes. Temporal, camera-vector and optical-flow fullscreen passes save/restore draw route after rebinding the prior draw FBO. Depth resolve and spatial pass do not call `glDrawBuffer`/`glReadBuffer`, so they do not change route selection. | Safe in the audited pass bodies. Buffer selection is FBO-associated; restore occurs after rebinding the saved FBO. |
| Viewport | Shader passes save and restore `GL_VIEWPORT`. The world-scale scope deliberately changes target/viewport and ends on native output. | Safe inside pass guards; see F2 for the outer target/viewport ownership boundary. |
| Scissor enable and rectangle | Blit/copy helpers save and restore scissor enablement; shader passes disable and restore its enablement. No audited call changes the scissor rectangle. | Safe; rectangle is untouched. |
| Depth test and depth mask | Shader passes save the depth-test enable and depth write mask; depth resolve explicitly configures depth testing/mask and restores both. | Safe. |
| Depth func and range | `DepthAttachmentUpscaler.GlState` snapshots `GL_DEPTH_FUNC` and `GL_DEPTH_RANGE` and restores them after writing `gl_FragDepth`. Other audited passes do not call `glDepthFunc` or `glDepthRange`. | Safe in the depth-resolve body and on body exceptions. |
| Blend | Fullscreen passes disable `GL_BLEND` and restore its enablement. They do not modify blend factors or equations. | Safe for the state they change; blend parameters are untouched. |
| Cull | Fullscreen passes disable `GL_CULL_FACE` and restore enablement. They do not change cull mode or front-face winding. | Safe for the state they change; parameters are untouched. |
| Stencil | Fullscreen passes disable `GL_STENCIL_TEST` and restore enablement. They do not change stencil funcs, masks or ops. | Safe for the state they change; parameters are untouched. |
| Polygon offset | Passes disable `GL_POLYGON_OFFSET_FILL` and restore enablement. They do not change factor/units/clamp or line/point offset state. | Safe for the state they change; parameters are untouched. |
| Color mask | Spatial, temporal and depth passes snapshot/restore `GL_COLOR_WRITEMASK`; depth resolve forces all color channels off, color compositors force them on. | Safe on normal and body-exception paths. |
| Framebuffer sRGB | Shader passes save/restore `GL_FRAMEBUFFER_SRGB`; temporal history capture does likewise. | Safe on normal and body-exception paths. |
| Texture units and bindings | Shader passes snapshot touched 2D bindings (unit 0; units 0–5 for temporal resolve; 0–2 for optical flow), sampler bindings and the previous active unit. Allocation/query helpers use `finally` for unit-0 texture binding and active-unit restoration. | Safe after a guard has been constructed; constructor acquisition gap is F1. Other texture targets are not changed in the audited pass bodies. |
| Shader program | Fullscreen guards snapshot and restore `GL_CURRENT_PROGRAM`. Resource compilation does not call `glUseProgram`. | Safe in normal and body-exception paths. |
| VAO | Fullscreen guards snapshot and restore `GL_VERTEX_ARRAY_BINDING`. | Safe in normal and body-exception paths. |
| Multisample coverage | Fullscreen passes toggle `GL_SAMPLE_ALPHA_TO_COVERAGE`, `GL_SAMPLE_COVERAGE`, and `GL_SAMPLE_MASK` and snapshot/restore those enable flags. They do not change sample coverage values or sample-mask values. | Enable flags are safe. Whether actual target sample counts/formats are compatible requires runtime/resource-format evidence. |
| Other multisample state | The audited code does not explicitly enable/disable `GL_MULTISAMPLE`, set sample shading, change alpha-to-one, or edit sample mask/coverage values. | No source-level mutation to restore. Target multisampling assumptions remain runtime-dependent. |

## Per-component audit

### `WorldRenderScaler`

- `beginWorldPass()` has several early returns before the scaled target is installed. The native/Fabulous-chain paths explicitly bind the native output; conflict/fail-closed/null-target returns do not make a new GL-state change in those branches.
- After replacing the main target, a `RuntimeException` is routed to `failAndRestore()`.
- `GameRendererMixin.rendercore$wrapWorldPass()` wraps the original method in `try/finally`. Successful completion calls `endWorldPass()`; exceptional completion calls `abortWorldPass()`.
- `endWorldPass()` catches compositor exceptions, restores the target reference, binds the native target, and clears `frameOutputTarget` in `finally`.
- `abortWorldPass()` attempts main-target restoration, outline-target resize and native-target bind independently, catching `RuntimeException` for each operation.
- `blitLinearFallback()` and same-size `copyDepthStencilAttachments()` save read/draw bindings, read/draw buffer routing and scissor enablement. Their early returns are inside `try`, so `finally` still restores those values.
- For scaled depth, `DepthAttachmentUpscaler.copyScaledDepth()` owns a separate state guard. Failure returns false and is logged; it does not bypass its guard after successful guard construction.
- Outer world-target setup changes are intentional pass transitions, not a generic guarantee to return the exact FBO/viewport pair that existed before `renderLevel` (F2).

### `DepthAttachmentUpscaler`

- Saves/restores draw FBO, program, VAO, active texture, unit-0 2D binding, sampler 0, depth func/range/mask, viewport, color mask, and all enable flags it changes.
- Disables blend, cull, scissor, stencil, sRGB, rasterizer discard, polygon offset fill, alpha-to-coverage, sample coverage and sample mask.
- It changes no read-FBO binding or draw-buffer route.
- The pass body is in try-with-resources; shader/GL runtime failures after acquisition unwind the guard before catch-side resource deletion.
- Exceptional snapshot construction has the F1 caveat.

### `SpatialUpscaler`

- Saves/restores draw FBO, program, VAO, active texture, texture/sampler 0, viewport, depth mask, color mask and its changed capability flags.
- `ensureIntermediate()` and `runPass()` are inside that outer guard, so their texture/FBO/viewport mutations are covered.
- Depth func/range are not changed. Read-FBO binding and buffer routing are not changed.
- Body exceptions unwind the guard before fallback handling and GL-object deletion.
- Exceptional snapshot construction has the F1 caveat.

### Temporal capture and fullscreen passes

- `TemporalColorHistory.capture()` saves read/draw FBOs and buffer routes, scissor and framebuffer-sRGB enablement. Its early returns from the guarded copy block execute `finally`.
- `TemporalColorHistory.allocate()` saves active texture, unit-0 texture and read/draw FBO bindings; it changes draw routing only on newly allocated private history FBOs. The pre-existing non-owned FBO routing is not changed.
- `TemporalReconstruction`, `CameraMotionVectorPass`, and `OpticalFlowPass` guard the draw pass and restore draw-buffer routing after rebinding the previous draw FBO.
- `CameraMotionVectorPass.allocate()` and `OpticalFlowPass.allocate()` restore draw FBO, active texture and unit-0 binding in `finally`; private target draw-buffer setup is retained on their private FBOs.
- Temporal passes' changed caps, viewport, program, VAO, texture/sampler bindings, depth mask and color mask are restored by the guards.
- The snapshot-constructor edge and restoration-call failure caveats are F1/F3.

## Verified safe areas

1. Existing temporal and camera-vector fixes that save/restore `GL_DRAW_BUFFER` remain present at this HEAD.
2. The state guards restore `GL_DRAW_BUFFER` only after rebinding the saved draw FBO, preserving per-FBO routing rather than applying the saved selection to the private FBO.
3. Fullscreen passes disable and later restore the blend/depth/cull/scissor/stencil/sRGB/rasterizer-discard/polygon-offset/sample-coverage enable flags they alter.
4. `DepthAttachmentUpscaler` specifically restores `GL_DEPTH_FUNC`, `GL_DEPTH_RANGE`, `GL_DEPTH_WRITEMASK`, `GL_COLOR_WRITEMASK` and viewport.
5. Blit/copy early returns and body exceptions in `WorldRenderScaler` are inside `try/finally` scopes for framebuffer bindings and routing.
6. Exceptional `renderLevel` exit is handled by the wrapper's `finally` and separate `abortWorldPass()` path rather than relying only on a RETURN injection.
7. No audited pass changes blend factors/equations, cull mode, stencil operations, polygon-offset parameters, scissor rectangle, pixel-store state or sample coverage values.

## Questions requiring runtime verification

The following cannot be closed from RenderCore source alone:

- Whether mods in the actual pack enter/leave `renderLevel` with a distinct read FBO, draw FBO or custom viewport that they expect to survive. Test with Iris, Veil, Distant Horizons, and any perspective/capture mod enabled.
- Whether `RenderTarget.bindWrite(true)` and target resize behavior on the exact Minecraft/NeoForge build has the assumed FBO/viewport effects and whether another mod modifies them around the `renderLevel` wrapper.
- Whether each framebuffer is single-sample and its depth/stencil format matches the assumptions used by the scaled depth resolve.
- Whether target resize, level reload, Fabulous transparency, exceptions during rendering, and shutdown exercise all restore paths without driver errors.
- Whether sample coverage/multisample state inherited from third-party passes changes pixels on the actual output formats despite the enable-state reset.
- Whether a GL error or driver/context failure during state snapshot/restore makes F1/F3 reachable in a real session.

Recommended runtime capture: before and after the `renderLevel` wrapper and each compositor, record read/draw framebuffer bindings, read/draw buffers, viewport, scissor enable/box, depth test/mask/func/range, blend/cull/stencil/polygon-offset enables, color mask, framebuffer-sRGB, active texture and touched texture/sampler bindings, program, VAO, plus multisample enable/coverage parameters and target sample counts. Compare a Vanilla baseline with the exact Iris/Veil/DH/Flywheel mod set; do not infer runtime state from average frame rate.


## Current 0.25.0-dev pass-state follow-up (2026-12-29)

Reviewed current implementations of `SpatialUpscaler`, `DepthAttachmentUpscaler`, `TemporalReconstruction`, `CameraMotionVectorPass`, and `OpticalFlowPass`, including their private GL state guards.

### Confirmed restoration coverage

- Spatial and temporal fullscreen passes restore program, VAO, draw framebuffer, viewport, active texture, touched texture/sampler bindings, color/depth write masks, and the capability flags they disable.
- Temporal reconstruction, camera motion vectors, and optical flow explicitly preserve draw-buffer selection because they call `glDrawBuffer` on their private/output framebuffer paths.
- The spatial and scaled-depth passes do not change draw-buffer selection; they rely on the existing per-FBO selection and restore the draw framebuffer binding.
- The scaled-depth pass additionally restores depth function/range and the depth write mask.
- Restoration actions use the shared best-effort helper, so one failed restore action does not skip later actions.

### Remaining limitations / verification

- These guards restore the state each pass changes; they are not a full snapshot of every OpenGL state bit in the context. That is appropriate only while each pass's mutation set remains controlled. Any new GL state mutation must be added to its matching guard and audit.
- Smoke tests verify restoration sequencing and exception aggregation, not actual driver state. They cannot validate state interactions with Iris, Veil, DH or Flywheel.
- No runtime evidence yet confirms framebuffer completeness, shader output, draw-buffer assumptions, or state restoration on the GTX 1650 driver.

**Source review result:** no new confirmed GL-state leak was found in the reviewed current-dev pass implementations. This is not a runtime compatibility verdict.
