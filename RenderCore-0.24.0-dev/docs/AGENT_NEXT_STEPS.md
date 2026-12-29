# Agent Next Steps - RenderCore 0.23.1-dev

1. Build on Windows with JDK 21: `./gradlew.bat build --console=plain`.
2. Install only `rendercore-0.23.1-dev.jar` in a duplicate Prism instance.
3. Confirm normal OpenGL launch, Sodium options page, FancyMenu and JEI. This milestone should not load any standalone bootstrap or second window.
4. Check `logs/rendercore.log` for provider status lines. APIRender/GGTU may appear as EXTERNAL_PRESENT, but should not be listed AVAILABLE or auto-selected.
5. Test temporal reconstruction with shaders disabled first. Confirm the history-copy stage no longer produces `GL_INVALID_OPERATION`; if an error remains, use the new stage-specific log label to isolate it.
6. Check that the normal FSR1 spatial fallback still works and that GUI/HUD remain native-resolution.
7. Do not copy GGTU 1.21.1 ARR code or APIRender implementation without the appropriate permissions/licenses.
