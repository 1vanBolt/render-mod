# Dynamic Resolution Design

## Scope

Dynamic resolution adjusts only the world render target. GUI/HUD rendering remains at native resolution. It uses measured frame time, a rolling average, hysteresis, warm-up, and frame-count cooldown. It does not implement frame generation or native reconstruction.

## Runtime contract

- `RenderCoreConfig.renderScale` remains the persisted/manual base scale and is never changed while dynamic resolution is active.
- `DynamicResolutionController` owns the transient effective scale and deterministic state.
- `WorldRenderScaler` consumes the effective scale only at `beginWorldPass()`.
- Scale changes are quantized to 5 percentage points and clamped between a configurable minimum and the configured base scale.
- The controller is suspended/reset when RenderCore is disabled, dynamic resolution is disabled, the selected upscaler cannot reduce and upscale, the world is unloaded, a menu is open, or the client shuts down.

## Control

- Warm-up requires 30 valid samples.
- The controller uses a rolling average of the last 60 samples with EMA smoothing.
- Downscale and recovery use separate hysteresis thresholds; adjustments have a 30-sample cooldown.
- CPU-bound stalls are not identified as GPU pressure; reducing resolution may not improve them.

## Compatibility

- The primary supported path is the OpenGL world scaler.
- Dynamic resolution is limited to implemented spatial upscalers and temporal paths that already support reduced input.
- Iris readiness remains fail-closed; dynamic scale is consumed only after the Iris attachment adapter allows world scaling.
- GUI/HUD stays at native resolution. Actual Iris, DH, MakeUp, Create and HBM runtime validation remains mandatory.