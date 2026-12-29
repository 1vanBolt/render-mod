# RenderCore Renderer Lifecycle Audit

## Scope and evidence

This is a source-level audit of the lifecycle/shutdown changes authored on the former `agent/compatibility-audit` branch. The reviewed implementation commits include:

- `29a3c7570d` — release client diagnostic render target and reset telemetry state.
- `6625a3a7f0` — invoke diagnostic cleanup and `WorldRenderScaler.close()` from `GameRenderer.close()` at HEAD.
- `7c18574654` — release GPU timer queries from renderer shutdown.
- `3be2d3b06e7f` — centralize GPU timer ownership in `WorldRenderScaler.close()`.
- `6ab610778272` — isolate renderer resource cleanup into independent guarded operations.

This report reviews source structure only. It does not claim that shutdown, world reload, resource reload, or GL-context timing has been validated in a running Minecraft client.

## Executive summary

The changes improve cleanup coverage and fault isolation: diagnostic targets and telemetry receive an explicit shutdown path; timer-query ownership is centralized; and individual GPU resource groups are closed in separate try/catch blocks so one failure does not automatically skip every later cleanup step.

**Verdict: PARTIAL / NOT RUNTIME-VERIFIED.** One important target-lifetime hazard remains in the reviewed `WorldRenderScaler.close()` implementation and should be fixed before adopting that implementation.

## Findings

### L1 — Main-target restoration failure can be followed by destruction of the still-referenced world target

**Severity: High — confirmed source-level hazard.**

In `WorldRenderScaler.close()`, restoring `frameOutputTarget` is attempted inside a try/catch. Regardless of whether restoration succeeds, the method later attempts `worldTarget.destroyBuffers()` and finally clears `worldTarget` and `frameOutputTarget`.

If `restoreMainTarget(...)` fails while Minecraft still references `worldTarget` as its main render target, the cleanup path can destroy the buffers of a target that remains reachable from Minecraft. Clearing the Java references does not repair Minecraft's main-target reference.

**Required behavior:** only destroy the world target after confirming Minecraft no longer references it. If restoration fails, preserve the target/reference in a safe fail-closed state and log the failure; do not destroy a potentially active main target.

This finding is why the lifecycle cleanup changes must not be copied wholesale into the development branch.

### L2 — Independent cleanup guards improve failure isolation

**Severity: Positive design improvement.**

The revised close method independently attempts cleanup for:

- `GpuPassTimer`
- `TemporalColorHistory`
- `TemporalReconstruction` and associated motion passes
- `SpatialUpscaler`
- the scaled world render target

This is preferable to one large cleanup block where an exception from an early resource owner prevents later owners from releasing their resources.

**Caveat:** the individual guards catch `RuntimeException`; they do not prove that every possible native/GL failure is recoverable. Cleanup should remain best-effort and must not hide a still-referenced target hazard (L1).

### L3 — GPU timer ownership is more coherent after centralization

**Severity: Positive design improvement.**

The timer-query pool is closed from `WorldRenderScaler.close()`, including the temporal-only case where `SpatialUpscaler` may never have been initialized. Removing the duplicate `GpuPassTimer.close()` call from `SpatialUpscaler.closeGlResources()` avoids split ownership and double-close ambiguity.

The remaining assumption is that `WorldRenderScaler.close()` is reached for every lifecycle path that can allocate timer queries. That assumption needs runtime verification.

### L4 — Diagnostic resources receive an explicit renderer-shutdown path

**Severity: Medium — source-level improvement, timing unverified.**

`RenderCoreClientEvents.close()` releases `TARGET_PROBE`, clears the frame ledger, and resets diagnostic scheduling state. `GameRendererMixin` invokes this method before `WorldRenderScaler.close()` from an injection at `GameRenderer.close()` HEAD.

The source does not prove that the OpenGL context is valid at this exact injection point across all client shutdown/reload paths. It also does not prove that the diagnostic target cannot be used again after cleanup during an unusual close/recreate sequence.

**Required runtime checks:** normal client exit, repeated world leave/re-enter, renderer recreation/resource reload if supported, and shutdown after enabling the target probe.

### L5 — Cleanup state reset is comprehensive but should follow safe resource ownership

**Severity: Medium.**

The revised method resets `worldTarget`, `frameOutputTarget`, `active`, `failedClosed`, warning/log flags, and cached target dimensions after cleanup attempts.

Resetting state is useful, but clearing ownership references must not happen when the underlying resource may still be attached to Minecraft's active main-target field (see L1). Ownership state should reflect whether release actually succeeded.

## Required runtime verification matrix

| Scenario | What to verify |
|---|---|
| Exit from title screen | No GL exception; diagnostic resources released |
| Exit while in a world | Native/main target restored before scaled target destruction |
| Leave and re-enter a world repeatedly | No stale target, leaked FBO, or double destruction |
| Resize before exit | Correct target identity and dimensions during cleanup |
| Probe enabled, then exit | Probe target released while GL context is valid |
| Temporal-only mode, then exit | GPU timer queries released even without spatial upscaler initialization |
| Injected cleanup failure | Later independent cleanup steps still run; active main target is never destroyed |

## Recommendation

Keep lifecycle auditing separate from implementation. Port only the independently verified ownership improvements after resolving L1 and checking the current development-branch implementation. Do not treat successful compilation or smoke tests as proof of GL-context validity or safe Minecraft shutdown.

**Overall status:** source audit completed; runtime lifecycle validation pending.
