# RenderCore ↔ Sable upscale boundary audit

Status: source-level call-order audit against the current `rendercore-0.25.0-dev` implementation and Sable 2.0.7 NeoForge source. This is not an in-game ordering trace.

## Current RenderCore boundary

`GameRendererMixin.rendercore$wrapWorldPass` uses MixinExtras `@WrapMethod(method = "renderLevel")`.

Its control flow is:
1. `WorldRenderScaler.beginWorldPass()` installs the scaled `MainTarget` as Minecraft's main target when scaling is active.
2. `original.call(deltaTracker)` executes the complete original `GameRenderer.renderLevel` body, including nested injections/wrappers applied to that method.
3. Only after `original.call` returns successfully does RenderCore call `WorldRenderScaler.endWorldPass()`.
4. If the original render method throws, RenderCore calls `abortWorldPass()` and deliberately does not composite an incomplete frame.

The source comment explicitly records that the wrapper's `finally` runs after nested TAIL injections, including Iris finalization. The hand path is separately rebound by the `renderItemInHand` HEAD injection through `bindWorldTargetForHand()`.

## Relation to Sable's Sodium hook

Sable 2.0.7's Sodium-specific `SodiumWorldRendererMixin` injects at `drawChunkLayer` TAIL and draws its sub-level render sources after Sodium's chunk layer. That callback is part of the world-level rendering work performed under Minecraft's `GameRenderer.renderLevel` call.

Therefore, by the current source call structure, Sable's post-Sodium sub-level draw should complete before RenderCore's `original.call` returns and before `endWorldPass()` performs temporal/spatial compositing. This is the intended safe ordering:
`beginWorldPass → complete GameRenderer world render (Sodium + Sable sub-levels + nested renderer hooks) → endWorldPass composite → native-resolution GUI/HUD`.

This is stronger than merely assuming a late `RETURN` injection: RenderCore wraps the entire method and composites after the wrapped original returns.

## What this does and does not prove

Established from source:
- The scaled target is installed before the wrapped world render starts.
- The compositor is called only after the wrapped `GameRenderer.renderLevel` returns normally.
- The hand render path explicitly rebinds the scaled target.
- Sable's sub-level drawing is injected into Sodium's `drawChunkLayer` tail.
- Exceptional world rendering skips composition and attempts to restore the native target.

Not established without a runtime trace:
- The exact ordering of every third-party wrapper around `GameRenderer.renderLevel` in the user's complete modpack.
- Whether Iris, Veil, DH or another mod schedules deferred work after the method returns.
- Whether all Sable/Veil render layers leave framebuffer, viewport, shader, blend, depth and scissor state in the expected condition.
- Whether DH LOD and all translucent/cloud/weather paths are inside the same scaled target boundary.
- Whether a mod retains a native-target reference captured before RenderCore swaps the main target.

## Required instrumentation / runtime validation

Add no speculative mixin or extra target swap before this ordering is measured. First validate with a small diagnostic trace around:
- RenderCore `beginWorldPass` and `endWorldPass`;
- entry/exit of Sodium `drawChunkLayer`;
- Sable sub-level draw start/end, including wrapped Veil render types;
- Iris world/shadow/hand/finalization callbacks where observable.

Record monotonic timestamps, active main-target identity, GL draw/read framebuffer IDs, viewport and RenderCore scale. Avoid per-frame blanket GL snapshots; capture only the state needed to establish target identity and boundary order.

Test in sequence:
1. Sodium without shader pack, Sable moving geometry.
2. Iris 1.8.14-beta.1 + MakeUp + Sable.
3. Add Create/Flywheel/Aeronautics moving visuals.
4. Add DH 3.4.1.
5. Repeat at 100%, 75%, 50%, 35% render scale and with world/shader/resource reloads.

A successful trace must show Sable's sub-level draw finishing before RenderCore's compositor begins. If it does, do not move the upscale boundary earlier. If a third-party deferred pass occurs after `GameRenderer.renderLevel`, identify its owner and lifecycle before changing the boundary.

## Sources

- RenderCore `GameRendererMixin.java`: https://github.com/1vanBolt/render-mod/blob/rendercore-0.25.0-dev/RenderCore-0.24.0-dev/src/main/java/dev/rendercore/mixin/GameRendererMixin.java
- RenderCore `WorldRenderScaler.java`: https://github.com/1vanBolt/render-mod/blob/rendercore-0.25.0-dev/RenderCore-0.24.0-dev/src/main/java/dev/rendercore/engine/WorldRenderScaler.java
- Sable 2.0.7 `SodiumWorldRendererMixin.java`: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.7-neoforge/common/src/main/java/dev/ryanhcode/sable/mixin/sublevel_render/impl/sodium/SodiumWorldRendererMixin.java

No runtime code, mixins, dependencies, configuration or installed mods were changed for this audit.
