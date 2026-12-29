# Sable 2.0.7 Sodium sub-level render-path audit

Status: source audit of the Sable 2.0.7 NeoForge release branch. This documents the path RenderCore must coexist with; it does not establish that RenderCore currently breaks or fixes Sable.

## Build baseline

The Sable branch `mc1.21.1-2.0.7-neoforge` declares:
- Minecraft 1.21.1
- NeoForge 21.1.228
- Java 21
- Sodium `0.8.14-beta.3+mc1.21.1`
- Iris `1.8.14-beta.1+1.21.1-neoforge`
- Flywheel 1.0.6
- Veil 4.6.0

The user's recorded stack is MC 1.21.1 / NeoForge 21.1.265 / Sodium 0.8.15 / Iris 1.8.14-beta.1 / Flywheel 1.0.7-48 / Veil 4.6.0. This is a close source baseline, but not an exact build/runtime match. In particular, Sable's published source pins Sodium 0.8.14-beta.3 and Flywheel 1.0.6, not the user's exact Sodium/Flywheel artifacts.

Sable 2.0.7 release notes say it updates Veil to 4.6.0. Its source build pins the same Iris beta as the user.

## Renderer selection

Sable's `AbstractSableMixinPlugin.onLoad()` calls `SodiumCompat.isLoaded()` and logs whether it is using Sodium or Vanilla renderer mixins.

Its `shouldApplyMixin()` chooses exactly one sub-level renderer family:
- Sodium present: `sublevel_render.impl.sodium.*`
- Sodium absent: `sublevel_render.impl.vanilla.*`

This means the Sodium sub-level path is not a passive optional optimization when Sodium is loaded; Sable selects its Sodium-specific mixins for rendering.

## SodiumWorldRendererMixin path

The Sable 2.0.7 `SodiumWorldRendererMixin` targets `net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer` with `remap = false`.

Important hooks:

1. `getVisibleChunkCount` return value is increased by the visible section count of all Sable sub-levels.
2. `setupTerrain` injects at the invocation of `RenderSectionManager.markGraphDirty()` and updates sub-level culling through `SubLevelRenderDispatcher.updateCulling(...)`, using the current camera and a Veil `RenderFrustum` bridge.
3. `setupTerrain` TAIL calls `SubLevelRenderDispatcher.preRenderChunks(camera)` and compiles sub-level sections. Queue policy is read from Sodium's `SodiumClientMod.options().performance.chunkBuildDeferMode`.
4. `scheduleRebuildForChunk(IIIZ)V` TAIL marks the corresponding sub-level section dirty when the changed chunk belongs to a sub-level.
5. `drawChunkLayer` TAIL draws Sable's sub-level render sources after Sodium's chunk layer. It calls `RenderType.setupRenderState()`, obtains the active shader, applies default uniforms, invokes `SubLevelRenderDispatcher.renderSectionLayer(...)`, clears the shader and render state, then separately handles layers wrapped in Veil `RenderTypeWrapper` / `LayeredRenderType`.

The separate `LevelRendererMixin` also overwrites `isSectionCompiled(BlockPos)` to query Sable's sub-level render data for sub-level positions and otherwise delegates to Sodium through `LevelRendererExtension.sodium$getWorldRenderer()`.

## RenderCore implications

1. Sable sub-level geometry is drawn in a post-Sodium `drawChunkLayer` callback. RenderCore must preserve the active render target, viewport, projection/model-view matrices, depth state, blend state, shader state and render-type state across this boundary.
2. Do not assume all world geometry is submitted from Sodium's ordinary chunk draw path. Sable's sub-level draw happens after the Sodium layer and routes through `SubLevelRenderDispatcher`.
3. Any RenderCore pass interception or render-target swap must be validated against this callback ordering. A state restore that overwrites changes made by Sodium/Sable/Veil would be unsafe.
4. Sable's culling and section compilation are driven from Sodium's `setupTerrain` lifecycle. RenderCore must not block, re-enter, or move these calls to a different thread.
5. Sable uses Sodium's newer Config API for chunk build queue selection and `LevelRendererExtension.sodium$getWorldRenderer()`. Do not reintroduce pre-0.8 assumptions such as `SodiumGameOptions.performance` or old unprefixed Sodium-added members.
6. This is an especially useful test path for Create contraptions and Sable wheels/cart: test ordinary world blocks separately from sub-level render sources, then test both under Iris + MakeUp.
7. RenderCore's world upscaling must happen only after the complete world geometry path has finished, including Sable's post-Sodium sub-level layers. An early upscale or target swap before Sable's `drawChunkLayer` tail could make moving geometry render at a different scale or into a different target from ordinary chunks. Verify this at both 100% and reduced render scales.
8. No evidence here identifies the root cause of any transparency or visibility issue. The audit only identifies the exact rendering boundary and state contract that should be instrumented.

## Required RenderCore regression tests

- Sodium + Sable, no Iris: ordinary chunks and moving sub-levels render correctly.
- Sodium + Sable + Iris 1.8.14-beta.1 + MakeUp: repeat the same test and compare the post-`drawChunkLayer` state.
- Create contraptions and Sable moving geometry: static-to-moving transition, camera movement, sub-level culling boundaries, and all render layers.
- Veil `RenderTypeWrapper` and `LayeredRenderType` paths: verify all wrapped layers render and restore state.
- Rebuild queue modes: nearby/immediate/deferred section rebuilds must not be delayed or starved by RenderCore.
- Render scale at 100%, 75%, 50%, and 35%: verify Sable geometry shares the same world target and upscale boundary as ordinary terrain.
- Resource reload, shader-pack reload, dimension change, world unload and shutdown: no stale shader, GL target, callback or section data.
- Verify the Sable Sodium mixin path is selected when Sodium is present; verify the Vanilla path remains unaffected when Sodium is absent.

## Sources inspected

- Sable release branch `mc1.21.1-2.0.7-neoforge`: https://github.com/ryanhcode/sable/tree/mc1.21.1-2.0.7-neoforge
- `gradle.properties`: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.7-neoforge/gradle.properties
- `AbstractSableMixinPlugin.java`: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.7-neoforge/common/src/main/java/dev/ryanhcode/sable/mixin/AbstractSableMixinPlugin.java
- `SodiumWorldRendererMixin.java`: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.7-neoforge/common/src/main/java/dev/ryanhcode/sable/mixin/sublevel_render/impl/sodium/SodiumWorldRendererMixin.java
- `LevelRendererMixin.java`: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.7-neoforge/common/src/main/java/dev/ryanhcode/sable/mixin/sublevel_render/impl/sodium/LevelRendererMixin.java
- Sable 2.0.7 release notes: https://modrinth.com/mod/sable/version/vmXpTRHT
