# RenderCore 0.26 — Renderer Core milestone

Status: proposed engineering milestone; implementation must remain on `rendercore-0.25.0-dev` until the user explicitly approves a version/branch transition.

## Why this milestone exists

The project has accumulated useful safeguards around temporal history, framebuffer allocation, target restoration, GL state, diagnostics and compatibility research. The next meaningful gain should not be another isolated defensive patch. It should consolidate those pieces into a coherent render-pipeline contract and qualify the real modpack against that contract.

This milestone does **not** claim that DX12 rendering is ready. APIRender's Java integration was inspected, but its native C/C++ engine source was not supplied. A DLL override/bootstrap is not a DX12 renderer, and reverse engineering vendor binaries is out of scope.

## Target environment

- Minecraft 1.21.1 / NeoForge 21.1.265 / Java 21.
- Sodium 0.8.15, Iris 1.8.14 beta, MakeUp, Colorwheel.
- NTM Decentralized Edition beta.16 + its matching Space addon beta.6-hotfix.
- Create 6.0.10, Aeronautics, Flywheel, Sable.
- Distant Horizons 3.4.1.
- FancyMenu and JEI remain first-class UI compatibility targets.
- ScalableLux is explicitly out of current scope per user instruction. Do not inspect, modify, remove, or make RenderCore depend on it unless the user reopens the topic.
- Continuum, Continuum Space, Golem Core and GemRender are out of scope.

## Milestone outcome

A reliable OpenGL renderer path with explicit pass ownership and deterministic fallback behavior. The user should be able to enable RenderCore and know which path is active, why a feature is unavailable, and whether a frame was rendered completely.

### Workstream A — Render-pass contract

1. Define explicit pass boundaries and ownership for world, sky, opaque terrain, translucent terrain, entities/block entities, particles, clouds/weather, first-person hand, shader composites, DH LOD and native-resolution UI.
2. For each pass, document its expected framebuffer, viewport, draw/read buffers, depth/stencil, scissor, blend, cull, shader/program and texture/sampler state.
3. Keep target changes scoped and exception-safe. Every fallback must restore Minecraft's native target and must never composite an incomplete frame.
4. Avoid blanket GL-state snapshots or per-frame state polling. Capture only state that a pass changes or demonstrably needs to preserve.

### Workstream B — Target lifecycle and resolution correctness

1. Make native output, scaled world target, auxiliary targets and shader-owned targets explicit resources with clear owners.
2. Centralize resize/recreate/destroy transitions for window resize, scale change, resource reload, world unload and client shutdown.
3. Ensure depth/stencil semantics are explicit for each output path; do not silently claim depth correctness when a copy was skipped.
4. Replace ad-hoc compatibility fallbacks with named capability decisions and bounded diagnostics.
5. Keep GUI/HUD at native resolution and preserve FancyMenu/JEI input, focus and overlays.

### Workstream C — Modpack qualification

Qualify in this order, comparing RenderCore disabled/enabled at identical settings:

1. Vanilla/Sodium OpenGL baseline and world target/composite.
2. Iris + MakeUp + Colorwheel, including shader reload, shadow/hand passes and backend selection.
3. NTM DE beta.16 doors, machines, particles and custom render types.
4. Matching NTM DE Space sky, celestial objects, clouds and dimension transitions.
5. Create/Flywheel/Aeronautics and Sable moving/sub-level visuals (wheels/cart as a separate category).
6. Distant Horizons 3.4.1 LOD boundary, depth/occlusion, resize and renderer shutdown.
7. FancyMenu/JEI screen, overlay, search, keyboard focus, mouse and camera interaction.
8. Fabulous/no-shader path and vanilla transparency chain fallback.

A source audit is not a runtime pass. Record exact mod versions, active backend, shader state, scale, output dimensions and logs for each runtime result.

### Workstream D — Performance evidence

1. Keep frame-time telemetry, not FPS average alone: average, 1% low, frame-time percentiles and spike count.
2. Attribute CPU and GPU pass costs separately where supported; never infer GPU time from wall-clock CPU time.
3. Benchmark native vs scaled output at repeatable camera positions and warm-cache conditions.
4. Do not optimize a pass until its cost is measured and its correctness is established.
5. Temporal reconstruction/frame generation remains gated on valid, continuous history captures and stable motion data.

### Workstream E — Native backend contract (design only until a lawful implementation path exists)

Define the backend contract around:
- device/adapter and capability discovery;
- resource creation/destruction and format mapping;
- command submission and synchronization;
- shader compilation/translation and pipeline state;
- render-target and presentation ownership;
- resize, device loss and shutdown;
- interoperability with Iris, Sodium, DH and mod-issued GL commands.

A real DX12 implementation requires a documented native ABI and implementation source or an independently authored backend. Do not ship a renamed OpenGL path as DX12, do not capture/read back completed frames, and do not reverse engineer APIRender/vendor binaries.

## Exit gates

The milestone is not complete until all of these are true:

- Build and dependency-free smoke tests pass.
- OpenGL baseline renders complete frames with correct color and depth behavior.
- Iris + MakeUp + Colorwheel completes world, shadow and first-person paths without state leakage.
- NTM DE + matching Space addon render their doors, machines and sky paths.
- Create/Aeronautics/Sable moving visuals remain visible and correctly shaded.
- DH LODs composite with correct depth/occlusion.
- FancyMenu and JEI retain UI/input behavior.
- World reload, resource reload, resize and client shutdown release resources cleanly.
- Performance results include frame-time distributions and are compared against the same native baseline.

## Current known blockers / unproven areas

- The vanilla Fabulous transparency PostChain is intentionally handled by a native-resolution fallback because its captured main-target references cannot safely follow the current per-frame target swap.
- Iris source inspection suggests its primary targets follow the currently active main target, but runtime qualification is still required for shadows, hand and final composition.
- DH 3.4.1 on Minecraft 1.21.1 uses raw OpenGL; its exact pass boundary and target ownership remain unverified from the exact release source.
- NTM DE and its Space addon have been source-audited, but no current RenderCore runtime pass has been demonstrated.
- Temporal capture previously failed with GL_INVALID_OPERATION in the user's runtime log. Do not call temporal reconstruction stable until successful captures are visible in a fresh log.
- The current native bootstrap only prepares an LWJGL library override. It does not initialize a DX12 device or execute Minecraft rendering on DX12.

## Execution rule

Work in large, reviewable vertical slices. Each slice must include implementation, a meaningful automated test where feasible, CI evidence and a clear statement of what remains runtime-unverified. Do not ask the user to reinstall Minecraft for every intermediate commit. Keep PR #1 open and do not merge or modify `main` without explicit user approval and meaningful runtime testing.
