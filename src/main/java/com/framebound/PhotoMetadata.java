package com.framebound;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record PhotoMetadata(
        UUID photoId,
        PhotoKind kind,
        String title,
        String note,
        String biomeId,
        ResourceLocation sourceDimension,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        long capturedDayTime,
        float rainLevel,
        float thunderLevel,
        long capturedEpochMillis,
        int memorySlot,
        boolean favorite,
        boolean locked,
        WeatherMode weatherMode,
        PhotoFilter filter,
        boolean applyFilterInWorld,
        int capturedMobCount,
        String primaryMobType,
        String primaryMobName,
        boolean rareSubject,
        boolean hasReleasableMob,
        boolean creaturesFrozen
) {
    public PhotoMetadata(
            UUID photoId,
            PhotoKind kind,
            String title,
            String note,
            String biomeId,
            ResourceLocation sourceDimension,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            long capturedDayTime,
            float rainLevel,
            float thunderLevel,
            long capturedEpochMillis,
            int memorySlot
    ) {
        this(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, false, false,
                WeatherMode.AUTO, PhotoFilter.NONE, true,
                0, "", "", false, false, false
        );
    }

    public PhotoMetadata(
            UUID photoId,
            PhotoKind kind,
            String title,
            String note,
            String biomeId,
            ResourceLocation sourceDimension,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            long capturedDayTime,
            float rainLevel,
            float thunderLevel,
            long capturedEpochMillis,
            int memorySlot,
            boolean favorite
    ) {
        this(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, favorite, false,
                WeatherMode.AUTO, PhotoFilter.NONE, true,
                0, "", "", false, false, false
        );
    }

    public PhotoMetadata(
            UUID photoId,
            PhotoKind kind,
            String title,
            String note,
            String biomeId,
            ResourceLocation sourceDimension,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            long capturedDayTime,
            float rainLevel,
            float thunderLevel,
            long capturedEpochMillis,
            int memorySlot,
            boolean favorite,
            boolean locked
    ) {
        this(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, favorite, locked,
                WeatherMode.AUTO, PhotoFilter.NONE, true,
                0, "", "", false, false, false
        );
    }

    public PhotoMetadata(
            UUID photoId,
            PhotoKind kind,
            String title,
            String note,
            String biomeId,
            ResourceLocation sourceDimension,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            long capturedDayTime,
            float rainLevel,
            float thunderLevel,
            long capturedEpochMillis,
            int memorySlot,
            boolean favorite,
            boolean locked,
            WeatherMode weatherMode,
            PhotoFilter filter,
            boolean applyFilterInWorld
    ) {
        this(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, favorite, locked,
                weatherMode, filter, applyFilterInWorld,
                0, "", "", false, false, false
        );
    }

    private record ExtraMeta(
            long capturedEpochMillis,
            int memorySlot,
            boolean favorite,
            boolean locked,
            WeatherMode weatherMode,
            PhotoFilter filter,
            boolean applyFilterInWorld,
            int capturedMobCount,
            String primaryMobType,
            String primaryMobName,
            boolean rareSubject,
            boolean hasReleasableMob,
            boolean creaturesFrozen
    ) {
        static final MapCodec<ExtraMeta> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.LONG.optionalFieldOf("captured_epoch_millis", 0L).forGetter(ExtraMeta::capturedEpochMillis),
                Codec.INT.optionalFieldOf("memory_slot", -1).forGetter(ExtraMeta::memorySlot),
                Codec.BOOL.optionalFieldOf("favorite", false).forGetter(ExtraMeta::favorite),
                Codec.BOOL.optionalFieldOf("locked", false).forGetter(ExtraMeta::locked),
                WeatherMode.CODEC.optionalFieldOf("weather_mode", WeatherMode.AUTO).forGetter(ExtraMeta::weatherMode),
                PhotoFilter.CODEC.optionalFieldOf("filter", PhotoFilter.NONE).forGetter(ExtraMeta::filter),
                Codec.BOOL.optionalFieldOf("apply_filter_in_world", true).forGetter(ExtraMeta::applyFilterInWorld),
                Codec.INT.optionalFieldOf("captured_mob_count", 0).forGetter(ExtraMeta::capturedMobCount),
                Codec.STRING.optionalFieldOf("primary_mob_type", "").forGetter(ExtraMeta::primaryMobType),
                Codec.STRING.optionalFieldOf("primary_mob_name", "").forGetter(ExtraMeta::primaryMobName),
                Codec.BOOL.optionalFieldOf("rare_subject", false).forGetter(ExtraMeta::rareSubject),
                Codec.BOOL.optionalFieldOf("has_releasable_mob", false).forGetter(ExtraMeta::hasReleasableMob),
                Codec.BOOL.optionalFieldOf("creatures_frozen", false).forGetter(ExtraMeta::creaturesFrozen)
        ).apply(instance, ExtraMeta::new));
    }

    public static final Codec<PhotoMetadata> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("photo_id").forGetter(PhotoMetadata::photoId),
            PhotoKind.CODEC.fieldOf("kind").forGetter(PhotoMetadata::kind),
            Codec.STRING.fieldOf("title").forGetter(PhotoMetadata::title),
            Codec.STRING.optionalFieldOf("note", "").forGetter(PhotoMetadata::note),
            Codec.STRING.optionalFieldOf("biome_id", "minecraft:plains").forGetter(PhotoMetadata::biomeId),
            ResourceLocation.CODEC.fieldOf("source_dimension").forGetter(PhotoMetadata::sourceDimension),
            Codec.DOUBLE.fieldOf("x").forGetter(PhotoMetadata::x),
            Codec.DOUBLE.fieldOf("y").forGetter(PhotoMetadata::y),
            Codec.DOUBLE.fieldOf("z").forGetter(PhotoMetadata::z),
            Codec.FLOAT.fieldOf("yaw").forGetter(PhotoMetadata::yaw),
            Codec.FLOAT.fieldOf("pitch").forGetter(PhotoMetadata::pitch),
            Codec.LONG.fieldOf("captured_day_time").forGetter(PhotoMetadata::capturedDayTime),
            Codec.FLOAT.optionalFieldOf("rain_level", 0.0f).forGetter(PhotoMetadata::rainLevel),
            Codec.FLOAT.optionalFieldOf("thunder_level", 0.0f).forGetter(PhotoMetadata::thunderLevel),
            ExtraMeta.MAP_CODEC.forGetter(m -> new ExtraMeta(
                    m.capturedEpochMillis(), m.memorySlot(), m.favorite(), m.locked(),
                    m.weatherMode(), m.filter(), m.applyFilterInWorld(),
                    m.capturedMobCount(),
                    m.primaryMobType() != null ? m.primaryMobType() : "",
                    m.primaryMobName() != null ? m.primaryMobName() : "",
                    m.rareSubject(), m.hasReleasableMob(), m.creaturesFrozen()))
    ).apply(instance, (photoId, kind, title, note, biomeId, sourceDimension,
                       x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel, extra) ->
            new PhotoMetadata(
                    photoId, kind, title, note, biomeId, sourceDimension,
                    x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                    extra.capturedEpochMillis(), extra.memorySlot(), extra.favorite(), extra.locked(),
                    extra.weatherMode(), extra.filter(), extra.applyFilterInWorld(),
                    extra.capturedMobCount(), extra.primaryMobType(), extra.primaryMobName(),
                    extra.rareSubject(), extra.hasReleasableMob(), extra.creaturesFrozen()
            )));

    public static final StreamCodec<ByteBuf, PhotoMetadata> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PhotoMetadata decode(ByteBuf buf) {
            UUID photoId = UUIDUtil.STREAM_CODEC.decode(buf);
            PhotoKind kind = PhotoKind.STREAM_CODEC.decode(buf);
            String title = ByteBufCodecs.STRING_UTF8.decode(buf);
            String note = ByteBufCodecs.STRING_UTF8.decode(buf);
            String biomeId = ByteBufCodecs.STRING_UTF8.decode(buf);
            ResourceLocation sourceDimension = ResourceLocation.STREAM_CODEC.decode(buf);
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            long capturedDayTime = buf.readLong();
            float rainLevel = buf.readFloat();
            float thunderLevel = buf.readFloat();
            long capturedEpochMillis = buf.readLong();
            int memorySlot = buf.readInt();
            boolean favorite = buf.readBoolean();
            boolean locked = buf.readBoolean();
            WeatherMode weatherMode = WeatherMode.STREAM_CODEC.decode(buf);
            PhotoFilter filter = PhotoFilter.STREAM_CODEC.decode(buf);
            boolean applyFilterInWorld = buf.readBoolean();
            int capturedMobCount = buf.readInt();
            String primaryMobType = ByteBufCodecs.STRING_UTF8.decode(buf);
            String primaryMobName = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean rareSubject = buf.readBoolean();
            boolean hasReleasableMob = buf.readBoolean();
            boolean creaturesFrozen = buf.readBoolean();
            return new PhotoMetadata(
                    photoId, kind, title, note, biomeId, sourceDimension,
                    x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                    capturedEpochMillis, memorySlot, favorite, locked,
                    weatherMode, filter, applyFilterInWorld,
                    capturedMobCount, primaryMobType, primaryMobName,
                    rareSubject, hasReleasableMob, creaturesFrozen
            );
        }

        @Override
        public void encode(ByteBuf buf, PhotoMetadata value) {
            UUIDUtil.STREAM_CODEC.encode(buf, value.photoId);
            PhotoKind.STREAM_CODEC.encode(buf, value.kind);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.title);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.note);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.biomeId);
            ResourceLocation.STREAM_CODEC.encode(buf, value.sourceDimension);
            buf.writeDouble(value.x);
            buf.writeDouble(value.y);
            buf.writeDouble(value.z);
            buf.writeFloat(value.yaw);
            buf.writeFloat(value.pitch);
            buf.writeLong(value.capturedDayTime);
            buf.writeFloat(value.rainLevel);
            buf.writeFloat(value.thunderLevel);
            buf.writeLong(value.capturedEpochMillis);
            buf.writeInt(value.memorySlot);
            buf.writeBoolean(value.favorite);
            buf.writeBoolean(value.locked);
            WeatherMode.STREAM_CODEC.encode(buf, value.weatherMode);
            PhotoFilter.STREAM_CODEC.encode(buf, value.filter);
            buf.writeBoolean(value.applyFilterInWorld);
            buf.writeInt(value.capturedMobCount);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.primaryMobType != null ? value.primaryMobType : "");
            ByteBufCodecs.STRING_UTF8.encode(buf, value.primaryMobName != null ? value.primaryMobName : "");
            buf.writeBoolean(value.rareSubject);
            buf.writeBoolean(value.hasReleasableMob);
            buf.writeBoolean(value.creaturesFrozen);
        }
    };

    public static final StreamCodec<RegistryFriendlyByteBuf, PhotoMetadata> REGISTRY_STREAM_CODEC =
            STREAM_CODEC.cast();

    public PhotoMetadata withTitleAndNote(String newTitle, String newNote) {
        String safeTitle = newTitle == null ? "" : newTitle.trim();
        if (safeTitle.isEmpty()) {
            safeTitle = this.title;
        }
        String safeNote = newNote == null ? "" : newNote;
        return new PhotoMetadata(
                photoId, kind, safeTitle, safeNote, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, favorite, locked,
                weatherMode, filter, applyFilterInWorld,
                capturedMobCount, primaryMobType, primaryMobName,
                rareSubject, hasReleasableMob, creaturesFrozen
        );
    }

    public PhotoMetadata withMemorySlot(int newMemorySlot) {
        return new PhotoMetadata(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, newMemorySlot, favorite, locked,
                weatherMode, filter, applyFilterInWorld,
                capturedMobCount, primaryMobType, primaryMobName,
                rareSubject, hasReleasableMob, creaturesFrozen
        );
    }

    public PhotoMetadata withFavorite(boolean newFavorite) {
        return new PhotoMetadata(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, newFavorite, locked,
                weatherMode, filter, applyFilterInWorld,
                capturedMobCount, primaryMobType, primaryMobName,
                rareSubject, hasReleasableMob, creaturesFrozen
        );
    }

    public PhotoMetadata toggleFavorite() {
        return withFavorite(!favorite);
    }

    public PhotoMetadata withLocked(boolean newLocked) {
        return new PhotoMetadata(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, favorite, newLocked,
                weatherMode, filter, applyFilterInWorld,
                capturedMobCount, primaryMobType, primaryMobName,
                rareSubject, hasReleasableMob, creaturesFrozen
        );
    }

    public PhotoMetadata toggleLocked() {
        return withLocked(!locked);
    }

    public PhotoMetadata withCreaturesFrozen(boolean newFrozen) {
        return new PhotoMetadata(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, capturedDayTime, rainLevel, thunderLevel,
                capturedEpochMillis, memorySlot, favorite, locked,
                weatherMode, filter, applyFilterInWorld,
                capturedMobCount, primaryMobType, primaryMobName,
                rareSubject, hasReleasableMob, newFrozen
        );
    }

    public PhotoMetadata toggleCreaturesFrozen() {
        return withCreaturesFrozen(!creaturesFrozen);
    }

    public PhotoMetadata withAtmosphere(
            long newDayTime,
            float newRainLevel,
            float newThunderLevel,
            WeatherMode newWeatherMode
    ) {
        return new PhotoMetadata(
                photoId, kind, title, note, biomeId, sourceDimension,
                x, y, z, yaw, pitch, newDayTime, newRainLevel, newThunderLevel,
                capturedEpochMillis, memorySlot, favorite, locked,
                newWeatherMode != null ? newWeatherMode : WeatherMode.AUTO,
                filter, applyFilterInWorld,
                capturedMobCount, primaryMobType, primaryMobName,
                rareSubject, hasReleasableMob, creaturesFrozen
        );
    }
}
