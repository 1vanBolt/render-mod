package dev.rendercore.engine.flywheel;

import net.irisshaders.iris.api.v0.IrisApi;

/** Shared fail-closed gate for all pieces of the extended mesh memory/GL ABI. */
public final class FlywheelIrisMeshAbiGate {
    private FlywheelIrisMeshAbiGate() {
    }

    public static boolean isReady() {
        if (!FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive()) return false;
        try {
            return IrisApi.getInstance().isShaderPackInUse()
                    && IrisFlywheelExtendedVertexLayout.inspect()
                    == FlywheelExtendedVertexLayoutContract.Failure.NONE
                    && FlywheelIrisVertexLayout.EXT_STRIDE == FlywheelIrisVertexRepacker.STRIDE;
        } catch (LinkageError | RuntimeException failure) {
            return false;
        }
    }
}
