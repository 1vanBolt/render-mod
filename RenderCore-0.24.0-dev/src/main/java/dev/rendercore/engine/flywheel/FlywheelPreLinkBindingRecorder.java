package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.gl.GlTextureUnit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Captures Flywheel's pre-link attribute/output bindings without issuing GL calls.
 *
 * <p>The callback is executed against a recording GlProgram that overrides the
 * GL-touching instance methods on GlProgram. Unsupported instance operations fail
 * closed. This is not a sandbox for arbitrary callback code: direct static LWJGL
 * calls or other external side effects cannot be intercepted. Its safety therefore
 * depends on the trusted target callback using only the recorded GlProgram binding
 * methods. This records the contract; it does not apply bindings to an Iris
 * ShaderInstance or prove that Iris uses equivalent locations.</p>
 */
public final class FlywheelPreLinkBindingRecorder {
    private FlywheelPreLinkBindingRecorder() {
    }

    public static Bindings capture(Consumer<GlProgram> preLink) {
        Objects.requireNonNull(preLink, "preLink");
        RecordingProgram recording = new RecordingProgram();
        preLink.accept(recording);
        return new Bindings(recording.attributes(), recording.fragmentOutputs());
    }

    private static void record(Map<String, Integer> target, String name, int location) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("GL binding name must not be blank");
        }
        if (location < 0) {
            throw new IllegalArgumentException("GL binding location must be non-negative");
        }
        Integer previous = target.putIfAbsent(name, location);
        if (previous != null && previous != location) {
            throw new IllegalArgumentException("Conflicting GL binding for " + name
                    + ": " + previous + " vs " + location);
        }
    }

    public record Binding(String name, int location) {
        public Binding {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("name must not be blank");
            if (location < 0) throw new IllegalArgumentException("location must be non-negative");
        }
    }

    public record Bindings(List<Binding> attributes, List<Binding> fragmentOutputs) {
        public Bindings {
            attributes = List.copyOf(attributes);
            fragmentOutputs = List.copyOf(fragmentOutputs);
        }
    }

    private static final class RecordingProgram extends GlProgram {
        private final Map<String, Integer> attributes = new LinkedHashMap<>();
        private final Map<String, Integer> fragmentOutputs = new LinkedHashMap<>();

        private RecordingProgram() {
            // A sentinel is safe only because every GL-touching instance method
            // is overridden below to record or reject instead of calling native GL.
            super(1);
        }

        @Override
        public void bindAttribLocation(String attribute, int binding) {
            record(attributes, attribute, binding);
        }

        @Override
        public void bindFragDataLocation(String name, int binding) {
            record(fragmentOutputs, name, binding);
        }

        private List<Binding> attributes() {
            return toBindings(attributes);
        }

        private List<Binding> fragmentOutputs() {
            return toBindings(fragmentOutputs);
        }

        private static List<Binding> toBindings(Map<String, Integer> values) {
            List<Binding> result = new ArrayList<>(values.size());
            values.forEach((name, location) -> result.add(new Binding(name, location)));
            return List.copyOf(result);
        }

        private UnsupportedOperationException unsupported() {
            return new UnsupportedOperationException("Flywheel pre-link recorder only accepts attribute/output bindings");
        }

        @Override public void bind() { throw unsupported(); }
        @Override public int getUniformLocation(String uniform) { throw unsupported(); }
        @Override public void setFloat(String name, float value) { throw unsupported(); }
        @Override public void setVec2(String name, float x, float y) { throw unsupported(); }
        @Override public void setVec3(String name, float x, float y, float z) { throw unsupported(); }
        @Override public void setVec4(String name, float x, float y, float z, float w) { throw unsupported(); }
        @Override public void setMat4(String name, org.joml.Matrix4fc value) { throw unsupported(); }
        @Override public void setMat3(String name, org.joml.Matrix3fc value) { throw unsupported(); }
        @Override public void setBool(String name, boolean value) { throw unsupported(); }
        @Override public void setUInt(String name, int value) { throw unsupported(); }
        @Override public void setUVec2(String name, int x, int y) { throw unsupported(); }
        @Override public void setInt(String name, int value) { throw unsupported(); }
        @Override public void setSamplerBinding(String name, GlTextureUnit binding) { throw unsupported(); }
        @Override public void setSamplerBinding(String name, int binding) { throw unsupported(); }
        @Override public void setUniformBlockBinding(String name, int binding) { throw unsupported(); }
        @Override public void delete() { throw unsupported(); }
        @Override protected void deleteInternal(int handle) { throw unsupported(); }
    }
}
