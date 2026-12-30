# Flywheel extended tangent / mid-UV mutation propagation

## Problem

Flywheel's vertex template may mutate `v.normal` and `v.texCoords` inside helper functions. Iris shaderpacks consume separate extended attributes (`at_tangent` and `mc_midTexCoord`). If Flywheel changes the base normal/UV but the extended attributes remain unchanged, tangent-space normal mapping and mid-UV-dependent effects can use stale data.

## Implementation

`FlywheelVertexMutationPropagator` parses preprocessed Flywheel vertex source and scans expression statements for assignments whose right-hand side reads the previous `v.normal` or `v.texCoords` value.

For each matched assignment it inserts a corresponding statement immediately afterward:
- `v.normal = M * v.normal` → `_flw_at_tangent.xyz = M * _flw_at_tangent.xyz`
- `v.texCoords = F(v.texCoords)` → `_flw_mc_midTexCoord.xy = F(_flw_mc_midTexCoord.xy)`

The AST visitor and insertion strategy follow Iris Flywheel Compat revision `d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162`. The existing MIT third-party notice in the base branch covers this compatibility mapping logic.

## Preconditions and limits

- Source must already be Iris/JCPP-preprocessed and contain a GLSL `#version` directive.
- The Flywheel template must declare/use the extended `_flw_*` symbols.
- Only assignments that read the previous member value are mirrored, matching the reference compatibility behavior.
- This pass does not inject the template, rewrite shaderpack attributes, handle all possible aliasing/member assignment patterns, or compile/link the shader.
- It is not wired into the shader factory and does not activate a backend.

## Validation

`FlywheelVertexMutationPropagatorSmokeTest` verifies normal and UV mutation mirroring plus fail-closed behavior for missing GLSL version. The test is wired into Gradle `check`.
