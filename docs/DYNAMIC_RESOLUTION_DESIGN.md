# Dynamic Resolution Design

## Scope

Dynamic resolution adjusts only the world render target. GUI/HUD rendering remains at native resolution. The implementation uses measured frame time, a rolling average, hysteresis, warm-up, and frame-count cooldown. It does not implement frame generation or native reconstruction.

## Runtime contract

- `RenderCoreConfig.renderScale` remains the persisted/manual base scale and is never changed while dynamic resolution is active.
- A small `DynamicResolutionController` owns the transient effective scale and deterministic state.
- `WorldRenderScaler` consumes the effective scale at `beginWorldPass()` only.
- Scale changes are quantized to 5 percentage points and clamped between a configurable minimum (25-100%) and the configured base scale (25-100%).
- The controller is suspended/reset when RenderCore is disabled, dynamic resolution is disabled, the selected upscaler cannot reduce and upscale, the world is unloaded, or the client shuts down.

## Control

- Warm-up requires 30 valid samples.
- Each frame is represented by nanosecond frame time. The controller uses a rolling average of the last 60 samples with an EMA fallback only for testable decisions.
- Downscale threshold has a sustained overload margin; recovery requires frame time below the target headroom margin.
- Downscale/upscale are separated and cooldown is 30 sampled frames. This conservative hysteresis avoids spikes and oscillation.
- CPU-bound frames are not diagnosed as GPU pressure and dynamic resolution is capped by the configured minimum; continued pressure remains visible in diagnostics.

## Capability and safe integration

- The primary supported path is the existing OpenGL world scaler.
- Dynamic resolution may activate for implemented spatial upscalers and native/temporal paths that already prove reduced-input support. Unsupported/native-only or frame-generation-only paths fail closed.
- The effective scale is read only at a world-pass frame boundary. `WorldRenderScaler` retains its existing allocation lifecycle and does not resize if dimensions or scale are unchanged.

## Settings and diagnostics

- Sodium exposes enable/disable, target FPS, and minimum scale. The base `renderScale` remains the maximum.
- Persistence writes only through settings handlers, not controller frame updates.
- Diagnostics expose effective scale and controller state through the log/telemetry path without an enabled-by-default overlay.
