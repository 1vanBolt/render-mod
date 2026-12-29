# Dynamic Resolution

## Added
- Frame-time-driven transient world resolution control with warm-up, hysteresis and cooldown.
- Persistent target FPS and minimum world render-scale settings.
- Sodium settings integration and English/Russian localization.
- Low-overhead effective-scale and controller-state diagnostics.
- Dependency-free smoke tests for deterministic controller behavior.

## Safety
- The configured `renderScale` remains the base/max value and is never mutated by dynamic adjustments.
- GUI/HUD rendering remains at native resolution.
- Dynamic resolution suspends for disabled RenderCore, unloaded worlds, open menus, unsupported upscaler paths and shutdown.
- Scale changes are 5 percentage-point steps and never exceed the configured base or fall below the minimum.
- No frame-generation, native DX12, Vulkan or APIRender dependency was introduced.

## Validation
- Controller smoke test passed under Java 21.
- Full Gradle/CI validation pending because this environment could not resolve the NeoForge Gradle plugin repository.
- In-game validation is still required for real frame pacing, target FPS response and world/render-target compatibility.
