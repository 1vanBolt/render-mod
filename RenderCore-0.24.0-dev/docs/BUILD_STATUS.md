# RenderCore 0.25.0-dev Build Status

## Baseline

- Branch: `rendercore-0.25.0-dev`
- Commit: `e482d0162ed8499adb30244c28c8492af2939744`
- GitHub Actions run: #167
- Result: **SUCCESS**
- Primary PR: #1, open and unmerged.

## What CI verifies

The workflow performs the Gradle build and configured smoke checks, including:

- Java 21 compilation and test compilation
- Frame-generation and capability smoke tests
- Frame-ledger and overlay-layout smoke tests
- Temporal frame-tracker and matrix utility smoke tests
- RenderCore logging-session smoke test
- Unified provider-catalog smoke test
- Native renderer backend selection smoke test
- GL state restore smoke test
- Gradle `test`, `check` and `build`

## What CI does not verify

CI does not launch Minecraft or the user's modpack. It does not validate:

- Actual OpenGL rendering or visual correctness
- Iris/MakeUp shader behavior
- Distant Horizons, Create/Flywheel/Aeronautics, HBM/NTM, Sable, Veil or Colorwheel runtime compatibility
- FancyMenu/JEI input and GUI behavior
- GPU timing accuracy on the user's GTX 1650
- Renderer shutdown, context teardown, repeated world reload or resize behavior

## Runtime status

**NOT YET RUNTIME-VERIFIED.** A green CI run confirms the build and configured tests only. The next required milestone is a real Windows/Prism launch with OpenGL, followed by staged compatibility checks.
