# RenderCore 0.14.0-dev

## Experimental optical-flow forward/backward consistency

- Retains the 0.13 quarter-resolution camera-seeded forward block matcher.
- After the forward best match is selected, performs a compact 3x3 reverse search in the current frame around the original current pixel.
- Combines reverse match quality, reverse uniqueness and round-trip positional error into a separate consistency value.
- Stores forward match quality in the flow texture's B channel and reverse consistency in A. Temporal resolve requires both values to be >= 0.22 before a flow vector can override camera reprojection.
- Adds `Flow Consistency` debug visualization (red = rejected/inconsistent, green = reciprocal local match).
- Adds a small amount of extra GPU work to OpticalFlow; measure with the existing non-blocking timer on the target GPU.

## Limitations

This remains heuristic image-space flow, not engine-authored object motion vectors or official AMD FSR 2/3. It cannot reliably track transparency, particles, animated shader patterns, repeated textures, thin geometry or severe occlusion. The round-trip check improves rejection of inconsistent matches but cannot prove object identity.

## Verification

- Modified fragment shaders compile/link on Mesa OpenGL 4.5 core (GLSL 330).
- Synthetic matching: known 4 px/2 px displacement returns (-4,-2) previous-frame displacement with confidence 1.0 and consistency 1.0.
- Repeating stripe pattern produces zero confidence/consistency and is rejected.
- JSON localization files parse; Java source/API-signature and source integrity checks remain pending full Gradle build.
- No complete Gradle build or Minecraft/NVIDIA runtime test was performed for this source archive.
