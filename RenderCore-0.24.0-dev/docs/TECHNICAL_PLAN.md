# RenderCore technical plan (OpenGL baseline)

## Current target

Minecraft 1.21.1 / NeoForge 21.1.265 / Java 21 / Sodium 0.8.15. The active runtime is the normal Minecraft OpenGL window and render thread.

## Current architecture

```text
Minecraft + NeoForge + Sodium + mods
        |
        v
Vanilla Minecraft OpenGL context / render thread
        |
        v
RenderCore world target scaling and optional spatial upscale/sharpen
        |
        v
Vanilla framebuffer + GUI/HUD + window swap
```

No final-frame capture, pixel readback, IPC transport, second process or second renderer window exists in this branch.

## Immediate engineering priorities

- Stabilize the baseline spatial path and verify world target dimensions, hand rendering, entity/block-entity rendering, outlines and HUD/GUI preservation.
- Resolve the known temporal fullscreen composite GL error before advertising temporal reconstruction as stable.
- Keep telemetry for frame time percentiles, GPU pass time and scaler overhead.
- Preserve mod compatibility; do not remove functioning mods as a shortcut.

## Future research is deferred

GPU interop, external frame presentation and native D3D12 renderer work are intentionally out of this build. They require a separate experimental branch and must not regress the stable OpenGL build.
