package dev.rendercore.engine.flywheel;

/** Runtime marker exposing the allocation stride selected by the owning MeshPool. */
public interface FlywheelIrisPooledMeshAccess {
    void rendercore$setExtendedStride(boolean extended);
    boolean rendercore$usesExtendedStride();
}
