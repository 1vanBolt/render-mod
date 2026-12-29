# RenderCore 0.22.0-dev

## Added

- Input protocol v2 with keyboard key/action/modifier events and Unicode code-point events.
- Native GLFW keyboard and character callbacks in the standalone D3D12 window.
- Vanilla `KeyboardHandler.keyPress` / `charTyped` dispatch on the Minecraft client thread for regular key mappings, mod hotkeys and text widgets.
- In-world cursor capture with GLFW raw mouse motion when supported; relative deltas are fed into vanilla `MouseHandler.onMove` so Minecraft applies its usual sensitivity and smooth-camera logic.
- Focus mirroring for the inactive original Minecraft HWND, with restoration of actual window focus and synthesized release of held keys/buttons on focus loss, overflow or disconnect.
- Initial focus state seeding from `glfwGetWindowAttrib(GLFW_FOCUSED)` so the D3D12 window accepts input immediately if it was already focused when callbacks were installed.
- Branded graphite/amber D3D12 startup screen with progress percentage, stage text, status checklist and animated waiting indicator. The first live Minecraft frame replaces the waiting screen.

## Improved

- Raw mouse motion is disabled before restoring a visible cursor and enabled only after GLFW cursor-disabled mode is active.
- The previous cyan clear is removed from the current D3D12 waiting path.
- The existing 0.21.1 pause-on-lost-focus suppression is retained without modifying `pauseOnLostFocus`.

## Not yet verified

- JEI key bindings/search, FancyMenu input, world relative camera movement and actual D3D12 runtime need testing on Windows/Java 21.
- Full Gradle build, runtime Mixin application, GPU-to-GPU frame transfer and a standalone Minecraft D3D12 renderer are not included in this milestone.
