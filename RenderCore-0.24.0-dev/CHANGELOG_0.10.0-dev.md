# RenderCore 0.10.0-dev

## Experimental temporal camera reconstruction

- Added a first visible temporal resolve for static world geometry.
- Reprojects previous-frame color into the current camera view using current inverse view-projection and previous view-projection matrices.
- Compares reprojected expected depth against previous-frame depth and rejects mismatched history (disocclusion rejection).
- Clamps history against a 3x3 current-frame color neighborhood to reduce temporal overshoot/ghosting.
- Uses GPU-only ping-pong FBOs storing paired world color and depth; no CPU pixel readback.
- Added `TemporalResolve` GPU timer pass alongside `HistoryCopy`.
- Added live fallback status (`active`, `warming`, `reset`, `matrix mismatch`, `failed`/`fallback`) to the temporal overlay and one-shot detailed fallback log messages.
- GPU timer pipeline signature now identifies temporal camera reprojection and its current dimensions/history weight/depth threshold.
- Default history blend reduced to 50% to make initial ghosting less aggressive.
- Added fail-closed validation for conventional OpenGL depth matrices; reversed-Z and singular matrices are rejected.
- Updated metadata/docs to clearly distinguish this experimental algorithm from AMD FSR 2/3.

## Known limitations

- Camera-only motion compensation. No object motion vectors, projection jitter, reactive mask or transparency handling.
- Moving objects/particles/animated geometry may ghost or smear.
- No frame generation or vendor FSR/DLSS/XeSS SDK integration.
- Actual driver framebuffer depth blit and visual behavior must be validated in Minecraft with the user's OpenGL 3.3 NVIDIA GTX 1650.

## Verification performed in the development container

- Targeted Java compile against local Minecraft/NeoForge/LWJGL API stubs: PASS.
- Temporal matrix smoke test: PASS.
- Sodium settings Java compile against the available API stubs: PASS.
- GLSL 3.3 compile/link on Mesa OpenGL 4.5: PASS.
- RU/EN language JSON: PASS.
- Full Gradle build and live Minecraft/NVIDIA runtime: NOT RUN.
