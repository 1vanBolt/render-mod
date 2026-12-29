# RenderCore Render Hook SPI

Status: initial public API implementation; the current branch head passed the GitHub Actions build in run #188 (commit `f135b14`). The build compiles the mod and runs the configured smoke checks. Minecraft runtime validation has not been performed.

## Purpose

`RenderCoreIntegration` currently supports provider registration. The render-hook SPI adds a separate, narrow contract for optional adapters that need to synchronize with RenderCore's live world-render lifecycle. It does not contain Iris, Distant Horizons, Create/Flywheel, Veil, or other third-party code and does not claim compatibility with them.

## Registration

An add-on registers a hook through:

```java
RenderCoreRenderHooks.Registration registration =
        RenderCore.registerRenderHook("example.renderer", (phase, context) -> {
            // Synchronous render-thread callback.
        });
```

The returned registration is `AutoCloseable`; close it when the add-on is unloaded or no longer needs callbacks. IDs are normalized to lowercase and must be unique while registered.

## Phases

| Phase | Meaning | Target state |
|---|---|---|
| `WORLD_PASS_BEGIN` | RenderCore has swapped Minecraft's main target and bound the scaled world target. | World target is active. |
| `BEFORE_COMPOSITE` | Minecraft's native target has been restored; the completed world target is ready for composition. | Native output is bound. |
| `AFTER_COMPOSITE` | Color and supported depth attachment work has completed. | Native output contains the completed frame. |
| `WORLD_PASS_ABORT` | World rendering or composition failed; RenderCore attempted native-target recovery. | Inspect context and do not assume recovery succeeded. |

Callbacks are synchronous on the Minecraft render thread. A callback must be fast, must not block or schedule GL work on another thread, and must not retain frame-scoped target references.

## Context and ownership

`RenderCoreRenderContext` supplies the frame index, borrowed native/world target references, dimensions, and active render scale. The references are observational/borrowed: adapters must not resize, destroy, replace, or take ownership of them. They are valid only during the callback.

An adapter that changes GL state must restore every changed state before returning. RenderCore does not wrap arbitrary third-party callback code in a full GL-state snapshot.

## Failure isolation

A hook throwing a non-fatal exception/error is logged, disabled, and removed. Other hooks and Minecraft's render pass continue. Fatal VM errors and ThreadDeath are rethrown rather than hidden. This deliberately favors renderer stability over retrying an adapter that may have left driver state corrupted. The adapter should perform its own cleanup before throwing where possible.

## Explicit non-goals

- No automatic detection or interception of Iris, DH, Create/Flywheel or Veil internals.
- No guarantee that a mod's private render targets or callbacks occur inside RenderCore's wrapped `GameRenderer.renderLevel` invocation.
- No permission to seize another renderer's device, presentation chain, or GL context.
- No off-thread OpenGL calls.
- No runtime compatibility claim based on compilation or smoke tests.

## Next integration work

A dedicated adapter can now subscribe to these phases. Each adapter still needs version-specific source review and in-game validation for its own render phases, targets, transparency, resize, reload and shutdown behavior.
