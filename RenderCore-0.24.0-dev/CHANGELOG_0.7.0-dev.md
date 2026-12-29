# RenderCore 0.7.0-dev

## GPU pass timing

- Added non-blocking OpenGL timer-query rings for each spatial upscaler draw pass and sharpening pass.
- Added pass labels for Nearest, Bicubic, Lanczos 2, Bilinear shader path, EASU, CAS and RCAS.
- Added rolling average, p95, last value and sample count.
- Added the GPU Pass Timing toggle to the Sodium Diagnostics page.
- Added five-second timing summaries to `logs/rendercore.log` and the latest completed pass to the optional overlay.
- Timer queries are never waited on: unavailable results remain queued, and full rings skip new measurements.
- If another mod is already using `GL_TIME_ELAPSED`, RenderCore skips its measurement instead of interfering.
- Toggling timing off and on clears the displayed statistics and rejects late results from the previous run.

## Notes

- This stage adds instrumentation only; no upscaler shader or render-target behavior is changed.
- Timing is GPU execution time for the fullscreen draw command, not CPU setup time, not total frame time, and not an FPS estimate.
- Full Gradle build and NVIDIA/Prism runtime validation remain outstanding.
