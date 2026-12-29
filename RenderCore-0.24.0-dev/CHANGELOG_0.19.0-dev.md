# RenderCore 0.19.0-dev — first Minecraft main-menu frame bridge

- Added `WindowMixin` capture immediately before Minecraft's OpenGL window swap.
- Added a capped (~15 FPS) RGBA8 main-menu capture path, vertical flip and CPU resize to 1120x700.
- Added a shared memory-mapped file protocol with an odd/even sequence counter to transfer the completed frame between the Minecraft JVM and standalone native D3D12 process.
- Added a D3D12 upload-heap buffer, persistent Map, 256-byte-aligned row pitch and `CopyTextureRegion` copy into the swapchain backbuffer.
- Retained cyan clear until the first Minecraft frame is received.
- This is a diagnostic CPU-mediated proof, not the final performance transport.

## Verification status

The D3D12 device/swapchain/Present path was previously verified by the user on a GTX 1650 in 0.18.3. The 0.19.0 cross-process frame transfer is not yet verified on Windows. The authoring environment cannot execute Windows native D3D12, and Gradle wrapper shell scripts are not included in the source package; the user must run `\.\gradlew.bat build --console=plain` on Windows before runtime testing.


- Hardened OpenGL readback against modded GL state: unbinds/restores pixel-pack buffers and normalizes/restores pack row/skip parameters around the capture.
- Uses a full volatile publication fence for the shared-file seqlock writer marker.
