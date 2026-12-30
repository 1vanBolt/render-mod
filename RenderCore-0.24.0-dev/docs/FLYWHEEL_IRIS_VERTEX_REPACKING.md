# Iris TERRAIN → Flywheel extended vertex repacking

## Verified byte layouts

The converter is intentionally pinned to the Iris 1.21.1 `IrisVertexFormats.TERRAIN` and the Iris Flywheel Compat `IrisInternalVertex.EXT_LAYOUT` contract. Both are 52 bytes, but the extended fields are ordered differently.

| Field | Iris TERRAIN source | Flywheel EXT_LAYOUT destination | Conversion |
|---|---:|---:|---|
| Position | 0–11 | 0–11 | byte copy |
| Color | 12–15 | 12–15 | byte copy |
| UV0 | 16–23 | 16–23 | byte copy |
| UV2/light | 24–27 | 24–27 | byte copy |
| Normal | 28–31 | 28–31 | byte copy |
| mc_Entity | 32–35 | 48–51 | byte copy |
| mc_midTexCoord | 36–43 | 32–39 | byte copy |
| at_tangent | 44–47 | 40–43 | IrisFLW NormI8 repack |
| at_midBlock | 48–51 | 44–47 | XYZ byte lanes +128; W preserved |

Sources used for the contract:
- Iris branch `1.21.1`, `IrisVertexFormats.TERRAIN` and `NormI8`.
- Iris Flywheel Compat revision `d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162`, `IrisInternalVertex`, `IrisVertexReader`, and `IrisExtVertexView`.

## Implementation

`FlywheelIrisVertexRepacker.repack`:
- accepts source/destination ByteBuffers, absolute byte offsets, and vertex count;
- performs no per-vertex allocation and leaves both buffer positions unchanged;
- copies the first 32 bytes and relocates the extended attributes;
- mirrors the exact float arithmetic used by IrisFLW's `NormI8.unpack + 1.0f + NormI8.pack` tangent conversion. A simple signed-byte `+127` shortcut is not equivalent for every value because the intermediate float multiplication is truncated;
- reproduces the mid-block XYZ byte shift and preserves the emission/W lane;
- rejects identical buffers, negative arguments, overflow, and ranges outside either buffer limit.

Source and destination must not alias or overlap through slices/duplicates. This is a raw CPU-side conversion helper; it is not wired into Flywheel's mesh pool or draw manager.

## Validation

`FlywheelIrisVertexRepackerSmokeTest` verifies two vertices, non-zero source/destination offsets, byte-for-byte base attribute preservation, mid-UV relocation, tangent quantization edge cases, exhaustive coverage of all 256 tangent and mid-block byte values, mc_Entity relocation, unchanged buffer positions, and fail-closed range/alias checks. Gradle `check` runs the smoke test.

This does not prove that the live Flywheel mesh pool supplies the assumed source buffer at every call site. Runtime wiring, direct-buffer lifetime, actual Flywheel version detection, and GL vertex attribute binding remain future work.
