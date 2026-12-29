# RenderCore 0.17.1-dev

## Vulkan geometry probe: first-frame presentation fix

- Replaced the zero-nanosecond `vkAcquireNextImageKHR` timeout with a bounded 5 ms wait. A zero timeout is strictly non-blocking and can return `VK_NOT_READY` when no swapchain image is immediately available; the previous code silently skipped recording submission/presentation in that case.
- Added first-acquire, first-submit, and first-present log markers.
- Added periodic presentation heartbeat counters and low-frequency acquire/fence skip diagnostics.
- Kept the wait bounded so a minimized or occluded test window cannot block the Minecraft client thread indefinitely.
- Confirmed in the preceding user log that Vulkan selected `NVIDIA GeForce GTX 1650`; Intel UHD 630 was enumerated but not selected.
- Existing OpenGL world rendering remains active; Minecraft geometry is not transferred yet.

## Expected runtime markers

- `Vulkan first swapchain image acquired`
- `Vulkan first indexed geometry draw submitted`
- `Vulkan first frame presented successfully`

If the window stays white, the presence/absence of these markers identifies whether the issue is image acquisition, queue submission, or post-present rendering.
