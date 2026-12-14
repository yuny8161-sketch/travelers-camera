package com.framebound.network;

import com.framebound.FrameboundMod;
import com.framebound.PhotoFilter;
import com.framebound.WeatherMode;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record MemoryAtmospherePayload(
        boolean active,
        int slotIndex,
        int centerX,
        int centerZ,
        int minX,
        int maxX,
        int minZ,
        int maxZ,
        float yaw,
        float pitch,
        float zoom,
        float fovDegrees,
        int maxRange,
        int coreRadius,
        int horizontalAngle,
        boolean cloudRim,
        String biomeId,
        long fixedDayTime,
        float rainLevel,
        float thunderLevel,
        String title,
        boolean showBanner,
        boolean locked,
        WeatherMode weatherMode,
        PhotoFilter filter,
        boolean applyFilterInWorld,
        UUID photoId,
        String leftNeighborTitle,
        String rightNeighborTitle,
        String upNeighborTitle,
        String downNeighborTitle,
        List<BridgeTransitionInfo> adjacentBridges
) implements CustomPacketPayload {
    public record BridgeTransitionInfo(
            boolean present,
            boolean alongZ,
            int startX,
            int endX,
            int midPrimary,
            int startCross,
            int endCross,
            int minY,
            int maxY,
            int minZ,
            int maxZ,
            long leftDayTime,
            long rightDayTime,
            float leftRainLevel,
            float rightRainLevel,
            float leftThunderLevel,
            float rightThunderLevel,
            WeatherMode leftWeatherMode,
            WeatherMode rightWeatherMode
    ) {
        public static final BridgeTransitionInfo NONE = new BridgeTransitionInfo(
                false, false, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                6000L, 6000L, 0f, 0f, 0f, 0f,
                WeatherMode.AUTO, WeatherMode.AUTO
        );

        public boolean containsPoint(double x, double y, double z, double padPrimary, double padY, double padCross) {
            if (!present || y < minY - padY || y > maxY + padY) {
                return false;
            }
            double primary = alongZ ? z : x;
            double cross = alongZ ? x : z;
            if (startCross == endCross) {
                return primary >= startX - padPrimary && primary <= endX + 1.0 + padPrimary
                        && cross >= startCross - 3.0 - padCross && cross <= startCross + 3.0 + 1.0 + padCross;
            }
            if (primary >= startX - padPrimary && primary <= midPrimary + 3.0 + padPrimary
                    && cross >= startCross - 3.0 - padCross && cross <= startCross + 3.0 + 1.0 + padCross) {
                return true;
            }
            int cLo = Math.min(startCross, endCross);
            int cHi = Math.max(startCross, endCross);
            if (primary >= midPrimary - 3.0 - padPrimary && primary <= midPrimary + 3.0 + 1.0 + padPrimary
                    && cross >= cLo - 3.0 - padCross && cross <= cHi + 3.0 + 1.0 + padCross) {
                return true;
            }
            return primary >= midPrimary - 3.0 - padPrimary && primary <= endX + 1.0 + padPrimary
                    && cross >= endCross - 3.0 - padCross && cross <= endCross + 3.0 + 1.0 + padCross;
        }

        public double distanceOutside(double x, double z) {
            double primary = alongZ ? z : x;
            double cross = alongZ ? x : z;
            if (startCross == endCross) {
                return boxDistance(primary, cross, startX, endX + 1.0, startCross - 3.0, startCross + 4.0);
            }
            double d1 = boxDistance(primary, cross, startX, midPrimary + 3.0, startCross - 3.0, startCross + 4.0);
            int cLo = Math.min(startCross, endCross);
            int cHi = Math.max(startCross, endCross);
            double d2 = boxDistance(primary, cross, midPrimary - 3.0, midPrimary + 4.0, cLo - 3.0, cHi + 4.0);
            double d3 = boxDistance(primary, cross, midPrimary - 3.0, endX + 1.0, endCross - 3.0, endCross + 4.0);
            return Math.min(d1, Math.min(d2, d3));
        }

        private static double boxDistance(double p, double c, double p0, double p1, double c0, double c1) {
            double dp = 0.0;
            if (p < p0) {
                dp = p0 - p;
            } else if (p > p1) {
                dp = p - p1;
            }
            double dc = 0.0;
            if (c < c0) {
                dc = c0 - c;
            } else if (c > c1) {
                dc = c - c1;
            }
            return Math.hypot(dp, dc);
        }

        public static void encode(RegistryFriendlyByteBuf buf, BridgeTransitionInfo val) {
            BridgeTransitionInfo info = val != null ? val : NONE;
            buf.writeBoolean(info.present);
            buf.writeBoolean(info.alongZ);
            buf.writeInt(info.startX);
            buf.writeInt(info.endX);
            buf.writeInt(info.midPrimary);
            buf.writeInt(info.startCross);
            buf.writeInt(info.endCross);
            buf.writeInt(info.minY);
            buf.writeInt(info.maxY);
            buf.writeInt(info.minZ);
            buf.writeInt(info.maxZ);
            buf.writeLong(info.leftDayTime);
            buf.writeLong(info.rightDayTime);
            buf.writeFloat(info.leftRainLevel);
            buf.writeFloat(info.rightRainLevel);
            buf.writeFloat(info.leftThunderLevel);
            buf.writeFloat(info.rightThunderLevel);
            WeatherMode.STREAM_CODEC.encode(buf, info.leftWeatherMode != null ? info.leftWeatherMode : WeatherMode.AUTO);
            WeatherMode.STREAM_CODEC.encode(buf, info.rightWeatherMode != null ? info.rightWeatherMode : WeatherMode.AUTO);
        }

        public static BridgeTransitionInfo decode(RegistryFriendlyByteBuf buf) {
            boolean present = buf.readBoolean();
            boolean alongZ = buf.readBoolean();
            int startX = buf.readInt();
            int endX = buf.readInt();
            int midPrimary = buf.readInt();
            int startCross = buf.readInt();
            int endCross = buf.readInt();
            int minY = buf.readInt();
            int maxY = buf.readInt();
            int minZ = buf.readInt();
            int maxZ = buf.readInt();
            long leftDayTime = buf.readLong();
            long rightDayTime = buf.readLong();
            float leftRainLevel = buf.readFloat();
            float rightRainLevel = buf.readFloat();
            float leftThunderLevel = buf.readFloat();
            float rightThunderLevel = buf.readFloat();
            WeatherMode leftWeatherMode = WeatherMode.STREAM_CODEC.decode(buf);
            WeatherMode rightWeatherMode = WeatherMode.STREAM_CODEC.decode(buf);
            if (!present) {
                return NONE;
            }
            return new BridgeTransitionInfo(
                    true, alongZ, startX, endX, midPrimary, startCross, endCross, minY, maxY, minZ, maxZ,
                    leftDayTime, rightDayTime, leftRainLevel, rightRainLevel,
                    leftThunderLevel, rightThunderLevel, leftWeatherMode, rightWeatherMode
            );
        }
    }

    public static final UUID EMPTY_UUID = new UUID(0L, 0L);

    public static final Type<MemoryAtmospherePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "memory_atmosphere"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MemoryAtmospherePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public MemoryAtmospherePayload decode(RegistryFriendlyByteBuf buf) {
            return new MemoryAtmospherePayload(
                    buf.readBoolean(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readBoolean(),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    buf.readLong(),
                    buf.readFloat(),
                    buf.readFloat(),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    WeatherMode.STREAM_CODEC.decode(buf),
                    PhotoFilter.STREAM_CODEC.decode(buf),
                    buf.readBoolean(),
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    decodeBridgeList(buf)
            );
        }

        private static List<BridgeTransitionInfo> decodeBridgeList(RegistryFriendlyByteBuf buf) {
            int count = Math.max(0, Math.min(32, buf.readVarInt()));
            List<BridgeTransitionInfo> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                BridgeTransitionInfo info = BridgeTransitionInfo.decode(buf);
                if (info.present()) {
                    list.add(info);
                }
            }
            return List.copyOf(list);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, MemoryAtmospherePayload value) {
            buf.writeBoolean(value.active);
            buf.writeInt(value.slotIndex);
            buf.writeInt(value.centerX);
            buf.writeInt(value.centerZ);
            buf.writeInt(value.minX);
            buf.writeInt(value.maxX);
            buf.writeInt(value.minZ);
            buf.writeInt(value.maxZ);
            buf.writeFloat(value.yaw);
            buf.writeFloat(value.pitch);
            buf.writeFloat(value.zoom);
            buf.writeFloat(value.fovDegrees);
            buf.writeInt(value.maxRange);
            buf.writeInt(value.coreRadius);
            buf.writeInt(value.horizontalAngle);
            buf.writeBoolean(value.cloudRim);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.biomeId);
            buf.writeLong(value.fixedDayTime);
            buf.writeFloat(value.rainLevel);
            buf.writeFloat(value.thunderLevel);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.title);
            buf.writeBoolean(value.showBanner);
            buf.writeBoolean(value.locked);
            WeatherMode.STREAM_CODEC.encode(buf, value.weatherMode);
            PhotoFilter.STREAM_CODEC.encode(buf, value.filter);
            buf.writeBoolean(value.applyFilterInWorld);
            UUIDUtil.STREAM_CODEC.encode(buf, value.photoId != null ? value.photoId : EMPTY_UUID);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.leftNeighborTitle != null ? value.leftNeighborTitle : "");
            ByteBufCodecs.STRING_UTF8.encode(buf, value.rightNeighborTitle != null ? value.rightNeighborTitle : "");
            ByteBufCodecs.STRING_UTF8.encode(buf, value.upNeighborTitle != null ? value.upNeighborTitle : "");
            ByteBufCodecs.STRING_UTF8.encode(buf, value.downNeighborTitle != null ? value.downNeighborTitle : "");
            List<BridgeTransitionInfo> bridges = value.adjacentBridges != null ? value.adjacentBridges : List.of();
            int count = Math.min(32, bridges.size());
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                BridgeTransitionInfo.encode(buf, bridges.get(i));
            }
        }
    };

    public static MemoryAtmospherePayload inactiveNoBanner() {
        return new MemoryAtmospherePayload(
                false, -1, 0, 0, -28, 28, -28, 28,
                0f, 0f, 1f, 70f, 160, 28, 115, true, "minecraft:plains",
                6000L, 0f, 0f, "", false, false,
                WeatherMode.AUTO, PhotoFilter.NONE, true,
                EMPTY_UUID, "", "", "", "", List.of()
        );
    }

    public static MemoryAtmospherePayload inactiveWithBanner(String title) {
        return new MemoryAtmospherePayload(
                false, -1, 0, 0, -28, 28, -28, 28,
                0f, 0f, 1f, 70f, 160, 28, 115, true, "minecraft:plains",
                6000L, 0f, 0f, title == null ? "" : title, true, false,
                WeatherMode.AUTO, PhotoFilter.NONE, true,
                EMPTY_UUID, "", "", "", "", List.of()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
