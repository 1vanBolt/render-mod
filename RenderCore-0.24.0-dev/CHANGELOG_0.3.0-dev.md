# RenderCore 0.3.0-dev

## Added
- Connected FrameLedger to NeoForge frame-start events.
- Measures intervals between `RenderFrameEvent.Pre` frame starts, including render work and the present/wait interval in the client loop.
- Added p95, p99, max interval, current FPS and average FPS statistics.
- Added optional in-game telemetry overlay.
- Added five-second Frame Ledger log output.
- Added deterministic smoke test for timing statistics and invalid/suspend-gap sample handling.

## Not yet implemented
- No render-target downscaling or spatial upscaler is active.
- No FSR/XeSS/DLSS/MEASU backend is connected.
- No generated frames are presented.
- No Iris shadow-map hook is connected.
- Frame timing is end-to-end frame-loop interval, not GPU busy time.
