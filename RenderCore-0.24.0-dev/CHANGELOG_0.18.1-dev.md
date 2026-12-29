# RenderCore 0.18.1-dev — native D3D12 bootstrap

- Replaced the standalone bgfx backend-selection probe with a direct Windows DXGI + Direct3D 12 COM preflight through JNA 5.14.0.
- Removed bgfx from the standalone bootstrap runtime classpath. The mod distribution still retains bgfx for the existing in-game experimental code; its probe remains disabled by default.
- Creates `IDXGIFactory1`, enumerates adapter descriptions, selects NVIDIA vendor `0x10DE`, creates `ID3D12Device` at feature level 11_0, then creates a DIRECT `ID3D12CommandQueue`.
- Logs each adapter, HRESULT, and COM object creation stage. Releases all acquired COM references during shutdown.
- The bootstrap window title shows `DEVICE + QUEUE READY` after successful initialization. It does not yet have a DXGI swapchain or present frames; a white client area is expected at this milestone and must not be interpreted as a D3D12 render failure.
- Keeps the process independent of Minecraft/NeoForge, allowing the user to start it before Prism. No Minecraft frame sharing or input transport is implemented yet.

## Verification status

Static source review completed. Full Gradle compilation and native Windows runtime were not available in the authoring environment. The user's Windows build must resolve JNA 5.14.0 from Maven Central and confirm the exact native HRESULTs.
