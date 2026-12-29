# APIRender 5.1.1 -> RenderCore port map

Date: 2026-12-28  
Target: RenderCore 0.23.1-dev / Minecraft 1.21.1 / NeoForge 21.1.x

## Executive result

The uploaded `apirender-5.1.1Dev-neoforge-1.21.1-sources.zip` is a Java source package, not the complete native renderer source tree. It contains 17 Java source files, mixin metadata, language files and license notices. It does **not** contain C/C++ source, CMake/Visual Studio projects, native headers or a reproducible native build for:

- `natives/dx12gl.dll` (DX12 GL compatibility layer)
- `natives/dx12gl_vk.dll` (Vulkan GL compatibility layer)
- `natives/dx12gl_dx11.dll` (DX11 GL compatibility layer)

The archive also bundles DXC, FSR, XeSS, DLSS and related third-party binaries. Those components have separate license terms and must not be treated as APIRender-owned source.

This is enough to port and refactor the Java-side loader, JNI bridge, configuration model and Minecraft integration. It is not enough to modify the native GL-to-DX12/Vulkan implementation itself.

## Correct target architecture

RenderCore should own one renderer lifecycle and one settings model. The selected native backend supplies the OpenGL-compatible function provider that LWJGL loads; Minecraft, Sodium, Iris and other mods continue issuing their normal OpenGL calls. No captured-frame path, CPU readback, IPC, second process, second window or competing D3D12/Vulkan device is part of this design.

```text
NeoForge bootstrap / Mixin config plugin (very early)
        |
        v
RenderCore NativeRendererBootstrap
  - read renderer choice before LWJGL OpenGL is initialized
  - prepare native library files
  - set LWJGL OpenGL library override
  - load/init native library
        |
        v
LWJGL OpenGL API surface (provided by native compatibility DLL)
        |
        v
APIRender-derived native backend: DX12 first / Vulkan next / DX11 fallback only if retained
        |
        v
Minecraft + Sodium + Iris + mods render through their existing GL calls
        |
        v
Native backend owns GPU execution and presentation
```

OpenGL fallback remains available when the native backend is disabled or fails before initialization. The bootstrap must never attempt a late backend switch after LWJGL has already loaded its OpenGL function provider.

## APIRender Java source map

| APIRender source | Responsibility | RenderCore destination / action |
|---|---|---|
| `Dx12Boot` | Very-early startup, API selection, native extraction, `org.lwjgl.opengl.libname` override, `Configuration.OPENGL_LIBRARY_NAME`, native `earlyInit`, NeoForge early-window handling | Refactor into `dev.rendercore.nativebackend.NativeRendererBootstrap` and `NativeLibraryManager`. Preserve early timing; replace `dx12gl.*` properties with `rendercore.*`. Do not copy its config-file mutation blindly. |
| `Dx12Native` | JNI function lookup through LWJGL `FunctionProvider` and `JNI.invoke*`; native status/control/adapter/world functions | Refactor into `NativeRendererBridge` + typed status/control enums. Keep all JNI calls behind a capability-checked bridge. |
| `Dx12Config` | Legacy text config parser and values for API, GPU, sync/async, max-ahead, present cap, upscaler, framegen, latency, memory, shader compatibility, GL version | Migrate settings into `RenderCoreConfig`; retain aliases/migration for old `dx12gl/config.properties` only if a compatibility migration is intentionally supported. |
| `Dx12World` | World-render lifecycle, camera matrices/position/depth/FOV/tick data, optional Iris shader-pack target handling | Split into `NativeWorldRenderHooks` (native metadata only) and a separately reviewed Iris render-target adapter. Do **not** port target swapping/window dimension mutation as-is. |
| `Dx12MixinPlugin` | Calls bootstrap from mixin plugin `onLoad`; conditionally enables APIRender mixins only if boot succeeded | Port as `RenderCoreMixinPlugin`; this is the critical early-start hook. Keep bootstrap failures non-fatal and leave vanilla OpenGL available. |
| `GameRendererMixin` | Outer `renderLevel` begin/end nesting | Merge only after auditing current RenderCore `GameRendererMixin`; avoid duplicate injections and nested lifecycle conflicts. |
| `LevelRendererMixin` | Captures view/projection matrices, calls native world begin/end, restores viewport after target clear | Integrate into one RenderCore world-pass coordinator. Use stable method descriptors for 1.21.1 and defensive `require=0` only where appropriate. |
| `MinecraftMixin` | Caps Minecraft FPS according to window frame cap | Optional behavior; do not port unless RenderCore exposes a clearly named setting and tests prove it does not interfere with frame pacing. |
| `Dx12Client` / `Dx12ClientEvents` | Title-screen failure toast, video settings button, per-frame and client-tick service | Rebuild around RenderCore UI/events. Keep FancyMenu screens and input/focus untouched; no unconditional vanilla menu replacement. |
| `Dx12SettingsScreen` / `Dx12Gui` | APIRender-specific settings screen and buttons | Do not transplant as a second settings system. Map supported settings into the existing RenderCore settings UI. |
| `Dx12SodiumConfig` / `Dx12EmbeddiumPage` | Sodium/Embeddium config API entry | Reuse the integration pattern, but expose RenderCore's single settings page and avoid duplicate pages/buttons. |
| `Dx12glMod` | Mod entrypoint and optional Embeddium page registration | Merge into existing `RenderCore` entrypoint and optional Sodium API registration. |
| `Dx12TestHooks` | Developer test hooks | Inspect individually; do not ship test-only hooks in release builds. |
| `Dx12Version` | Version constant | Replace with RenderCore version metadata. |

## Critical startup behavior

