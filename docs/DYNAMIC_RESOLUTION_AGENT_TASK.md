# Autonomous Agent Task — Dynamic Resolution Controller

## Mission

Implement RenderCore's **dynamic resolution system** as a self-contained performance subsystem on branch `agent/dynamic-resolution`.

This is a parallel workstream. The primary RenderCore branch is separately hardening OpenGL resource lifetimes. Do not edit that workstream's resource-cleanup code.

Work autonomously from start to finish. Do not stop after planning, do not wait for user messages, and do not request approval for routine edits, commits, tests, or documentation. Make reasonable engineering decisions, document assumptions, and keep moving. If a genuine blocker cannot be resolved safely, document it and continue with independent parts.

## Repository and branch

- Repository: `1vanBolt/render-mod`
- Your branch: `agent/dynamic-resolution`
- Branch base: current `rendercore-0.25.0-dev`
- Minecraft: 1.21.1
- Loader: NeoForge 21.1.265
- Java: 21
- Current code root: `RenderCore-0.24.0-dev/src/main/java/dev/rendercore/`
- Keep all work on your branch.
- Do not modify `main`, `rendercore-0.25.0-dev`, or the existing primary PR.
- Do not merge anything.
- When the work is coherent and CI is green, open a **draft PR targeting `rendercore-0.25.0-dev`**, not `main`. Leave it unmerged.

## Scope: dynamic resolution only

Implement a robust controller that adjusts the effective world render scale in response to sustained frame-time pressure, with the goal of maintaining a configurable FPS target while avoiding rapid oscillation.

This is a real feature, not just a design document. Implement the controller, integrate it into the frame loop and render-scale selection, expose working settings, add tests, and document behavior.

### Existing relevant code to inspect first

- `config/RenderCoreConfig.java` — already contains `dynamicResolution`, `renderScale`, load/save and accessors.
- `client/RenderCoreClientEvents.java` — frame timing and FrameLedger sampling.
- `telemetry/FrameLedger.java` — rolling frame-time statistics.
- `client/sodium/RenderCoreSodiumConfig.java` — existing RenderCore settings page; dynamic-resolution option is currently disabled.
- `engine/WorldRenderScaler.java` — actual world target sizing / scale consumption.
- `config/UpscalerMode.java` and current upscaler capability checks.
- Existing tests and build setup.

Read the current implementation rather than assuming these files still match an earlier description.

## Required behavior

1. **Frame-time driven control**
   - Use measured frame time, not FPS integer rounding, for decisions.
   - Use a stable rolling/EMA signal and hysteresis so one-off spikes do not immediately reduce resolution.
   - React to sustained over-budget frames and recover gradually when there is headroom.
   - Do not make decisions before a minimum warm-up/sample count.
   - Never adjust more frequently than a deliberate cooldown.
   - Avoid oscillation with separate downscale/upscale thresholds or equivalent hysteresis.

2. **Safe scale bounds**
   - Scale steps must be quantized (normally 5 percentage points).
   - Never go below a configurable minimum or above the user's configured maximum/base render scale.
   - Clamp all persisted values and validate them on load.
   - A configured base render scale of 75% must not be silently raised to 100%.
   - A manual dynamic-resolution disable must immediately return to the configured base scale.
   - Do not write config to disk every frame or on every scale step.

3. **Runtime scale separation**
   - Keep the user's configured/base render scale distinct from the controller's transient effective scale.
   - Do not mutate/persist the user's base setting to implement temporary adjustments.
   - Introduce a clean runtime-effective-scale contract and make the world scaler consume it.
   - Ensure reload, world unload, menu transitions, config disable, unsupported upscaler mode, and shutdown reset or suspend the controller predictably.
   - Avoid changing render scale during an active world render pass; apply changes only at a safe frame boundary.
   - Prevent the controller from repeatedly reallocating targets when the effective scale has not changed.

4. **Capability-aware operation**
   - Do not activate dynamic resolution if RenderCore is disabled.
   - Do not activate it when the selected path cannot upscale the reduced target back to native output. Inspect actual capabilities and fail closed.
   - Do not imply that frame generation is implemented or required.
   - Keep the current OpenGL path as the primary supported path.
   - Do not add a dependency on APIRender, native DX12, Vulkan, or another mod.

