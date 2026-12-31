# RenderCore 0.18.3-dev — Native D3D12 swapchain clear + Present

- Extends the now-confirmed native D3D12 device/queue bootstrap with a DXGI `IDXGIFactory2::CreateSwapChainForHwnd` flip-discard swapchain.
- Creates two swapchain backbuffers and RTV descriptors, plus a direct command allocator/list and fence.
- Queries `IDXGISwapChain3` and uses `GetCurrentBackBufferIndex` rather than assuming a fixed buffer rotation.
- Retrieves the x64 CPU RTV handle through an output-memory call to avoid the known SDK struct-return ABI trap.
- Records a D3D12 transition to `RENDER_TARGET`, clears the backbuffer cyan, transitions it back to `PRESENT`, submits the command list, calls `Present(1, 0)`, and waits for a fence before reusing the single allocator.
- Uses no bgfx, Vulkan, render pass abstraction, shader, or Minecraft data in the standalone test.
- Adds explicit HRESULT logging for swapchain creation, RTV creation, command submission, Present, and fence synchronization.
- This is still a native standalone presentation test. It does not import Minecraft frames or connect the Minecraft input/UI.

Build on Windows with JDK 21:

```powershell
.\gradlew.bat build --console=plain
```

Run `run-rendercore-bootstrap.bat`. Expected log milestones include `NATIVE_D3D12_SWAPCHAIN_READY`, `NATIVE_D3D12_FIRST_PRESENT_SUCCEEDED`, and `NATIVE_D3D12_PRESENT_ALIVE`.
