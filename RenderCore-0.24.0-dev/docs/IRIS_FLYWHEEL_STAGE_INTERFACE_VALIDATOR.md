# Iris/Flywheel final-stage interface validator

## Purpose

This utility is a conservative source-level preflight for the interface between the final Iris-transformed vertex and fragment shaders. It is not a GLSL parser, shader linker, or proof of driver compatibility.

It must only be invoked after Iris has applied the same shaderpack/pass parameters and its normal source transformations to both stages. A pre-Iris comparison cannot account for injected/renamed varyings and is only useful for diagnostics.

## Supported declarations

The current validator accepts simple global declarations:
- `out TYPE name;` in the vertex stage and `in TYPE name;` in the fragment stage.
- `flat`, `smooth`, and `noperspective` interpolation.
- Scalar/vector/matrix built-in types from the explicit allow-list in the implementation.
- One fixed-size, one-dimensional array.
- Explicit `layout(location = N)` and `layout(component = N)` for non-array 32-bit scalar/vector varyings, with matching values on both stages.
- Detects overlapping component ranges within the same explicit location on both vertex outputs and fragment inputs. Disjoint component ranges remain valid.
- Rejects duplicate `location`/`component` keys and multiple interpolation qualifiers instead of silently accepting the last token.
- Precision qualifiers are ignored for desktop GLSL interface matching.

It checks that each non-built-in fragment input has a matching vertex output with compatible name/location, type, array length, interpolation, and explicit location/component. Integer and boolean varyings must use `flat`.

## Fail-closed cases

The current implementation rejects:
- interface blocks and struct/custom varying types;
- explicit locations on matrices, 64-bit types, or arrays until their multi-location footprint is modelled;
- comma-separated declarations and complex declarators;
- unsized, multidimensional, or non-literal arrays;
- centroid/sample/invariant/precise qualifiers;
- unknown layout keys or qualifiers;
- mismatched names/types/array sizes/interpolation/location;
- integer/bool varyings without flat interpolation;
- duplicate varying names or vertex output locations.

This is deliberately narrower than GLSL. Shaderpacks using unsupported constructs remain ineligible rather than being guessed compatible. The allow-list can expand only with explicit fixtures.

## Required follow-up before integration

1. Confirm the exact post-Iris source capture point in the target Iris NeoForge 1.8.14 binary.
2. Feed the validator the final stage pair after Iris transforms both stages.
3. Include all Iris-injected varyings that are active for the selected pass, including entity, overlay, and fog paths.
4. Add fixtures for shaderpack-specific declarations, arrays, multiple program roles, shadow pass, and reload invalidation.
5. Compile and link the actual transformed stage pair through OpenGL 3.3. The driver link is authoritative.

Geometry and tessellation stages are not part of this validator. Initial Tier 1 must reject programs containing them unless a separate stage-chain validator is implemented.

## CI branch note

The stacked ColorModulator parent branch is included in the RenderCore pull-request build filter so this integration PR receives the same CI validation as its parent.

## Current status

The utility and smoke tests are present, but no production caller is wired. It does not open the fragment gate, register a backend, enable DrawManager submission, or claim runtime Iris/MakeUp compatibility.
