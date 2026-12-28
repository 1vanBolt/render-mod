# RenderCore 0.20.0-dev — asynchronous PBO frame capture

## Goal

Reduce the render-thread stall caused by the 0.19.1 proof bridge's direct `glReadPixels` into a CPU ByteBuffer, without changing the already user-verified native D3D12 consumer path.

## Changes

- Replaced normal synchronous OpenGL readback with a three-slot `GL_PIXEL_PACK_BUFFER` ring.
- Each scheduled read uses `glReadPixels(..., 0L)` into a free PBO followed by `glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0)`.
- Subsequent frames poll every pending fence with `glClientWaitSync(..., timeout=0)`. No normal-path wait is requested.
- Only signalled PBOs are mapped with `glMapBufferRange`; the newest ready frame wins and older completed frames are discarded rather than increasing latency.
- Retained a synchronous readback fallback if PBO initialization, fence polling or mapping fails. The fallback is explicitly logged and runs only after the asynchronous path is disabled.
- Increased the capture cap from 15 to 30 FPS for the first asynchronous test. This is a cap, not a promise of 30 FPS; actual published FPS is measured.
- Precomputed nearest-resample X/Y maps when source size changes, avoiding per-pixel integer division on every published frame.
- Added five-second telemetry for scheduled/published frames, actual published FPS, busy-slot drops, not-ready polls, stale-frame drops, average fence age, map/copy time and CPU resample/publish time.
- Changed the frame bridge to protocol v2 and `RenderCore-framebuffer-v2.bin`. Header offset 32 now contains a wall-clock capture timestamp in epoch milliseconds, so the standalone process can report source-frame age.
- Updated the D3D12 bootstrap to validate protocol v2, count sequence gaps, and emit periodic transport/latency telemetry.
- Left the native D3D12 device, queue, swapchain, upload heap, CopyTextureRegion and Present implementation unchanged.

## Important limitations

- PBOs make the GPU-to-CPU readback asynchronous; they do not make the entire bridge GPU-to-GPU. Mapping/copying the ready PBO, CPU resampling, memory-mapped IPC and D3D12 upload remain CPU work.
- The bridge remains capped at 30 capture submissions per second for this milestone. Do not compare this cap with Minecraft's real render FPS.
- The original Minecraft OpenGL window remains the game window. Mouse/keyboard input routing is not included in 0.20.0; it is the next integration phase after capture stability is verified.
- PBO polling is performed from the existing `Window.updateDisplay` hook with the Minecraft OpenGL context current. Pixel-pack state and read-framebuffer state are restored after every read/map operation.

## Build and test

1. Build on Windows with JDK 21: `./gradlew.bat build --console=plain`.
2. Install only `build/libs/rendercore-0.20.0-dev.jar` in the NPP-Dev `mods` folder.
3. Run `run-rendercore-bootstrap.bat` from the project root and wait for `NATIVE_D3D12_FRAME_BRIDGE_READY` with `protocol=v2`.
4. Launch NPP-Dev through Prism. Check `logs/rendercore.log` for `PBO ring created`, `path=PBO-async`, and `D3D12 capture telemetry`.
5. Check `rendercore-bootstrap.log` for `NATIVE_D3D12_MINECRAFT_FRAME_RECEIVED` and `NATIVE_D3D12_FRAME_TRANSPORT_STATS`.
6. Compare Minecraft render-thread frametime and D3D12 output smoothness against 0.19.1. If PBO errors occur, confirm that the explicit synchronous fallback still keeps the output alive.

Full Gradle build, Minecraft runtime, NVIDIA driver behavior and performance improvement have not been verified in the authoring environment.
