package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.layout.FloatRepr;
import dev.engine_room.flywheel.api.layout.IntegerRepr;
import dev.engine_room.flywheel.api.layout.Layout;
import dev.engine_room.flywheel.api.layout.LayoutBuilder;
import dev.engine_room.flywheel.backend.LayoutAttributes;
import dev.engine_room.flywheel.backend.gl.GlNumericType;
import dev.engine_room.flywheel.backend.gl.array.VertexAttribute;
import dev.engine_room.flywheel.lib.vertex.VertexView;

import java.util.List;

/**
 * RenderCore's verified 52-byte Flywheel/Iris vertex layout.
 *
 * <p>The packed extended lane is an integer vec4. This intentionally differs
 * from the IrisFLW reference's FloatRepr.FLOAT declaration because its GLSL
 * input is ivec4 and Flywheel binds Float attributes with glVertexAttribPointer.
 * IntegerRepr.INT produces VertexAttribute.Int and glVertexAttribIPointer.</p>
 */
public final class FlywheelIrisVertexLayout {
    public static final Layout EXT_LAYOUT = LayoutBuilder.create()
            .vector("position", FloatRepr.FLOAT, 3)
            .vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
            .vector("tex", FloatRepr.FLOAT, 2)
            .vector("light", FloatRepr.UNSIGNED_SHORT, 2)
            .vector("normal", FloatRepr.NORMALIZED_BYTE, 4)
            .vector("extend", FloatRepr.FLOAT, 4)
            .vector("mc_Entity", FloatRepr.SHORT, 2)
            .build();

    public static final List<VertexAttribute> EXT_ATTRIBUTES =
            List.copyOf(LayoutAttributes.attributes(EXT_LAYOUT));
    public static final int EXT_STRIDE = EXT_LAYOUT.byteSize();

    static {
        if (EXT_STRIDE != FlywheelIrisVertexRepacker.STRIDE) {
            throw new IllegalStateException("Iris extended vertex stride mismatch: " + EXT_STRIDE);
        }
        if (EXT_ATTRIBUTES.size() != 7
                || !(EXT_ATTRIBUTES.get(5) instanceof VertexAttribute.Float packedExtended)
                || packedExtended.type() != GlNumericType.FLOAT
                || packedExtended.size() != 4
                || packedExtended.normalized()
                || !(EXT_ATTRIBUTES.get(6) instanceof VertexAttribute.Float entity)
                || entity.type() != GlNumericType.SHORT
                || entity.size() != 2) {
            throw new IllegalStateException("Iris extended vertex attribute pointer ABI mismatch");
        }
    }

    private FlywheelIrisVertexLayout() {
    }

    public static VertexView createVertexView() {
        return new FlywheelIrisExtendedVertexView();
    }
}
