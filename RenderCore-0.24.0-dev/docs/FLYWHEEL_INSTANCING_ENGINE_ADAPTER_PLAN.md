## Purpose

Implementation workspace for the first functional RenderCore-owned Flywheel instancing backend, reusing Flywheel's proven Engine/DrawManager lifecycle instead of replacing Create visualization management.

## Intended implementation

- Reuse the stock Flywheel `EngineImpl` and `InstancedDrawManager` lifecycle where the public ABI permits.
- Keep RenderCore-specific shader compilation and Iris program ownership at the compiler seam.
- Preserve visualization context, instancer provider, frame plans, light updates, normal and crumbling render calls, OIT handling, render-thread deletion, and resource reload behavior.
- Keep the backend capability predicate cheap, side-effect-free, and fail-closed.
- Preserve backend coexistence and the provisional priority decision from the registration audit; validate exact priority behavior before activation.
- Do not let the opt-in registration probe masquerade as a working renderer.

## Acceptance criteria

- A real Engine is created only after the backend capability predicate succeeds.
- No no-op context/provider or silently skipped draw path.
- Create moving contraptions, block entities, entities, and light updates retain their visuals.
- Unsupported OIT/crumbling/shadow/material combinations reject or use an explicitly verified fallback.
- Resource reload, world unload, and dimension changes release/recreate resources on the render thread.
- Automated lifecycle tests pass before in-game activation is considered.

## Safety boundary

This PR is not considered ready for normal use until the compiler routing and role policy PRs are complete. No user config is changed and no backend is made default.

## Validation

No implementation or runtime claim is made by this initial plan commit.