package com.framebound;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

public record CameraSettings(
        int forwardRange,
        int coreRadius,
        int horizontalAngle,
        EdgeStyle edgeStyle,
        PhotoFilter filter,
        boolean applyFilterInWorld,
        boolean circular
) {
    public static final int MIN_FORWARD = 32;
    public static final int MAX_FORWARD = 256;
    public static final int MIN_CORE = 8;
    public static final int MAX_CORE = 80;
    public static final int MIN_ANGLE = 50;
    public static final int MAX_ANGLE = 160;
    public static final int CIRCLE_ANGLE = 360;

    public static final CameraSettings DEFAULT =
            new CameraSettings(160, 28, 115, EdgeStyle.CLOUD_LANTERN, PhotoFilter.NONE, true, false);
    public static final CameraSettings COURTYARD =
            new CameraSettings(56, 20, 95, EdgeStyle.CLOUD_LANTERN, PhotoFilter.NONE, true, false);
    public static final CameraSettings STANDARD =
            new CameraSettings(144, 28, 115, EdgeStyle.CLOUD_LANTERN, PhotoFilter.NONE, true, false);
    public static final CameraSettings PANORAMA =
            new CameraSettings(240, 32, 140, EdgeStyle.CLOUD_LANTERN, PhotoFilter.NONE, true, false);
    public static final CameraSettings ISLAND =
            new CameraSettings(72, 72, 150, EdgeStyle.CLOUD_LANTERN, PhotoFilter.NONE, true, false);
    public static final CameraSettings CIRCLE =
            new CameraSettings(96, 28, 115, EdgeStyle.CLOUD_LANTERN, PhotoFilter.NONE, true, true);

    public CameraSettings(
            int forwardRange,
            int coreRadius,
            int horizontalAngle,
            EdgeStyle edgeStyle,
            PhotoFilter filter,
            boolean applyFilterInWorld
    ) {
        this(forwardRange, coreRadius, horizontalAngle, edgeStyle, filter, applyFilterInWorld, false);
    }

    public CameraSettings(int forwardRange, int coreRadius, int horizontalAngle, boolean cloudRim) {
        this(
                forwardRange,
                coreRadius,
                horizontalAngle,
                cloudRim ? EdgeStyle.CLOUD_LANTERN : EdgeStyle.MINIMAL_MIST,
                PhotoFilter.NONE,
                true,
                false
        );
    }

    public int effectiveHorizontalAngle() {
        return circular ? CIRCLE_ANGLE : horizontalAngle;
    }

    public boolean cloudRim() {
        return edgeStyle == null || edgeStyle.hasPhysicalRim();
    }

    public static final Codec<CameraSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("forward_range", DEFAULT.forwardRange).forGetter(CameraSettings::forwardRange),
            Codec.INT.optionalFieldOf("core_radius", DEFAULT.coreRadius).forGetter(CameraSettings::coreRadius),
            Codec.INT.optionalFieldOf("horizontal_angle", DEFAULT.horizontalAngle).forGetter(CameraSettings::horizontalAngle),
            Codec.STRING.optionalFieldOf("edge_style", "").forGetter(s -> s.edgeStyle().getSerializedName()),
            Codec.BOOL.optionalFieldOf("cloud_rim", true).forGetter(CameraSettings::cloudRim),
            PhotoFilter.CODEC.optionalFieldOf("filter", PhotoFilter.NONE).forGetter(CameraSettings::filter),
            Codec.BOOL.optionalFieldOf("apply_filter_in_world", true).forGetter(CameraSettings::applyFilterInWorld),
            Codec.BOOL.optionalFieldOf("circular", false).forGetter(CameraSettings::circular)
    ).apply(instance, (f, c, a, styleId, legacyRim, filter, applyInWorld, circular) -> {
        EdgeStyle resolvedStyle = (styleId != null && !styleId.isBlank())
                ? EdgeStyle.byName(styleId)
                : (legacyRim ? EdgeStyle.CLOUD_LANTERN : EdgeStyle.MINIMAL_MIST);
        return new CameraSettings(f, c, a, resolvedStyle, filter, applyInWorld, circular).sanitized();
    }));

    public static final StreamCodec<ByteBuf, CameraSettings> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CameraSettings decode(ByteBuf buf) {
            int f = buf.readInt();
            int c = buf.readInt();
            int a = buf.readInt();
            EdgeStyle style = EdgeStyle.STREAM_CODEC.decode(buf);
            PhotoFilter filter = PhotoFilter.STREAM_CODEC.decode(buf);
            boolean applyInWorld = buf.readBoolean();
            boolean circular = buf.readBoolean();
            return new CameraSettings(f, c, a, style, filter, applyInWorld, circular).sanitized();
        }

        @Override
        public void encode(ByteBuf buf, CameraSettings value) {
            CameraSettings safe = value.sanitized();
            buf.writeInt(safe.forwardRange);
            buf.writeInt(safe.coreRadius);
            buf.writeInt(safe.horizontalAngle);
            EdgeStyle.STREAM_CODEC.encode(buf, safe.edgeStyle);
            PhotoFilter.STREAM_CODEC.encode(buf, safe.filter);
            buf.writeBoolean(safe.applyFilterInWorld);
            buf.writeBoolean(safe.circular);
        }
    };

    public CameraSettings sanitized() {
        return new CameraSettings(
                Math.max(MIN_FORWARD, Math.min(MAX_FORWARD, forwardRange)),
                Math.max(MIN_CORE, Math.min(MAX_CORE, coreRadius)),
                Math.max(MIN_ANGLE, Math.min(MAX_ANGLE, horizontalAngle)),
                edgeStyle != null ? edgeStyle : EdgeStyle.CLOUD_LANTERN,
                filter != null ? filter : PhotoFilter.NONE,
                applyFilterInWorld,
                circular
        );
    }
}
