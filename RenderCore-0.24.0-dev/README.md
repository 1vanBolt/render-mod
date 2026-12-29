# RenderCore 0.25.0-dev

RenderCore is a client-side rendering mod for Minecraft 1.21.1 / NeoForge 21.1.265.

## Current milestone

0.25.0-dev consolidates the in-process OpenGL world-scaling/compositing path, failure recovery, GL-state restoration, temporal diagnostics, GPU pass timing and renderer-resource shutdown handling.

**Important architecture boundary:** Minecraft still uses its normal OpenGL context, window, input and presentation path. This build is not yet a native DX12/Vulkan renderer and does not bundle APIRender native libraries. Provider descriptors and native bootstrap preparation must not be presented as working native GPU execution.

## Compatibility priorities

- Preserve the user's functional modpack; do not recommend removing mods as a performance shortcut.
- FancyMenu and JEI screens, overlays, focus, search widgets and input behavior are first-class requirements.
- Primary validation target is OpenGL, followed by Iris/MakeUp compatibility.
- Relevant integrations include Sodium, Iris, Distant Horizons, Create/Flywheel/Aeronautics, HBM/NTM Decentralized Edition + Space addon, Sable, Veil and Colorwheel.
- Known concerns include HBM/NTM transparent doors and Sable moving/sub-level visuals (wheels/cart). These require separate runtime investigation.

## Current development state

- Primary branch: `rendercore-0.25.0-dev`
- Primary PR: [#1](https://github.com/1vanBolt/render-mod/pull/1), open and not merged.
- Baseline CI: run #167 succeeded for commit `e482d0162ed8499adb30244c28c8492af2939744`.
- Dynamic Resolution is being developed separately in [PR #6](https://github.com/1vanBolt/render-mod/pull/6); it is not integrated into this branch.
- Source audits are kept separately in [PR #8](https://github.com/1vanBolt/render-mod/pull/8); that branch is Markdown-only.

## Build

Use JDK 21:

```powershell
.\gradlew.bat build --console=plain
```

The build and smoke tests run in GitHub Actions. A green CI build is not a substitute for testing the actual Minecraft modpack.

See [HANDOFF.md](HANDOFF.md) for the architecture boundaries, current status, known issues and runtime test plan. See [NOTICE.md](NOTICE.md) and `THIRD_PARTY_LICENSES/` for licensing.
