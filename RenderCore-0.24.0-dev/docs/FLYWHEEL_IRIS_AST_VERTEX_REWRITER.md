# Flywheel / Iris AST vertex merge — first implementation slice

## Scope

This slice adds two AST-backed stages using `glsl-transformer 3.0.0-pre3`, the version bundled by Iris 1.8.14 for NeoForge 1.21.1.

- `FlywheelVertexBuiltinRewriter` rewrites legacy vertex built-in references through the GLSL AST.
- `FlywheelVertexTemplateMerger` injects the preprocessed Flywheel template's global declarations and prepends its `main`-body statements to the Iris vertex program's `main`.

The implementation:
- parses each input using its declared `#version`;
- rewrites built-in references without raw text replacement;
- requires Iris and Flywheel inputs to be preprocessed before parsing;
- rejects missing version directives, empty/invalid replacement maps, blank expressions, and missing Flywheel main definitions;
- provides baseline mappings for position, UV, normal and color.

## Explicit non-goals

This is **not** a complete shader-aware backend. It does not yet:
- adapt extended terrain attributes (`mc_Entity`, `mc_midTexCoord`, `at_tangent`, `at_midBlock`);
- preserve tangent/normal propagation when Flywheel mutates `v.normal` or `v.texCoords`;
- handle shadow, light-LUT, Sable/Aeronautics or Veil-specific paths;
- invoke Iris/JCPP preprocessing or create an Iris `ProgramSource`;
- validate symbol collisions or GLSL semantic correctness;
- compile/link the merged shader or activate a Flywheel backend.

Declaration injection can expose symbol conflicts with shaderpack globals. This must be tested against real shaderpacks before the merger is connected to runtime backend creation.

## Runtime dependency and licensing

Iris 1.8.14 NeoForge bundles `glsl-transformer 3.0.0-pre3` and `jcpp 1.4.14` as Jar-in-Jar libraries. RenderCore declares the AST library as `compileOnly`; the game runtime is expected to provide it through Iris. The test source set includes the dependency to run smoke tests without launching Minecraft.

`glsl-transformer` is AGPL-3.0. It is not shaded or redistributed by RenderCore in this change. Before distributing an integrated RenderCore build that links against this library, review the project's licensing and distribution obligations. No legal conclusion is asserted here.

The legacy vertex-input mapping expressions follow the corresponding Iris Flywheel Compat mappings. The MIT attribution and required notice are recorded in `THIRD_PARTY_NOTICES.md`.

## Validation

- `FlywheelVertexBuiltinRewriterSmokeTest` checks reference rewriting and fail-closed behavior.
- `FlywheelVertexTemplateMergerSmokeTest` checks declaration injection, main-body prepending, and fail-closed behavior for missing version/main.
- Both tests are wired into Gradle `check`.

CI run #398 passed with both AST smoke tests. The final third-party-notice-only commit has a separate CI run pending. No in-game shaderpack validation has been performed.