APIRender's `Dx12MixinPlugin.onLoad()` invokes `Dx12Boot.run(true)` before the client mixins are applied. The bootstrap then:

1. Checks the configured renderer and early-window state.
2. Selects a bundled native DLL.
3. Extracts it to the game instance's `dx12gl/` directory.
4. Sets `org.lwjgl.opengl.libname` and LWJGL's `Configuration.OPENGL_LIBRARY_NAME`.
5. Calls `System.load()` and native `earlyInit()`.
6. Enables APIRender's client mixins only when the boot state is `ok`.

On first setup, APIRender disables NeoForge's `earlyWindowControl` in `config/fml.toml` and asks for a restart. If the user chooses OpenGL, it attempts to restore the setting. RenderCore must not silently rewrite this file without a backup, clear diagnostics and an explicit recovery path. First test whether the same requirement exists for the targeted NeoForge build and whether a cleaner supported bootstrap point is available.

**Hard constraint:** setting `org.lwjgl.opengl.libname` after LWJGL has initialized OpenGL is too late. The renderer selection and library preparation must happen before any class path initializes the OpenGL provider/context.

## Existing RenderCore overlap and required refactor

RenderCore 0.23.1 already has:

- `RenderCore` as the client-only NeoForge entrypoint;
- `RenderCoreConfig` as the single config model;
- `RendererApi` and `RendererBackendProvider` metadata;
- `RenderCoreProviderCatalog` descriptors for OpenGL and external APIRender DX12/Vulkan;
- `GameRendererMixin` and `WorldRenderScaler` for the current OpenGL render target;
- telemetry, diagnostics, temporal experiments and Sodium config integration.

The current provider model is descriptive only. `RendererApi` identifies the graphics API but does not model the distinction between (a) Minecraft's OpenGL command interface and (b) the native execution/presentation backend. The APIRender port requires that distinction.

Recommended model:

- `RenderCommandApi.OPENGL_COMPAT`: API surface Minecraft/mods call through LWJGL.
- `NativeRendererBackend.DX12 | VULKAN | DX11 | OPENGL`: implementation that receives those calls and owns GPU execution/presentation.
- `NativeRendererState`: `DISABLED`, `PREPARING`, `READY`, `FAILED`, `FALLBACK_OPENGL`.
- `NativeRendererBootstrap`: one-shot early startup only.
- `NativeRendererBridge`: guarded JNI entrypoints and native capability discovery.
- `WorldRenderCoordinator`: one owner for RenderCore and native world lifecycle hooks.

The current `WorldRenderScaler` and APIRender's `Dx12World.outerBegin()` both replace/redirect the main render target under some conditions. They must not be active independently. For the first native-backend milestone, keep RenderCore's OpenGL scaling disabled when APIRender-native scaling is active, or preferably move scaling ownership to a single coordinator after understanding the native contract.

## Port phases

### Phase A — Java-side integration (possible with this archive)

1. Add native-backend state/config enums to RenderCore without enabling them by default.
2. Implement a testable library resolver/extractor with hashes, atomic replacement and path validation.
3. Implement a bootstrap that can select only resources actually packaged in RenderCore and runs before LWJGL initialization.
4. Implement a JNI bridge that discovers native function pointers only after the selected library is loaded.
5. Add diagnostics for boot stage, selected backend, native version, adapter list and fallback reason.
6. Consolidate the Sodium config entry and settings UI; do not add APIRender's independent screen.
7. Keep existing OpenGL path as a safe fallback.

### Phase B — native engine integration (blocked on native source / author-supported delivery)

1. Obtain the native renderer source/build project or an author-supported integration package/API.
2. Verify that source covers the GL function exports and DX12/Vulkan execution path, not only JNI wrappers.
3. Establish a reproducible native build for Windows x64 and a versioned ABI contract.
4. Bring the APIRender-derived native backend under RenderCore's single lifecycle while preserving LGPL and third-party license obligations.
5. Only then add backend-specific bug fixes and compatibility patches.

### Phase C — modpack compatibility

Test separately, with logs and feature gates:

- Sodium 0.8.15 and its shader/program/buffer paths;
- Iris 1.8.14 + MakeUp, including shader-pack render targets and shadow passes;
- Distant Horizons 3.4.1;
- Create 6.0.10 / Flywheel / Aeronautics contraption and sub-level rendering;
- Sable 2.0.7 / ScalableLux moving-object paths;
- Veil 4.6.0;
- HBM/NTM transparent doors and block/entity rendering;
- FancyMenu, JEI, GUI input, focus and overlays.

Do not treat a successful title-screen boot as compatibility proof.

## License and provenance requirements

- The RenderCore repository currently declares MIT.
- APIRender declares `LGPL-3.0-only` in its NeoForge metadata.
- Ported/derived APIRender Java files must retain clear upstream attribution and comply with the applicable LGPL terms. A combined distribution needs an intentional licensing layout; do not silently relabel copied APIRender code as MIT.
- Every bundled native dependency has its own license. The APIRender archive includes AMD FidelityFX, Intel XeSS, NVIDIA DLSS/NVAPI/RTX SDK, DXC, glslang and SPIRV-Cross notices. Their redistribution conditions must be checked individually.
- Do not reverse engineer, disassemble or decompile vendor upscaler DLLs. The AMD FidelityFX notice in the archive specifically restricts reverse engineering/disassembly.
- This document is an engineering map, not legal advice.

## Current decision

Proceed with Phase A architecture and diagnostics. Do not copy the native DLL bundle into RenderCore or claim the DX12/Vulkan engine is now source-integrated. The uploaded archive does not provide the native engine source/build files needed for Phase B.
