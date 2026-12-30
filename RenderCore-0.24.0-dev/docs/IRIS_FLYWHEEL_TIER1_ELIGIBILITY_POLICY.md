# Iris/Flywheel Tier 1 two-stage eligibility policy

## Status

The pure policy and smoke tests are implemented. It is not yet wired to Flywheel's actual compiler/draw call sites and does not change the existing fail-closed fragment gate.

Target release contract: Flywheel 1.0.7-48 source commit `dbc2c6318e7626298948e6d75734350a2cd99044`.

## Why two separate decisions are mandatory

Flywheel's `PipelineProgramKey` contains:
- `instanceType`
- `contextShader`
- `light`
- `materialShaders`
- `useCutout`
- `debugEnabled`
- `oit`

It does not contain the selected fog source, exact cutout source, texture, overlay/light flags, cardinal lighting, AO, transparency, write mask, depth test, culling, or polygon offset. Fog and cutout are indexed into shared uber-shader tables and selected through packed per-instance material data. Therefore a cached program's eligibility does not prove a later draw's material is eligible.

The policy has two independent APIs:
- `inspectProgram(ProgramDescriptor)`: compile-key decision.
- `inspectMaterial(ProgramResult, MaterialDescriptor)`: per-draw decision.

The second stage refuses to evaluate a material if the program stage failed.

## Program-stage allow-list

Initial candidate set:
- Instance vertex templates: transformed, posed, oriented. Shadow is deliberately excluded.
- Context shader: DEFAULT only.
- Light source: exact `smooth_when_embedded.glsl` source. The EMBEDDED context is rejected; the callback is only a no-op in the DEFAULT context.
- Material shader pair: exact standard default vertex/fragment source IDs.
- Cutout disabled.
- Debug disabled.
- OIT OFF.
- The integration adapter must attest the actual release source contents and instance layout, not merely trust resource identifiers.

Any unknown program shape receives typed rejection reasons.

## Per-draw material allow-list

Initial neutral candidate:
- Standard default material vertex/fragment source pair.
- Fog source `fog/none.glsl`, not Flywheel's default LINEAR fog.
- Cutout source `cutout/off.glsl`.
- Exact `smooth_when_embedded.glsl` light source under DEFAULT context.
- Block atlas texture only.
- Blur off, mipmap on, backface culling on, polygon offset off.
- Depth test LEQUAL, transparency OPAQUE, write mask COLOR_DEPTH.
- Overlay off, lightmap off, cardinal lighting OFF, AO off.

This is intentionally much stricter than `SimpleMaterial.Builder` defaults. The default builder enables overlay/light, ENTITY cardinal lighting and AO, and uses LINEAR fog. Those defaults are not neutral for Iris.

Even this neutral material remains rejected until both capabilities are explicitly supplied:
- `diffuseTextureBridgeReady`: Flywheel's diffuse texture is bound without clobbering Iris shaderpack samplers.
- `shaderpackOutputBridgeReady`: Flywheel's resulting material color is composed into Iris' final fragment output exactly once.

Those capability flags are false until a real adapter implements and tests them. A positive policy fixture only proves the pure policy's allow-list; it does not claim that a production bridge currently supplies those capabilities.

## Exact source and layout attestation

`IrisFlywheelTier1SourceAttestor` verifies the resolved source content, not only resource IDs. It checks SHA-256 fingerprints for the standard material vertex/fragment pair, neutral NONE fog, OFF cutout, smooth-when-embedded light shader, and the selected transformed/posed/oriented instance vertex shader. CRLF is normalized to LF; all other source bytes are preserved. It also checks a canonical instance-layout signature against the release layout. Missing resources, resource-pack overrides, unknown instance shaders, or layout drift fail closed.

The adapter must pass the actual resolved resource contents after resource-pack resolution. `IrisFlywheelTier1DescriptorAdapter` now extracts the real `PipelineProgramKey` and `Material` fields, derives a layout signature from each `Layout.Element` including byte offsets, padded sizes, padding, total size and alignment, and creates the unforgeable attestation result. The attestation is bound to the exact instance vertex shader so a transformed-layout result cannot authorize a posed/oriented instance. Hardcoded `true` attestation flags are not accepted by the policy. The exact source fingerprints are tied to Flywheel 1.0.7-48 commit `dbc2c6318e7626298948e6d75734350a2cd99044`; a Flywheel update requires a new audit and fixture update.

## Adapter integration contract

The future adapter must:
1. Read the actual nested `PipelineCompiler.PipelineProgramKey` fields from the compile seam.
2. Resolve/attest shader source content and instance layout for the exact Flywheel release.
3. Create a program descriptor only after source/layout attestation succeeds.
4. Read the actual `Material` object immediately before draw submission and populate every material field; never reuse material state from the cached program key.
5. Call `inspectMaterial` before Iris bind, material setup, sampler setup, or geometry submission.
6. Treat any rejection as a skipped draw with a stable diagnostic reason.
7. Keep the existing fragment gate closed until Iris fragment ownership/output mapping is implemented.

The descriptors intentionally contain simple stable strings and booleans. This keeps policy tests independent of Flywheel internal implementation types and allows exact API adaptation to be separately ABI-guarded.

## Test coverage

- Positive attested DEFAULT program using each supported instance shader family.
- Embedded context rejection.
- Null program rejection.
- Neutral material candidate with both bridge capabilities true.
- Missing diffuse sampler/output bridge rejection.
- Per-draw fog change rejection even when the program result is unchanged.
- Per-draw transparency change rejection.
- Multiple compile-key failures accumulate typed reasons.
- Material cannot pass when program is ineligible.

## Non-goals

- No production call site is wired in this PR.
- No shader program is accepted by the fragment gate.
- No DrawManager activation, GL binding, shaderpack rewrite, backend registration, or config change.
- No runtime Iris/MakeUp/DH/Create compatibility claim.
