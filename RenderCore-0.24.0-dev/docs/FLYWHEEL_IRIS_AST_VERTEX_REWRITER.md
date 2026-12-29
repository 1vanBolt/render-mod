# Flywheel / Iris AST vertex rewrite — first implementation slice

## Scope

`FlywheelVertexBuiltinRewriter` adds a real GLSL AST transformation pass using the same `glsl-transformer 3.0.0-pre3` line bundled by Iris 1.8.14 for NeoForge 1.21.1.

The pass:
- parses the source using its declared `#version` value;
- rewrites reference expressions for legacy vertex built-ins through the AST;
- does not perform text substitutions in comments, declarations, or preprocessor directives;
- rejects missing version directives, empty mapping sets, invalid identifiers, and blank replacement expressions;
- provides a deterministic baseline mapping set for Flywheel vertex position, UV, normal, and color inputs;\n- requires both Iris and Flywheel inputs to be preprocessed before parsing;\n- rejects missing version directives and missing Flywheel main definitions.

## Explicit non-goals

This is **not** the complete Iris/Flywheel vertex shader merge. It does not yet:
- inject Flywheel's `main` body into the Iris shaderpack program;
- preserve or remap extended terrain attributes (`mc_Entity`, `mc_midTexCoord`, `at_tangent`, `at_midBlock`);
- preserve normal/tangent propagation when Flywheel modifies vertex data;
- handle shadow/light-LUT/Sable-specific shader paths;
- run Iris' JCPP preprocessing or create an Iris `ProgramSource`;
- compile or link GL programs.

The current standard mapping helper is a baseline API surface, not a production-ready mapping for every shaderpack. Callers must not activate it until the vertex data contract and Flywheel main-body injection are complete.

## Runtime dependency and licensing

Iris 1.8.14 NeoForge bundles `glsl-transformer 3.0.0-pre3` and `jcpp 1.4.14` as Jar-in-Jar libraries. RenderCore declares the AST library as `compileOnly`; the game runtime is expected to provide it through Iris. The test source set includes the dependency to run the smoke test without launching Minecraft.

`glsl-transformer` is AGPL-3.0. This dependency is not shaded or redistributed by RenderCore in this change. Before distributing an integrated RenderCore build that links against this library, review the project's licensing/distribution obligations. The AST pass is only reached in the Iris integration path; no Iris classes are loaded by the normal non-Iris renderer path.

## Validation

`FlywheelVertexBuiltinRewriterSmokeTest` checks reference substitutions and fail-closed behavior. `FlywheelVertexTemplateMergerSmokeTest` checks declaration injection, main-body prepending, and fail-closed behavior for missing version/main. Gradle `check` runs both tests.

CI compilation and runtime validation are still required. The compile-only AST version is pinned to Iris 1.8.14's bundled 3.0.0-pre3 dependency. No shaderpack runtime test has been performed.
