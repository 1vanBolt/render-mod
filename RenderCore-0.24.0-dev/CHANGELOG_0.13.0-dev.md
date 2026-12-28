# RenderCore 0.13.0-dev — experimental image-space optical flow

## Added

- New optional OpenGL 3.3 optical-flow pass, evaluated on a quarter-resolution grid.
- Five-point patch matching over the previous/current world-color textures, seeded by the camera-reprojection vector.
- Local search range of ±8 source pixels with 2-pixel candidate spacing.
- Confidence gate based on patch error and uniqueness. Flat/repeated/ambiguous areas reject the estimate and retain camera reprojection.
- Temporal resolve can use a confident flow vector when it differs from the camera vector by at least 1.25 output pixels. Camera-projected depth rejection remains in use for static/camera-dominated pixels; confidence replaces that test for flow-selected dynamic pixels.
- Debug modes `Optical Flow` and `Flow Confidence`; existing `Direction` and `Magnitude` visualize the selected combined field.
- `OpticalFlow` GPU pass timer and dedicated status logging.
- `Experimental Optical Flow` Sodium option; OFF by default. Selecting an optical-flow debug view also runs the pass automatically.
- Current log retains the one-session-only behavior: startup truncates `logs/rendercore.log` and deletes the old `.1` rotation file.

## Limitations

- This is heuristic image-space block matching, not engine-authored object motion vectors.
- Only textured regions with a unique match inside the ±8 px local search are accepted.
- Foliage, particles, animated shader effects, transparent surfaces, repeated textures, thin geometry, occlusion and fast motion can produce false/low-confidence estimates.
- Flow is quarter-resolution and can look blocky in debug views. No per-object transforms, jitter, reactive mask, transparency classification, official FSR 2/3 SDK backend or frame generation are provided.
- The temporal provider remains RenderCore experimental reconstruction, not FSR 2/3.

## Verification

- Java compilation of changed temporal/config/render-scaler/Sodium UI classes against local Minecraft/NeoForge/LWJGL/Sodium API stubs: PASS.
- GLSL 330 compile/link for optical-flow and temporal-resolve passes on Mesa OpenGL 4.5: PASS.
- Synthetic GPU translation test: a color pattern shifted 4 source pixels, with a 2-pixel camera-reprojection seed, returned the expected `previousUV-currentUV = -4 px` vector and confidence 1.0: PASS.
- RGBA16F quarter-resolution FBO complete; GL error 0 after synthetic pass: PASS.
- Repetitive-pattern confidence test rejects ambiguous matches: PASS.
- FrameLedger, TemporalFrameTracker, TemporalMatrixUtils and session-log integration smoke tests: PASS.
- RU/EN language JSON parse and key presence: PASS.
- One-session log behavior: PASS (integration test confirms startup truncates rendercore.log and removes rendercore.log.1).
- Full Gradle build: NOT RUN (the local environment lacks the Windows PowerShell/Gradle toolchain).
- Minecraft runtime on NVIDIA GTX 1650: NOT RUN; user-side validation is still required.

The deliverable is a source ZIP, not a prebuilt JAR.
