# Iris 1.8.14-beta.1 render-target identity gate

Status: compatibility risk audit for the RenderCore world-target swap. No runtime patch is proposed by this document.

## Why this is a gate

RenderCore's current `WorldRenderScaler.beginWorldPass()` replaces Minecraft's main render-target reference with a separate scaled `MainTarget`. At the end of `GameRenderer.renderLevel`, it restores the native target and composites the scaled world image into it.

This is a target-identity transition, not merely a resize of one target.

Iris 1.8.14-beta.1 has public reports of render corruption around changing render/window scale:
- Iris issue #3214 reports transparent world geometry and other corruption after changing fullscreen scale with Iris 1.8.14-beta.1 and Sodium 0.8.12 on NeoForge 1.21.1. The report's author says the problem persists with or without DH in the tested setup.
- A later commenter describes the likely mechanism: Iris reattaches Minecraft's depth texture only when a version counter changes; that counter can signal buffer replacement on a target but not necessarily a switch to a different target object with an equal version. A shader reload forces the counter to change and temporarily repairs the state.
- Iris issue #3448 separately reports that a render scaler with Iris + Sodium + Supplementaries can leave only the skybox visible with OpenGL errors. It has no comments or maintainer confirmation, so it is an unconfirmed report, not a proven general Iris defect.

These reports are highly relevant because RenderCore changes the main-target object identity during the world pass. They do not prove that the exact same bug occurs in RenderCore.

## Corroborating third-party source

The current RenderScale source tree contains an Iris target compatibility mixin with this logic in `MixinIrisRenderTargets`:

```java
if (currentDepthTexture != depth && cachedDepthBufferVersion == version) {
    cachedDepthBufferVersion = version ^ 1;
}
```

It runs at the head of Iris `RenderTargets.resizeIfNeeded` and invalidates the cached version when the depth texture identity changes but the version remains equal.

Important limitation: in the inspected RenderScale source, this mixin is guarded by a version condition for Iris on Minecraft 26.3+, not by the 1.21.1 target used by this project. It is evidence of a recognized identity-vs-version cache problem in a later integration, not a drop-in 1.21.1 patch and not proof of Iris 1.8.14's exact implementation.

Source:
- RenderScale `MixinIrisRenderTargets.java`: https://github.com/Zolo101/RenderScale/blob/stonecutter/src/main/java/dev/zelo/renderscale/mixin/compat/iris/MixinIrisRenderTargets.java
- RenderScale issue #59: https://github.com/Zolo101/RenderScale/issues/59

## RenderCore implications

1. Treat main-target identity as part of the Iris compatibility contract. Equal dimensions and equal buffer-version counters are not enough to prove that Iris has attached the depth texture belonging to the currently active target.
2. Before enabling scaled rendering with Iris, establish how Iris 1.8.14-beta.1 tracks Minecraft's main target and depth attachment across target swaps.
3. If Iris caches target/depth identity, implement a narrowly version-gated adapter only after inspecting the exact 1.8.14-beta.1 NeoForge bytecode/source descriptors. Do not copy the newer RenderScale mixin without verifying its target class, fields, method descriptor and cache semantics for 1.21.1.
4. Any invalidation must be bounded to an actual target identity transition and must not trigger shader reloads every frame.
5. The adapter must be fail-closed: if the exact Iris target API is absent or mismatched, disable RenderCore world scaling for that Iris session and preserve native rendering.
6. Verify shadow, hand, DH depth and final composite paths separately. A correct main-world depth attachment alone does not qualify those other passes.

## Required test matrix

- Iris 1.8.14-beta.1 + Sodium 0.8.15, scaling disabled vs 100%.
- Iris + MakeUp, RenderCore at 75%, 50%, 35%.
- Repeat with shader reload, window resize, fullscreen mode/resolution change, resource reload and dimension transition.
- Compare native and scaled depth attachment IDs and the active main-target object identity at each Iris pipeline resize/rebind point.
- Verify world geometry, translucent blocks, clouds/weather, entities, first-person hand, shadows and DH LOD depth/occlusion.
- Check OpenGL errors without consuming the shared GL error queue during ordinary operation; use a controlled diagnostic build or isolated instrumentation.

## Evidence classification

- **Confirmed source behavior:** RenderCore swaps the Minecraft main-target reference for a distinct scaled target during the world pass.
- **Reported upstream behavior:** Iris 1.8.14-beta.1 render corruption after fullscreen-scale changes (issue #3214).
- **Community-proposed mechanism:** stale depth attachment when target identity changes without a version-counter change. This is not maintainer-confirmed in the issue thread.
- **Separate unconfirmed report:** render scaler + Iris + Sodium + Supplementaries can leave only sky visible (issue #3448).
- **Not established:** whether Iris 1.8.14-beta.1's exact NeoForge implementation has the same cache behavior, and whether RenderCore currently triggers it.

## Sources

- Iris #3214: https://github.com/IrisShaders/Iris/issues/3214
- Iris #3448: https://github.com/IrisShaders/Iris/issues/3448
- RenderScale Iris target identity workaround: https://github.com/Zolo101/RenderScale/blob/stonecutter/src/main/java/dev/zelo/renderscale/mixin/compat/iris/MixinIrisRenderTargets.java

No runtime code, mixins, dependencies, configuration or installed mods were changed for this audit.
