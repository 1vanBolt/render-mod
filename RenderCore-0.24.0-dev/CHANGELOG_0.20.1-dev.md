# RenderCore 0.20.1-dev — CPU publisher worker

## Goal

Use the 0.20.0 test results to remove resampling and shared-mapping publication from Minecraft's render thread while preserving the verified D3D12 consumer and protocol-v2 shared frame format.

## Changes

- Added a dedicated daemon `RenderCore-Frame-Publisher` worker.
- Added a three-slot CPU staging ring. Completed PBO data is mapped/copied on the GL render thread into a free staging slot; CPU resampling and mapped-file publication run on the worker.
- Added a capacity-one latest-frame-wins queue. If conversion falls behind, an older queued frame is discarded rather than increasing latency.
- Retained the existing GLsync zero-timeout polling and synchronous readback fallback. The fallback now also hands CPU conversion/publication to the worker.
- Kept the shared-memory protocol at v2 and left the standalone D3D12 upload, CopyTextureRegion and Present path unchanged.
- Corrected telemetry terminology: `avgFenceAgeMs` measures submission-to-observed-fence-signal age; it is not CPU blocking time. `avgPboMapCopyMs` measures the render-thread map/copy operation, while `avgCpuResamplePublishMs` measures worker-side conversion and file publication.
- Added CPU queue/staging drops and worker failure counters.

## Interpretation of the 0.20.0 user test

- The PBO ring did not report busy drops or not-ready polls, so there was no evidence that the three-slot GPU readback ring was saturating.
- `avgMapCopyMs` was below 1 ms in the world samples. The 2–4 ms resample/publish stage was the clearest CPU portion that could be moved away from the render thread.
- The former `avgReadbackWaitMs` label was misleading: the implementation measured `now - queuedNanos`, i.e. fence age/latency, while `glClientWaitSync` used timeout zero. It did not represent time blocked waiting on the CPU.
- Published FPS was below the 30 FPS cap and tracked Minecraft's frame production and long render stalls. The cap is an upper bound, not a guarantee.

## Not changed

- The native D3D12 device, queue, swapchain, upload heap, row-pitch handling, and consumer present loop.
- OpenGL world scaling/upscaling and temporal reconstruction.
- Mouse/keyboard input. Input routing remains the next separate integration milestone after frame transport is revalidated.

## Build and test

Build on Windows with JDK 21: `.\gradlew.bat build --console=plain`. Install only `build/libs/rendercore-0.20.1-dev.jar` in NPP-Dev, start the standalone bootstrap, then launch Minecraft. Verify `D3D12 CPU publish worker started`, `D3D12 frame bridge capture published`, and `D3D12 capture telemetry` in `rendercore.log`, plus `NATIVE_D3D12_MINECRAFT_FRAME_RECEIVED` in the bootstrap log.

The modified Java capture class was syntax-compiled with JDK 21 against API-shaped Minecraft/LWJGL stubs. Full Gradle build and Windows runtime validation have not been performed in the authoring environment.
