# RenderCore 0.18.2-dev

- Fixed bootstrap compilation after ZIP-overlay upgrades from older versions.
- Explicitly excludes the obsolete bgfx-based `D3D12BootstrapMain.java` from `bootstrap` source set.
- Keeps the standalone native JNA + DXGI + D3D12 implementation as the only bootstrap entrypoint.
- Updated bootstrap launcher JAR path and runtime version strings.

Build with `./gradlew.bat build --console=plain`.
