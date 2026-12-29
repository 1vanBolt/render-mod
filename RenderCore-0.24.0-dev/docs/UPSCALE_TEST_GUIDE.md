# RenderCore 0.7.0-dev — spatial reconstruction, sharpening and GPU timing A/B

Use a duplicate Prism instance and keep the known-working 0.6.0 JAR for rollback.

## Controlled baseline

- Render Scale: 75% (repeat at 50% only after choosing a good 75% method).
- Keep the same world, camera, shader settings, anti-aliasing, weather, and time of day.
- Stand still and wait 15 seconds after each change before recording a further 30-second sample.
- Do not compare the first few seconds after switching filters; shader compilation and cache warm-up contaminate those readings.

## Reconstruction A/B

1. Bilinear + Sharpening Off.
2. Bicubic + Sharpening Off.
3. Lanczos 2 + Sharpening Off.
4. FSR 1 + Sharpening Off.
5. Nearest is only a pixelated diagnostic baseline.

## Sharpening A/B

For the two best reconstruction modes, compare: `Off`, `CAS adaptive`, and `FSR1 RCAS` at 25%, 50%, and 75% strength. RCAS Denoise only affects RCAS; try 0%, 50%, and 100%.

Suggested first settings on a GTX 1650:

- Render Scale: 75%
- Upscaler: FSR 1 or Bicubic
- Sharpening method: CAS adaptive (for filter comparison)
- Sharpness: 35%
- RCAS Denoise: 100% (only for RCAS tests)

Watch leaves, fences, wires, distant foliage, and text for halos, shimmer, ringing, or oversharpened noise. If shader AA is disabled, sharpeners may make jagged edges more obvious.

## GPU-pass timing (0.7.0-dev)

1. In Sodium Video Settings → RenderCore → Diagnostics, enable **GPU Pass Timing**.
2. Keep the same Render Scale and camera. Test each upscaler separately and let the scene settle after each switch.
3. The dedicated log writes a `GpuPassTiming` summary every five seconds. Each pass reports average milliseconds, p95 and sample count.
4. Disable GPU Pass Timing, then enable it again before a separate run. This starts a fresh statistics epoch; late queries from the previous run are discarded.
5. Compare Bicubic against Lanczos 2 and FSR 1 by the corresponding pass timings. For FSR 1, evaluate EASU and RCAS separately; for CAS, inspect its separate pass cost.

GPU queries wrap only the fullscreen `glDrawArrays` call. They do not measure CPU-side setup, world rendering, HUD composition, or total frame time. RenderCore never waits for a query result; if a ring is full or another mod is already using `GL_TIME_ELAPSED`, that sample is skipped. Use FrameLedger alongside GPU timings to distinguish GPU cost from overall frame pacing.

## Expected log

Examples:

- `Spatial upscaler active | mode=FSR1_SPATIAL | sharpening=FSR1_RCAS | EASU=true | RCAS=true | CAS=false ...`
- `Spatial upscaler active | mode=BICUBIC_SPATIAL | sharpening=CAS_ADAPTIVE | EASU=false | RCAS=false | CAS=true ...`
- `GpuPassTiming | Bicubic avg=0.XXXms p95=0.XXXms n=NN | pipeline=BICUBIC_SPATIAL+SHARP_OFF@...`
