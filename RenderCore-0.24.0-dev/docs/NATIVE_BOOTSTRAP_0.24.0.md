# Native bootstrap — 0.24.0-dev

## Startup order
1. NeoForge loads the `rendercore.mixins.json` config.
2. Mixin invokes `RenderCoreMixinPlugin.onLoad()`.
3. `NativeRendererBootstrap` reads only the native keys from `config/rendercore.properties` (no Minecraft, NeoForge or LWJGL classes are referenced by the resolver).
4. If disabled or OpenGL is selected, no LWJGL properties are touched.
5. If enabled, the bootstrap validates Windows x64 and resolves the requested DLL from `nativeLibraryPath`, `rendercore/natives/<backend DLL>`, or an optional bundled resource.
6. It validates the PE `MZ` signature, computes SHA-256, sets `org.lwjgl.opengl.libname`, and attempts to set `Configuration.OPENGL_LIBRARY_NAME` reflectively.
7. Normal Minecraft/LWJGL initialization follows.

## Config
```properties
nativeRendererEnabled=false
nativeRendererBackend=opengl # opengl | dx12 | vulkan | dx11
nativeLibraryPath=           # optional absolute path or path relative to game directory
```

For local experiments, place the unmodified compatible library in `rendercore/natives/` and select the backend. No DLL is included in this milestone. The expected files are `dx12gl.dll`, `dx12gl_vk.dll`, and `dx12gl_dx11.dll`.

## State properties
- `rendercore.native.state`: `DISABLED`, `PREPARING`, `PREPARED`, `PRESET_EXTERNAL`, `FALLBACK_OPENGL`, or `FAILED`.
- `rendercore.native.backend`: selected backend ID.
- `rendercore.native.detail`: human-readable status/reason.
- `rendercore.native.library`: resolved absolute library path.

`PREPARED` is deliberately not called `READY`: the JVM/LWJGL native load and actual GPU rendering have not yet been proven.

## Important constraints
- Bootstrap is one-shot and must execute before the first LWJGL OpenGL provider/context initialization.
- If another component already supplied `org.lwjgl.opengl.libname`, RenderCore preserves it and reports `PRESET_EXTERNAL`.
- Fallback only applies before LWJGL has loaded its provider. There is no unsafe runtime switch after context creation.
- This milestone does not invoke APIRender's optional `Dx12Boot.earlyInit()` JNI symbol. That symbol is class-name-bound to `dev.dx12gl.Dx12Boot`; calling it from a renamed RenderCore class would fail.
- This milestone does not integrate APIRender's world begin/end JNI hooks. That requires an ABI wrapper and a tested render lifecycle.
