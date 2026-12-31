package dev.rendercore.engine.flywheel;

/**
 * Fail-closed capability gate for Flywheel's fragment stage.
 *
 * <p>The current intermediate linker receives Flywheel vertex and fragment
 * sources, but the Iris ShaderInstance factory only composes the adapted vertex
 * stage with the active shaderpack fragment. Until Flywheel material/light/fog/
 * cutout fragment composition is implemented, accepting that pair would silently
 * discard Flywheel's fragment semantics.</p>
 */
public final class IrisFlywheelFragmentStageGate {
    private IrisFlywheelFragmentStageGate() {
    }

    public static Result inspect(String flywheelFragmentSource) {
        if (flywheelFragmentSource == null || flywheelFragmentSource.isBlank()) {
            return new Result(false, Failure.MISSING_FLYWHEEL_FRAGMENT);
        }
        return new Result(false, Failure.FRAGMENT_COMPOSITION_NOT_IMPLEMENTED);
    }

    public enum Failure {
        NONE,
        MISSING_FLYWHEEL_FRAGMENT,
        FRAGMENT_COMPOSITION_NOT_IMPLEMENTED
    }

    public record Result(boolean accepted, Failure failure) {
        public Result {
            if (failure == null || accepted != (failure == Failure.NONE)) {
                throw new IllegalArgumentException("accepted state must match fragment gate failure");
            }
        }
    }
}
