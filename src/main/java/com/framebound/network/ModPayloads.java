package com.framebound.network;

import com.framebound.CameraSettings;
import com.framebound.FrameboundMod;
import com.framebound.PhotoKind;
import com.framebound.WeatherMode;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ModPayloads {
    private ModPayloads() {
    }

    public static void register() {
        // C2S
        PayloadTypeRegistry.serverboundPlay().register(PhotoPart.TYPE, PhotoPart.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PhotoPart.TYPE, PhotoPart.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CapturePhotoPayload.TYPE, CapturePhotoPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestPhotoImagePayload.TYPE, RequestPhotoImagePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EnterFramePhotoPayload.TYPE, EnterFramePhotoPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EnterPhotoPayload.TYPE, EnterPhotoPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ReturnOriginPayload.TYPE, ReturnOriginPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UpdatePhotoNotePayload.TYPE, UpdatePhotoNotePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AlbumManagePayload.TYPE, AlbumManagePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UpdateCameraSettingsPayload.TYPE, UpdateCameraSettingsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UpdateMemoryAtmospherePayload.TYPE, UpdateMemoryAtmospherePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EnterStandPhotoPayload.TYPE, EnterStandPhotoPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UploadPanoramaPayload.TYPE, UploadPanoramaPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestPanoramaPayload.TYPE, RequestPanoramaPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CycleFrameStylePayload.TYPE, CycleFrameStylePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ToggleFramePortalPayload.TYPE, ToggleFramePortalPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ManageViewpointPayload.TYPE, ManageViewpointPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RecallPhotoCreaturePayload.TYPE, RecallPhotoCreaturePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ReleasePhotoCreaturePayload.TYPE, ReleasePhotoCreaturePayload.STREAM_CODEC);

        // S2C
        PayloadTypeRegistry.clientboundPlay().register(PhotoImageDataPayload.TYPE, PhotoImageDataPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MemoryAtmospherePayload.TYPE, MemoryAtmospherePayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ReturnStatusPayload.TYPE, ReturnStatusPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PanoramaDataPayload.TYPE, PanoramaDataPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FrameLivePlayersPayload.TYPE, FrameLivePlayersPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(StartViewpointCapturePayload.TYPE, StartViewpointCapturePayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ViewpointObserversPayload.TYPE, ViewpointObserversPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PhotoSubjectsPayload.TYPE, PhotoSubjectsPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VisualEffectPayload.TYPE, VisualEffectPayload.STREAM_CODEC);
    }

    public record PhotoPart(UUID photoId, int offset, int total, byte[] data) implements CustomPacketPayload {
        public static final Type<PhotoPart> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "photo_part"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PhotoPart> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PhotoPart::photoId,
                ByteBufCodecs.VAR_INT, PhotoPart::offset,
                ByteBufCodecs.VAR_INT, PhotoPart::total,
                ByteBufCodecs.byteArray(PhotoTransfer.CHUNK), PhotoPart::data,
                PhotoPart::new);

        @Override public Type<PhotoPart> type() { return TYPE; }
    }

    public record CapturePhotoPayload(
            UUID photoId,
            PhotoKind kind,
            float yaw,
            float pitch,
            float zoom,
            float verticalFovDegrees,
            int renderDistanceChunks,
            CameraSettings settings,
            byte[] pngBytes,
            int focusedEntityId
    ) implements CustomPacketPayload {
        public CapturePhotoPayload(
                UUID photoId,
                PhotoKind kind,
                float yaw,
                float pitch,
                float zoom,
                float verticalFovDegrees,
                int renderDistanceChunks,
                CameraSettings settings,
                byte[] pngBytes
        ) {
            this(photoId, kind, yaw, pitch, zoom, verticalFovDegrees, renderDistanceChunks, settings, pngBytes, -1);
        }

        public static final Type<CapturePhotoPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "capture_photo"));

        public static final StreamCodec<RegistryFriendlyByteBuf, CapturePhotoPayload> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public CapturePhotoPayload decode(RegistryFriendlyByteBuf buf) {
                UUID photoId = UUIDUtil.STREAM_CODEC.decode(buf);
                PhotoKind kind = PhotoKind.STREAM_CODEC.decode(buf);
                float yaw = buf.readFloat();
                float pitch = buf.readFloat();
                float zoom = buf.readFloat();
                float fov = buf.readFloat();
                int renderDistanceChunks = buf.readVarInt();
                CameraSettings settings = CameraSettings.STREAM_CODEC.decode(buf);
                byte[] pngBytes = ByteBufCodecs.byteArray(524_288).decode(buf);
                int focusedEntityId = buf.readVarInt();
                return new CapturePhotoPayload(photoId, kind, yaw, pitch, zoom, fov, renderDistanceChunks, settings, pngBytes, focusedEntityId);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, CapturePhotoPayload value) {
                UUIDUtil.STREAM_CODEC.encode(buf, value.photoId);
                PhotoKind.STREAM_CODEC.encode(buf, value.kind);
                buf.writeFloat(value.yaw);
                buf.writeFloat(value.pitch);
                buf.writeFloat(value.zoom);
                buf.writeFloat(value.verticalFovDegrees);
                buf.writeVarInt(value.renderDistanceChunks);
                CameraSettings.STREAM_CODEC.encode(buf, value.settings);
                ByteBufCodecs.byteArray(524_288).encode(buf, value.pngBytes);
                buf.writeVarInt(value.focusedEntityId);
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record UpdateCameraSettingsPayload(int handOrdinal, CameraSettings settings) implements CustomPacketPayload {
        public static final Type<UpdateCameraSettingsPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "update_camera_settings"));

        public static final StreamCodec<RegistryFriendlyByteBuf, UpdateCameraSettingsPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UpdateCameraSettingsPayload::handOrdinal,
                CameraSettings.STREAM_CODEC.cast(), UpdateCameraSettingsPayload::settings,
                UpdateCameraSettingsPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PhotoSubjectsPayload(UUID photoId, List<UUID> subjects) implements CustomPacketPayload {
        public static final Type<PhotoSubjectsPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "photo_subjects"));
        public static final StreamCodec<ByteBuf, PhotoSubjectsPayload> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PhotoSubjectsPayload::photoId,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(com.framebound.world.CreatureSnapshotHelper.MAX_SCENE_MOBS)),
                PhotoSubjectsPayload::subjects, PhotoSubjectsPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RequestPhotoImagePayload(UUID photoId) implements CustomPacketPayload {
        public static final Type<RequestPhotoImagePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "request_photo_image"));

        public static final StreamCodec<RegistryFriendlyByteBuf, RequestPhotoImagePayload> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, RequestPhotoImagePayload::photoId,
                RequestPhotoImagePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EnterFramePhotoPayload(int frameEntityId, UUID photoId, boolean walkIn) implements CustomPacketPayload {
        public static final Type<EnterFramePhotoPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "enter_frame_photo"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EnterFramePhotoPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, EnterFramePhotoPayload::frameEntityId,
                UUIDUtil.STREAM_CODEC, EnterFramePhotoPayload::photoId,
                ByteBufCodecs.BOOL, EnterFramePhotoPayload::walkIn, EnterFramePhotoPayload::new);
        @Override public Type<EnterFramePhotoPayload> type() { return TYPE; }
    }

    public record EnterPhotoPayload(boolean fromAlbum, int handOrdinal, UUID photoId) implements CustomPacketPayload {
        public static final Type<EnterPhotoPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "enter_photo"));

        public static final StreamCodec<RegistryFriendlyByteBuf, EnterPhotoPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, EnterPhotoPayload::fromAlbum,
                ByteBufCodecs.VAR_INT, EnterPhotoPayload::handOrdinal,
                UUIDUtil.STREAM_CODEC, EnterPhotoPayload::photoId,
                EnterPhotoPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ReturnOriginPayload() implements CustomPacketPayload {
        public static final Type<ReturnOriginPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "return_origin"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ReturnOriginPayload> STREAM_CODEC =
                StreamCodec.unit(new ReturnOriginPayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record UpdatePhotoNotePayload(
            boolean fromAlbum,
            int handOrdinal,
            UUID photoId,
            String title,
            String note
    ) implements CustomPacketPayload {
        public static final Type<UpdatePhotoNotePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "update_photo_note"));

        public static final StreamCodec<RegistryFriendlyByteBuf, UpdatePhotoNotePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, UpdatePhotoNotePayload::fromAlbum,
                ByteBufCodecs.VAR_INT, UpdatePhotoNotePayload::handOrdinal,
                UUIDUtil.STREAM_CODEC, UpdatePhotoNotePayload::photoId,
                ByteBufCodecs.STRING_UTF8, UpdatePhotoNotePayload::title,
                ByteBufCodecs.STRING_UTF8, UpdatePhotoNotePayload::note,
                UpdatePhotoNotePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public enum AlbumAction {
        EXTRACT,
        DELETE,
        IMPORT_ALL,
        TOGGLE_FAVORITE,
        TOGGLE_LOCK,
        RESET_MEMORY,
        TOGGLE_CREATURE_FREEZE;

        public static final StreamCodec<ByteBuf, AlbumAction> STREAM_CODEC = ByteBufCodecs.idMapper(
                i -> values()[Math.floorMod(i, values().length)],
                AlbumAction::ordinal
        );
    }

    public record AlbumManagePayload(
            int handOrdinal,
            AlbumAction action,
            UUID photoId
    ) implements CustomPacketPayload {
        public static final Type<AlbumManagePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "album_manage"));

        public static final StreamCodec<RegistryFriendlyByteBuf, AlbumManagePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, AlbumManagePayload::handOrdinal,
                AlbumAction.STREAM_CODEC, AlbumManagePayload::action,
                UUIDUtil.STREAM_CODEC, AlbumManagePayload::photoId,
                AlbumManagePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record UpdateMemoryAtmospherePayload(
            int handOrdinal,
            UUID photoId,
            long dayTime,
            WeatherMode weatherMode
    ) implements CustomPacketPayload {
        public static final Type<UpdateMemoryAtmospherePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "update_memory_atmosphere"));

        public static final StreamCodec<RegistryFriendlyByteBuf, UpdateMemoryAtmospherePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UpdateMemoryAtmospherePayload::handOrdinal,
                UUIDUtil.STREAM_CODEC, UpdateMemoryAtmospherePayload::photoId,
                ByteBufCodecs.VAR_LONG, UpdateMemoryAtmospherePayload::dayTime,
                WeatherMode.STREAM_CODEC.cast(), UpdateMemoryAtmospherePayload::weatherMode,
                UpdateMemoryAtmospherePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EnterStandPhotoPayload(BlockPos standPos, UUID photoId) implements CustomPacketPayload {
        public static final Type<EnterStandPhotoPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "enter_stand_photo"));

        public static final StreamCodec<RegistryFriendlyByteBuf, EnterStandPhotoPayload> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, EnterStandPhotoPayload::standPos,
                UUIDUtil.STREAM_CODEC, EnterStandPhotoPayload::photoId,
                EnterStandPhotoPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PhotoImageDataPayload(UUID photoId, byte[] pngBytes) implements CustomPacketPayload {
        public static final Type<PhotoImageDataPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "photo_image_data"));

        public static final StreamCodec<RegistryFriendlyByteBuf, PhotoImageDataPayload> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PhotoImageDataPayload::photoId,
                ByteBufCodecs.byteArray(524_288), PhotoImageDataPayload::pngBytes,
                PhotoImageDataPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record UploadPanoramaPayload(UUID photoId, byte[] panoPngBytes, byte[] depthBytes)
            implements CustomPacketPayload {
        public static final Type<UploadPanoramaPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "upload_panorama"));

        public static final StreamCodec<RegistryFriendlyByteBuf, UploadPanoramaPayload> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, UploadPanoramaPayload::photoId,
                ByteBufCodecs.byteArray(524_288), UploadPanoramaPayload::panoPngBytes,
                ByteBufCodecs.byteArray(32_768), UploadPanoramaPayload::depthBytes,
                UploadPanoramaPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RequestPanoramaPayload(UUID photoId) implements CustomPacketPayload {
        public static final Type<RequestPanoramaPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "request_panorama"));

        public static final StreamCodec<RegistryFriendlyByteBuf, RequestPanoramaPayload> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, RequestPanoramaPayload::photoId,
                RequestPanoramaPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ToggleFramePortalPayload(int entityId) implements CustomPacketPayload {
        public static final Type<ToggleFramePortalPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "toggle_frame_portal"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ToggleFramePortalPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ToggleFramePortalPayload::entityId,
                ToggleFramePortalPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record CycleFrameStylePayload(int entityId) implements CustomPacketPayload {
        public static final Type<CycleFrameStylePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "cycle_frame_style"));

        public static final StreamCodec<RegistryFriendlyByteBuf, CycleFrameStylePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CycleFrameStylePayload::entityId,
                CycleFrameStylePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PanoramaDataPayload(UUID photoId, byte[] panoPngBytes, byte[] depthBytes)
            implements CustomPacketPayload {
        public static final Type<PanoramaDataPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "panorama_data"));

        public static final StreamCodec<RegistryFriendlyByteBuf, PanoramaDataPayload> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PanoramaDataPayload::photoId,
                ByteBufCodecs.byteArray(524_288), PanoramaDataPayload::panoPngBytes,
                ByteBufCodecs.byteArray(32_768), PanoramaDataPayload::depthBytes,
                PanoramaDataPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record LivePlayerState(
            UUID playerId,
            String name,
            float relRight,
            float relUp,
            float relForward,
            float relBodyYaw,
            float relHeadYaw,
            float headPitch,
            float walkPos,
            float walkSpeed,
            byte flags
    ) {
        public static final int FLAG_CROUCHING = 1;
        public static final int FLAG_SWIM_OR_FLY = 2;
        public static final int FLAG_SPRINTING = 4;

        public static void encode(RegistryFriendlyByteBuf buf, LivePlayerState s) {
            UUIDUtil.STREAM_CODEC.encode(buf, s.playerId);
            ByteBufCodecs.STRING_UTF8.encode(buf, s.name != null ? s.name : "");
            buf.writeFloat(s.relRight);
            buf.writeFloat(s.relUp);
            buf.writeFloat(s.relForward);
            buf.writeFloat(s.relBodyYaw);
            buf.writeFloat(s.relHeadYaw);
            buf.writeFloat(s.headPitch);
            buf.writeFloat(s.walkPos);
            buf.writeFloat(s.walkSpeed);
            buf.writeByte(s.flags);
        }

        public static LivePlayerState decode(RegistryFriendlyByteBuf buf) {
            return new LivePlayerState(
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readByte()
            );
        }
    }

    public record FrameLivePlayersPayload(
            int frameEntityId,
            UUID activePanoramaId,
            boolean trackingActive,
            List<LivePlayerState> players
    ) implements CustomPacketPayload {
        public static final Type<FrameLivePlayersPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "frame_live_players"));

        public static final StreamCodec<RegistryFriendlyByteBuf, FrameLivePlayersPayload> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public FrameLivePlayersPayload decode(RegistryFriendlyByteBuf buf) {
                int entityId = buf.readVarInt();
                UUID panoId = UUIDUtil.STREAM_CODEC.decode(buf);
                boolean tracking = buf.readBoolean();
                int count = Math.min(32, Math.max(0, buf.readVarInt()));
                List<LivePlayerState> list = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    list.add(LivePlayerState.decode(buf));
                }
                return new FrameLivePlayersPayload(entityId, panoId, tracking, list);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, FrameLivePlayersPayload value) {
                buf.writeVarInt(value.frameEntityId);
                UUIDUtil.STREAM_CODEC.encode(buf, value.activePanoramaId != null
                        ? value.activePanoramaId : MemoryAtmospherePayload.EMPTY_UUID);
                buf.writeBoolean(value.trackingActive);
                List<LivePlayerState> list = value.players != null ? value.players : List.of();
                int count = Math.min(32, list.size());
                buf.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    LivePlayerState.encode(buf, list.get(i));
                }
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ReleasePhotoCreaturePayload(
            boolean fromAlbum,
            int handOrdinal,
            UUID photoId
    ) implements CustomPacketPayload {
        public static final Type<ReleasePhotoCreaturePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "release_photo_creature"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ReleasePhotoCreaturePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ReleasePhotoCreaturePayload::fromAlbum,
                ByteBufCodecs.VAR_INT, ReleasePhotoCreaturePayload::handOrdinal,
                UUIDUtil.STREAM_CODEC, ReleasePhotoCreaturePayload::photoId,
                ReleasePhotoCreaturePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RecallPhotoCreaturePayload(
            boolean fromAlbum,
            int handOrdinal,
            UUID photoId
    ) implements CustomPacketPayload {
        public static final Type<RecallPhotoCreaturePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "recall_photo_creature"));

        public static final StreamCodec<RegistryFriendlyByteBuf, RecallPhotoCreaturePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, RecallPhotoCreaturePayload::fromAlbum,
                ByteBufCodecs.VAR_INT, RecallPhotoCreaturePayload::handOrdinal,
                UUIDUtil.STREAM_CODEC, RecallPhotoCreaturePayload::photoId,
                RecallPhotoCreaturePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public enum ViewpointAction {
        MOVE_ORIGIN,
        ADD_CAMERA,
        CYCLE_VISIBILITY;

        public static final StreamCodec<ByteBuf, ViewpointAction> STREAM_CODEC = ByteBufCodecs.idMapper(
                i -> values()[Math.floorMod(i, values().length)],
                ViewpointAction::ordinal
        );
    }

    public record ManageViewpointPayload(
            ViewpointAction action,
            UUID viewpointId,
            double x,
            double y,
            double z,
            float yaw
    ) implements CustomPacketPayload {
        public static final Type<ManageViewpointPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "manage_viewpoint"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ManageViewpointPayload> STREAM_CODEC = StreamCodec.composite(
                ViewpointAction.STREAM_CODEC.cast(), ManageViewpointPayload::action,
                UUIDUtil.STREAM_CODEC, ManageViewpointPayload::viewpointId,
                ByteBufCodecs.DOUBLE, ManageViewpointPayload::x,
                ByteBufCodecs.DOUBLE, ManageViewpointPayload::y,
                ByteBufCodecs.DOUBLE, ManageViewpointPayload::z,
                ByteBufCodecs.FLOAT, ManageViewpointPayload::yaw,
                ManageViewpointPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record StartViewpointCapturePayload(
            UUID panoramaId,
            float captureYaw,
            double eyeX,
            double eyeY,
            double eyeZ
    ) implements CustomPacketPayload {
        public static final Type<StartViewpointCapturePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "start_viewpoint_capture"));

        public static final StreamCodec<RegistryFriendlyByteBuf, StartViewpointCapturePayload> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, StartViewpointCapturePayload::panoramaId,
                ByteBufCodecs.FLOAT, StartViewpointCapturePayload::captureYaw,
                ByteBufCodecs.DOUBLE, StartViewpointCapturePayload::eyeX,
                ByteBufCodecs.DOUBLE, StartViewpointCapturePayload::eyeY,
                ByteBufCodecs.DOUBLE, StartViewpointCapturePayload::eyeZ,
                StartViewpointCapturePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ViewpointObserversPayload(
            UUID originViewpointId,
            List<LivePlayerState> observers
    ) implements CustomPacketPayload {
        public static final Type<ViewpointObserversPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "viewpoint_observers"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ViewpointObserversPayload> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public ViewpointObserversPayload decode(RegistryFriendlyByteBuf buf) {
                UUID originId = UUIDUtil.STREAM_CODEC.decode(buf);
                int count = Math.min(32, Math.max(0, buf.readVarInt()));
                List<LivePlayerState> list = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    list.add(LivePlayerState.decode(buf));
                }
                return new ViewpointObserversPayload(originId, list);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, ViewpointObserversPayload value) {
                UUIDUtil.STREAM_CODEC.encode(buf, value.originViewpointId != null
                        ? value.originViewpointId : MemoryAtmospherePayload.EMPTY_UUID);
                List<LivePlayerState> list = value.observers != null ? value.observers : List.of();
                int count = Math.min(32, list.size());
                buf.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    LivePlayerState.encode(buf, list.get(i));
                }
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public enum VisualEffectKind {
        ENTER_PAINTING,
        RETURN_ORIGIN,
        FRAME_RIPPLE,
        CAPTURE_WAVE,
        CREATURE_SUMMON;

        public static final StreamCodec<ByteBuf, VisualEffectKind> STREAM_CODEC = ByteBufCodecs.idMapper(
                i -> values()[Math.floorMod(i, values().length)],
                VisualEffectKind::ordinal
        );
    }

    public record VisualEffectPayload(
            VisualEffectKind kind,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            float param1,
            float param2,
            int entityId,
            int accentRgb
    ) implements CustomPacketPayload {
        public static final Type<VisualEffectPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "visual_effect"));

        public static final StreamCodec<RegistryFriendlyByteBuf, VisualEffectPayload> STREAM_CODEC =
                new StreamCodec<>() {
                    @Override
                    public VisualEffectPayload decode(RegistryFriendlyByteBuf buf) {
                        VisualEffectKind kind = VisualEffectKind.STREAM_CODEC.decode(buf);
                        double x = buf.readDouble();
                        double y = buf.readDouble();
                        double z = buf.readDouble();
                        float yaw = buf.readFloat();
                        float pitch = buf.readFloat();
                        float param1 = buf.readFloat();
                        float param2 = buf.readFloat();
                        int entityId = buf.readVarInt();
                        int accentRgb = buf.readInt();
                        return new VisualEffectPayload(kind, x, y, z, yaw, pitch, param1, param2, entityId, accentRgb);
                    }

                    @Override
                    public void encode(RegistryFriendlyByteBuf buf, VisualEffectPayload value) {
                        VisualEffectKind.STREAM_CODEC.encode(buf, value.kind != null ? value.kind : VisualEffectKind.ENTER_PAINTING);
                        buf.writeDouble(value.x);
                        buf.writeDouble(value.y);
                        buf.writeDouble(value.z);
                        buf.writeFloat(value.yaw);
                        buf.writeFloat(value.pitch);
                        buf.writeFloat(value.param1);
                        buf.writeFloat(value.param2);
                        buf.writeVarInt(value.entityId);
                        buf.writeInt(value.accentRgb);
                    }
                };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
