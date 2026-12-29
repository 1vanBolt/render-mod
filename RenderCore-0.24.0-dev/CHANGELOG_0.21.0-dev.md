# RenderCore 0.21.0-dev — mouse UI input bridge

## Frame transport baseline

- Carries forward 0.20.1: asynchronous three-slot OpenGL PBO readback, a three-slot CPU staging ring, and a dedicated latest-frame-wins CPU publisher worker.
- The frame IPC protocol remains v2. The native D3D12 device, swapchain, upload buffer, CopyTextureRegion and Present loop are unchanged.

## Mouse input

- Adds a shared protocol class compiled into both the Minecraft mod and standalone bootstrap. The reverse-direction `RenderCore-input-v1.bin` mapping is a bounded 512-event single-producer/single-consumer ring.
- The standalone GLFW window publishes focus, cursor movement, mouse button and wheel events. Consecutive cursor-move events are coalesced to the newest position on the Minecraft thread; clicks, wheel and focus events remain ordered. Mouse-move events are dropped first on queue pressure; lost button/focus transitions raise an overflow flag so the client releases every held button and resynchronizes instead of leaving input stuck.
- The Minecraft process consumes events at the start of `RenderFrameEvent.Pre` on the client/render thread. Button and wheel events invoke the original private vanilla `MouseHandler.onPress` and `onScroll` callbacks through Mixin Invokers, passing Minecraft's own window handle. Cursor-position state is also updated through `MouseHandler.onMove`; hover/drag is then dispatched to the active `Screen` directly with GUI-scaled coordinates because the original Minecraft HWND is unfocused while the D3D12 window owns focus.
- Coordinates from the fixed 1120x700 D3D12 window are scaled to the original Minecraft window's logical screen dimensions (not framebuffer pixels), preserving GUI scaling and high-DPI behavior.
- UI mode forwards cursor hover/movement, drag, clicks/releases and wheel. In-world pointer mode forwards buttons and wheel only. Relative camera movement is deliberately ignored in this milestone; it will be added after the UI test matrix passes.
- On D3D12 focus loss, input overflow, bridge shutdown or mode changes, held mouse buttons are released through vanilla handlers.
- No Windows `SendInput` is used. Keyboard input is not yet forwarded.

## Known limitations

- Original Minecraft OpenGL window stays visible and remains a compatibility/fallback surface. Do not hide it yet.
- D3D12-window mouse support covers GUI pointer movement, clicks and scroll; in-world clicks/wheel are experimental, and camera look is not yet routed.
- Keyboard, text/IME, drag-and-drop, fullscreen, resizing and full window ownership are not implemented.
- This is still a CPU-mediated frame bridge, not shared GPU texture transport.

## Test

1. Build on Windows with JDK 21: `./gradlew.bat build --console=plain`.
2. Install only `build/libs/rendercore-0.21.0-dev.jar` in NPP-Dev.
3. Start `run-rendercore-bootstrap.bat` first, wait for both frame and mouse bridge READY markers, then start Minecraft.
4. Test FancyMenu hover/buttons, main-menu navigation, options, world selection, JEI tabs/search/scrolling, inventory slots and dragging, plus mod widgets. In a world, test click and wheel only; do not expect camera movement yet.
5. Test Alt+Tab/focus loss while holding a mouse button; no button should remain stuck.

## Log markers

- Bootstrap: `NATIVE_D3D12_MOUSE_INPUT_BRIDGE_READY`, `D3D12 mouse input mode`, `D3D12 mouse input queue stats`.
- Minecraft: `D3D12 mouse input mapping opened`, `D3D12 mouse routing mode`, `D3D12 mouse input stats`.
- Frame performance: compare `FrameLedger` and `D3D12 capture telemetry` with 0.20.0/0.20.1.

Full Windows Gradle build and in-game validation are not performed in the authoring environment; user runtime testing is required.