5. **Settings UI**
   - Make the existing Dynamic Resolution option functional in the Sodium settings integration.
   - Add a target FPS option and minimum render-scale option (and maximum only if genuinely needed; the user's configured base scale should normally act as maximum).
   - Use the existing Sodium Config API patterns, localization keys, storage handler and RenderCoreConfig persistence.
   - Do not break Sodium settings navigation or other RenderCore pages.
   - Add clear tooltips describing that dynamic resolution changes world resolution, not GUI/HUD resolution.
   - Do not claim a setting works if it is not wired to runtime behavior.

6. **Diagnostics**
   - Expose current effective scale and controller state (warming up / holding / downscaling / recovering / disabled or equivalent) through existing telemetry/logging without spamming logs.
   - Do not add a permanently visible overlay by default.
   - Keep diagnostics low overhead.

7. **Tests**
   - Add deterministic, dependency-light tests for the controller.
   - Cover warm-up, sustained overload, recovery, hysteresis, cooldown, min/max clamps, invalid config values, and disabled/reset behavior.
   - Tests must not require launching Minecraft or a GPU.
   - Ensure test classes are actually run by the repository's build/CI, or explicitly document why a smoke-test entrypoint is not part of Gradle's normal test lifecycle.

## Engineering constraints

- No changes to native renderer execution, JNI, DLL loading, shader algorithms, temporal reconstruction, motion vectors, optical flow, framebuffer allocation/deletion, or GL state guards. These belong to other workstreams.
- Avoid modifying `WorldRenderScaler` beyond the minimal scale-consumption integration needed for the runtime effective scale. Do not refactor its resource lifecycle.
- Avoid modifying `GpuPassTimer`, `GlResourceCleanup`, and the temporal pass classes.
- Do not remove or disable existing functional mods or compatibility code.
- Preserve FancyMenu, JEI, custom GUI, overlays, focus, input and native-resolution HUD behavior.
- Keep source changes focused. Prefer a small controller class with explicit inputs/outputs and no direct GL calls.
- Do not introduce external libraries.
- Keep comments truthful: no unsupported claims about actual GPU utilization or native frame pacing.

## Performance and correctness details

- The controller must not allocate per frame.
- Use monotonic time or frame counts for cooldown.
- Consider low FPS due to CPU-bound frames: dynamic resolution cannot solve CPU bottlenecks. Use conservative control and make this limitation clear.
- Do not use a single max-frame spike as a control signal.
- Avoid a controller that continually fights the user's manual render-scale changes.
- Ensure settings changes are picked up without restarting the game where feasible.
- Make the effective scale deterministic for a given input history so tests can reproduce decisions.

## Workflow — mandatory autonomous loop

1. Inspect source and build/test setup.
2. Write a short implementation plan into `docs/DYNAMIC_RESOLUTION_DESIGN.md`, then immediately implement; do not wait for review.
3. Implement controller and config persistence.
4. Integrate with frame sampling and world-scale selection.
5. Wire Sodium UI and localization.
6. Add and run deterministic tests.
7. Run the full Gradle build using the repository's documented command.
8. Fix all compile/test failures caused by your changes.
9. Update `HANDOFF.md` and add a focused changelog entry for the feature.
10. Commit coherent milestones as you go; do not leave all work uncommitted.
11. Verify your branch contains only your dynamic-resolution work.
12. Open a draft PR targeting `rendercore-0.25.0-dev` when CI is green.
13. In the PR description, clearly separate:
    - implemented and build-verified behavior,
    - tests actually executed,
    - runtime behavior still requiring in-game verification,
    - known limitations / CPU-bound cases.

## Completion criteria

The task is complete only when:
- the runtime controller is implemented and integrated;
- the user-configured base scale is never overwritten by transient adjustments;
- dynamic-resolution settings are functional and persisted;
- deterministic tests pass;
- Gradle build and GitHub Actions CI pass;
- docs and handoff are updated;
- a draft PR against `rendercore-0.25.0-dev` exists and remains unmerged.

Do not stop at an audit, proposal, or TODO list. Build the feature.
