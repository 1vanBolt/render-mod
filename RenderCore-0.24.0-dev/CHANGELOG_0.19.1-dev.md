# RenderCore 0.19.1-dev — capture world frames when no screen is open

## Root cause from 0.19.0 runtime behavior

The Minecraft capture hook is injected at `Window.updateDisplay` HEAD, which runs immediately before the OpenGL window buffer swap. The capture method contained an early-return condition `minecraft.screen == null`. In normal gameplay the screen is `null`, so the capture stopped as soon as the pause screen was closed. The D3D12 process correctly retained and continued presenting the last valid paused frame, which explains the frozen image.

## Changes

- Removed the `minecraft.screen == null` capture gate.
- Capture now runs for every finished frame: title/menu, loading, in-world, pause and other GUI screens.
- Kept the known-good `Window.updateDisplay` pre-swap injection point and existing shared-memory protocol unchanged.
- Capture diagnostics now report `context=world` or `context=menu-or-loading`, plus `screen=none` when gameplay has no open GUI.
- Kept the 15 FPS cap, fixed 1120x700 RGBA8 transport, CPU readback and native D3D12 upload path unchanged to isolate this exact bug.

## Test

1. Build with `\.\gradlew.bat build --console=plain`.
2. Install `rendercore-0.19.1-dev.jar` in the NPP-Dev `mods` folder.
3. Start `run-rendercore-bootstrap.bat`, wait for `NATIVE_D3D12_FRAME_BRIDGE_READY`, then launch Minecraft from Prism.
4. Check `rendercore.log` for `D3D12 frame bridge capture | context=world | screen=none`.
5. In `rendercore-bootstrap.log`, check that `NATIVE_D3D12_MINECRAFT_FRAME_RECEIVED` continues incrementing while moving in the world with the pause menu closed.

The D3D12 native path is not changed in this version. Full Gradle and Windows runtime validation remain to be performed by the user.
