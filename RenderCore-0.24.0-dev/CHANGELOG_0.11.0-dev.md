# RenderCore 0.11.0-dev

## Temporal stability and diagnostics

- Added an optional Temporal Stability Guard for the camera-only temporal resolve.
- The guard lowers history contribution for large screen-space reprojection motion (8–64 output pixels) and strong local luminance disagreement (0.08–0.35 luma), while retaining the existing depth rejection and 3x3 history clamp.
- Added a Sodium toggle for the guard; enabled by default. Turn it off only for A/B comparison.
- Added guard state to temporal pipeline signatures, activation logs and the HUD diagnostics line.
- Added per-frame `now` FPS plus a recent-60-frame average/P95 beside the existing 1200-frame rolling average/P95/P99. Logs now include the rolling window duration, making shader toggles and old hitch samples easier to distinguish.

## Dedicated log policy

- `logs/rendercore.log` is truncated at each RenderCore startup. It now contains exactly the current RenderCore session instead of accumulating multiple launches.
- Removed size-based rotation and deletes the legacy `rendercore.log.1` at startup.

## Analysis of the supplied 0.10.0 log

- At 1440x810 temporal reconstruction, `TemporalResolve` measured about 0.21–0.27 ms on the user's GTX 1650.
- `HistoryCopy` reported about 0.000–0.001 ms; this is unusually low for a color+depth blit and should be treated as an approximate/possibly driver-dependent measurement, not proof that the copy is free.
- The rising 1200-sample average (roughly 24 to 91 FPS) is consistent with older slow frames and long hitches gradually leaving the rolling window. It does not show that temporal resolve itself increased FPS.
- The log shows `captures` progressing with `failures=0`, previous color/depth available, and temporal resolve active. Object motion vectors, projection jitter, reactive mask and frame-presentation hooks remain absent.
- The frame-rate falloff near the earlier FSR1+CAS period may be related to shaderpack state, as the user noted; the supplied log does not record Iris/MakeUp status, so no causal attribution is made.

## Verification performed in the development container

- Temporal GLSL 330 compile/link on Mesa OpenGL: PASS.
- FrameLedger rolling/recent/current statistics smoke test: PASS.
- Dedicated log truncate policy smoke test: PASS.
- Config/Sodium UI and changed temporal/render-scaler Java sources: targeted compilation against local API stubs (to be recorded after final pass).
- RU/EN language JSON and ZIP integrity: pending final packaging pass.
- Full Gradle build and live Minecraft/NVIDIA runtime: NOT RUN.

## Known limitations

- This is still RenderCore camera-only temporal reconstruction, not FSR 2/3.
- No true per-object motion vectors; movers, particles, animated blocks, Create/Aeronautics contraptions and shaderpack effects may ghost.
- No projection jitter, reactive mask, transparency handling or frame generation.
