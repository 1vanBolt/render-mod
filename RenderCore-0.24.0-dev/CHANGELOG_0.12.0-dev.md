# RenderCore 0.12.0-dev

## Added
- Dedicated OpenGL 3.3 camera motion-vector pass producing an RGBA16F field from current depth and current/previous view-projection matrices.
- Explicit vector format: RG = `previousUV - currentUV`, B = predicted previous depth, A = validity.
- Temporal resolve now consumes the vector field rather than recalculating camera reprojection itself.
- Motion Vector Debug View: Off / Direction / Magnitude.
- Separate `CameraVectors` GPU Pass Timing sample.
- Overlay and readiness diagnostics now distinguish camera-only vectors from missing object vectors.

## Limitations
- Vectors are camera-only and valid for static geometry. Moving entities, particles, block entities and contraptions do not yet receive object-space motion vectors.
- This is not official FSR 2/3, DLSS, XeSS or frame generation.
- Debug modes replace the world composite with a diagnostic visualization.

## Logging
- Retains one-session log behavior: startup truncates `logs/rendercore.log` and deletes the old `.1` file.
