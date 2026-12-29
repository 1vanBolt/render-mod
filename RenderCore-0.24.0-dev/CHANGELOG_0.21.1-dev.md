# RenderCore 0.21.1-dev — external-window focus and pause handling

## Fix

- Fixes Minecraft automatically opening the pause menu whenever the original OpenGL window loses focus while the user is interacting with the standalone D3D12 window.
- Redirects only GameRenderer's automatic `Minecraft.pauseGame(false)` call. The redirect suppresses that call only when the input bridge reports that the native D3D12 producer is alive and its window currently owns focus.
- Manual pause actions and the user's `pauseOnLostFocus` option are not modified. When the D3D12 window loses focus or the bootstrap exits normally, vanilla pause-on-lost-focus behavior is restored.
- Adds a one-time diagnostic marker: `D3D12 window owns foreground focus; vanilla pause-on-lost-focus is suppressed.`

## Unchanged

- The 0.21.0 asynchronous PBO readback, CPU publisher worker, frame IPC v2, D3D12 upload/present path and mouse IPC v1 remain unchanged.
- Mouse movement, GUI hover/drag, clicks and wheel routing remain as in 0.21.0. Keyboard and relative camera movement are still future work.

## Test

1. Build on Windows with JDK 21: `.\gradlew.bat build --console=plain`.
2. Install only `build/libs/rendercore-0.21.1-dev.jar` and start the matching standalone bootstrap.
3. Click the D3D12 window so it owns focus, then enter a singleplayer world. The world must keep running and no pause screen should open.
4. Press Esc through the currently available Minecraft input path to verify manual pause remains functional.
5. Click another application so the D3D12 window loses focus. If `pauseOnLostFocus` is enabled, vanilla auto-pause should resume.
6. Check `rendercore.log` for the one-time focus suppression marker.

Full Gradle build and Windows runtime validation have not been performed in the authoring environment.
