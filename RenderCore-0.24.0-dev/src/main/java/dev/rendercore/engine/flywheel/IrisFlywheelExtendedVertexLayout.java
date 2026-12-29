package dev.rendercore.engine.flywheel;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.irisshaders.iris.vertices.IrisVertexFormats;

/** Runtime snapshot of Iris' TERRAIN vertex format, checked before enabling extended mesh use. */
public final class IrisFlywheelExtendedVertexLayout {
    private IrisFlywheelExtendedVertexLayout() {
    }

    public static FlywheelExtendedVertexLayoutContract.Failure inspect() {
        try {
            VertexFormat format = IrisVertexFormats.TERRAIN;
            var snapshot = new FlywheelExtendedVertexLayoutContract.Snapshot(
                    format.getVertexSize(),
                    format.getOffset(VertexFormatElement.POSITION),
                    format.getOffset(VertexFormatElement.COLOR),
                    format.getOffset(VertexFormatElement.UV0),
                    format.getOffset(VertexFormatElement.UV2),
                    format.getOffset(VertexFormatElement.NORMAL),
                    format.getOffset(IrisVertexFormats.ENTITY_ELEMENT),
                    format.getOffset(IrisVertexFormats.MID_TEXTURE_ELEMENT),
                    format.getOffset(IrisVertexFormats.TANGENT_ELEMENT),
                    format.getOffset(IrisVertexFormats.MID_BLOCK_ELEMENT));
            return FlywheelExtendedVertexLayoutContract.validate(snapshot);
        } catch (LinkageError | RuntimeException exception) {
            return FlywheelExtendedVertexLayoutContract.Failure.STRIDE;
        }
    }
}
