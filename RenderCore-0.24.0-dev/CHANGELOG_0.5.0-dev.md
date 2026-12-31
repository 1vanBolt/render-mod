# RenderCore 0.5.0-dev

## Live feature: reduced-resolution world rendering

- Added a scoped main-render-target swap around `GameRenderer.renderLevel` for Minecraft 1.21.1 / NeoForge 21.1.265.
- The world is rendered into a `MainTarget` sized by `renderScale`; the target is linearly sampled back into Minecraft's native main target.
- Minecraft's native target is restored before regular GUI/HUD rendering. First-person hand rendering remains inside the world pass.
- Main-target stencil capability is mirrored to the reduced target when needed. The LevelRenderer entity-outline target is resized to match the reduced target dimensions and restored to native dimensions when scaling is disabled or fails.
- Added failure-closed behavior: render-target allocation or composite errors restore the original target and disable scaling for the session. Set Render Scale to 100% or Upscaler to Native to re-arm after a transient failure.
- Added conflict detection for other resolution-scaling mods.
- Added `BILINEAR_SPATIAL` as the first explicitly available upscaler mode. AUTO currently resolves to built-in bilinear. FSR/XeSS/DLSS/temporal selections still fall back to bilinear and are logged as not connected.
- Sharpness, dynamic resolution and the Preserve HUD preference are marked unavailable in this build; GUI/HUD is kept at native output by the scoped world pass.
- Kept the probe and dedicated log for diagnostics. The probe automatically releases/pauses while the live scaled target is active to avoid competing for the render target.

## Known limitations

- This is a first live spatial path, not an FSR implementation. Linear scaling can look soft, particularly below 75%.
- Shaderpack auxiliary targets, Distant Horizons, Sable, Create/Aeronautics and APIRender need real in-game validation.
- No depth upsample is performed because the reduced pass is composited as a completed color image before GUI/HUD rendering. Effects that expect native-resolution main depth after the world pass may need compatibility hooks.
- Frame generation and shadow-map scheduling remain inactive.
