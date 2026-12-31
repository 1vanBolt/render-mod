# RenderCore 0.17.9-dev

## Native Direct3D backend selection diagnostic

- Kept the explicit Direct3D 12 request as the primary native-window probe.
- Added a one-time, explicit Direct3D 11 control attempt only if bgfx initializes another renderer instead of the requested D3D12 backend.
- Added readback logging for `BGFXInit.type()` and the unsigned PCI vendor ID immediately before `bgfx_init`, so the Java binding values can be verified independently of the selected renderer.
- Logged requested and actual renderer IDs for both attempts.
- Any Vulkan fallback is shut down and rejected; it is never labelled as Direct3D success.
- The Minecraft OpenGL renderer, temporal paths and existing gameplay/mod integrations are unchanged.

## Verification status

- Static source review completed.
- The LWJGL bgfx 3.3.3 generated API was checked against its upstream 3.3.3 sources.
- Full Gradle build and runtime testing have not been performed in this environment.
