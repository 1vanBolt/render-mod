package dev.rendercore.engine.flywheel;

/** Runtime marker exposing whether a MeshPool was constructed with the 52-byte view. */
public interface FlywheelIrisMeshPoolAccess {
    boolean rendercore$hasExtendedVertexView();
}
