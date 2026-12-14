package com.framebound.network;

import com.framebound.FrameboundMod;
import com.framebound.ModDataComponents;
import com.framebound.ModItems;
import com.framebound.PhotoFilter;
import com.framebound.PhotoKind;
import com.framebound.PhotoMetadata;
import com.framebound.WeatherMode;
import com.framebound.block.AlbumStandBlockEntity;
import com.framebound.entity.PhotoFrameEntity;
import com.framebound.item.TravelerAlbumItem;
import com.framebound.world.FrameboundSavedData;
import com.framebound.world.MemorySnapshotBackup;
import com.framebound.world.MemorySnapshotBuilder;
import com.framebound.world.PaintingCreatureManager;
import com.framebound.world.PaintingViewpointManager;
import com.framebound.world.PhotoImageStorage;
import com.framebound.world.PhotoPanoramaStorage;
import com.framebound.world.PhotoTravelService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class ServerPacketHandlers {
    private static final java.util.Map<ServerPlayer, PhotoTransfer> UPLOADS = new java.util.WeakHashMap<>();

    private ServerPacketHandlers() {
    }

    public static void register() {
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> UPLOADS.remove(handler.player));
        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.PhotoPart.TYPE, (part, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> UPLOADS.computeIfAbsent(player, key -> new PhotoTransfer())
                    .append(part.photoId(), part.offset(), part.total(), part.data()));
        });
        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.CapturePhotoPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleCapture(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.RequestPhotoImagePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleRequestImage(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.EnterFramePhotoPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    ServerPlayer player = context.player();
                    if (!player.isAlive() || player.isSpectator()
                            || !(player.serverLevel().getEntity(payload.frameEntityId()) instanceof PhotoFrameEntity frame)
                            || !frame.isAlive() || frame.isBridgePortal() || player.distanceToSqr(frame)>64) return;
                    PhotoMetadata photo = frame.getPhotoMetadata();
                    if (photo == null || !photo.photoId().equals(payload.photoId())) return;
                    boolean step = payload.walkIn() && !player.isShiftKeyDown()
                            && frame.getBoundingBox().inflate(.85).intersects(player.getBoundingBox());
                    PhotoTravelService.enterPhotoFromFrame(player, photo, frame, step);
                }));

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.EnterPhotoPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleEnterPhoto(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.ReturnOriginPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> PhotoTravelService.returnToOrigin(
                    player,
                    Component.translatable("message.framebound.returned_origin").withStyle(ChatFormatting.GREEN)
            ));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.UpdatePhotoNotePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleUpdateNote(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.AlbumManagePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleAlbumManage(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.UpdateCameraSettingsPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleUpdateCameraSettings(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.UpdateMemoryAtmospherePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleUpdateMemoryAtmosphere(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.EnterStandPhotoPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleEnterStandPhoto(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.UploadPanoramaPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleUploadPanorama(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.RequestPanoramaPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleRequestPanorama(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.CycleFrameStylePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> {
                if (!(player.serverLevel().getEntity(payload.entityId()) instanceof PhotoFrameEntity frame)
                        || frame.isBridgePortal() || player.isSpectator() || !player.mayBuild()
                        || !player.canInteractWithEntity(frame, 0) || !player.hasLineOfSight(frame)
                        || !player.serverLevel().mayInteract(player, frame.blockPosition())) return;
                var next = frame.getFrameStyle().next();
                frame.setFrameStyle(next);
                frame.playSound(SoundEvents.ITEM_FRAME_ROTATE_ITEM, .65f, 1.15f);
                player.displayClientMessage(Component.translatable("message.framebound.frame_style",
                        Component.translatable(next.key())).withStyle(ChatFormatting.GOLD), true);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.ToggleFramePortalPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleToggleFramePortal(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.ManageViewpointPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleManageViewpoint(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.ReleasePhotoCreaturePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handlePhotoCreature(player, payload, false));
        });
        ServerPlayNetworking.registerGlobalReceiver(ModPayloads.RecallPhotoCreaturePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            var request = new ModPayloads.ReleasePhotoCreaturePayload(payload.fromAlbum(), payload.handOrdinal(), payload.photoId());
            context.server().execute(() -> handlePhotoCreature(player, request, true));
        });
    }

    private static void handleCapture(ServerPlayer player, ModPayloads.CapturePhotoPayload payload) {
        PhotoTransfer transfer = UPLOADS.remove(player);
        byte[] png = transfer == null ? payload.pngBytes() : transfer.finish(payload.photoId(), payload.pngBytes());
        if (player.serverLevel().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            player.displayClientMessage(
                    Component.translatable("message.framebound.cannot_capture_in_memory").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }
        if (!PhotoImageStorage.isValidPhoto(png)) {
            player.displayClientMessage(Component.translatable("message.framebound.capture_failed").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!PhotoImageStorage.saveImage(player.server, payload.photoId(), png)) {
            player.displayClientMessage(Component.translatable("message.framebound.capture_failed").withStyle(ChatFormatting.RED), true);
            return;
        }

        ServerLevel level = player.serverLevel();
        String biomeId = level.getBiome(player.blockPosition())
                .unwrapKey()
                .map(k -> k.location().toString())
                .orElse("minecraft:plains");
        ResourceLocation dimId = level.dimension().location();
        long rawDayTime = level.getDayTime();
        float rain = level.getRainLevel(1.0f);
        float thunder = level.getThunderLevel(1.0f);
        String defaultTitle = buildDefaultTitle(biomeId, rawDayTime);

        long capturedDayTime = rawDayTime;
        float capturedRain = rain;
        float capturedThunder = thunder;
        if (level.dimension().equals(net.minecraft.world.level.Level.END)) {
            capturedDayTime = 18000L;
            capturedRain = 0.0f;
            capturedThunder = 0.0f;
        } else if (level.dimension().equals(net.minecraft.world.level.Level.NETHER)) {
            capturedDayTime = 18000L;
            capturedRain = 0.0f;
            capturedThunder = 0.0f;
        }

        int memorySlot = -1;
        PaintingCreatureManager.CaptureSummary creatureSummary = PaintingCreatureManager.CaptureSummary.EMPTY;
        if (payload.kind().isMemorySlice()) {
            FrameboundSavedData.MemorySlotData slotData = MemorySnapshotBuilder.createSnapshot(
                    player,
                    payload.photoId(),
                    defaultTitle,
                    "",
                    biomeId,
                    payload.yaw(),
                    payload.pitch(),
                    payload.zoom(),
                    payload.verticalFovDegrees(),
                    payload.renderDistanceChunks(),
                    payload.settings(),
                    capturedDayTime,
                    capturedRain,
                    capturedThunder
            );
            memorySlot = slotData.slotIndex;
            creatureSummary = PaintingCreatureManager.captureFromWorld(
                    player, slotData, payload.photoId(), payload.focusedEntityId(), payload.kind() == PhotoKind.LIVING);
            if (payload.kind() == PhotoKind.LIVING) {
                if (creatureSummary.hasReleasableMob() && !creatureSummary.primaryMobName().isBlank()) {
                    long day = (rawDayTime / 24000L) + 1;
                    defaultTitle = "Day " + day + " · " + creatureSummary.primaryMobName();
                    slotData.title = defaultTitle;
                    FrameboundSavedData.get(player.server).setDirty();
                }
            }
        }

        PhotoFilter filter = payload.settings() != null ? payload.settings().filter() : PhotoFilter.NONE;
        boolean applyFilterInWorld = payload.settings() == null || payload.settings().applyFilterInWorld();

        PhotoMetadata metadata = new PhotoMetadata(
                payload.photoId(),
                payload.kind(),
                defaultTitle,
                "",
                biomeId,
                dimId,
                player.getX(),
                player.getY(),
                player.getZ(),
                payload.yaw(),
                payload.pitch(),
                capturedDayTime,
                capturedRain,
                capturedThunder,
                System.currentTimeMillis(),
                memorySlot,
                false,
                false,
                WeatherMode.AUTO,
                filter,
                applyFilterInWorld,
                creatureSummary.capturedCount(),
                creatureSummary.primaryMobType(),
                creatureSummary.primaryMobName(),
                creatureSummary.rareSubject(),
                creatureSummary.hasReleasableMob(),
                false
        );

        if (payload.kind() == PhotoKind.LIVING && ServerPlayNetworking.canSend(player, ModPayloads.PhotoSubjectsPayload.TYPE)) {
            ServerPlayNetworking.send(player, new ModPayloads.PhotoSubjectsPayload(payload.photoId(), creatureSummary.subjects()));
        }
        ItemStack albumStack = findFirstAlbum(player);
        if (!albumStack.isEmpty()) {
            TravelerAlbumItem.addPhoto(albumStack, metadata);
            if (creatureSummary.hasReleasableMob()) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.captured_creature_releasable",
                                        creatureSummary.primaryMobName())
                                .withStyle(ChatFormatting.GREEN),
                        true
                );
            } else {
                player.displayClientMessage(
                        Component.translatable("message.framebound.captured_to_album",
                                Component.translatable(payload.kind().translationKey()),
                                defaultTitle)
                                .withStyle(payload.kind().chatColor()),
                        true
                );
            }
        } else {
            ItemStack photoStack = new ItemStack(ModItems.PHOTO);
            photoStack.set(ModDataComponents.PHOTO_DATA, metadata);
            if (!player.getInventory().add(photoStack)) {
                player.drop(photoStack, false);
            }
            if (creatureSummary.hasReleasableMob()) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.captured_creature_releasable",
                                        creatureSummary.primaryMobName())
                                .withStyle(ChatFormatting.GREEN),
                        true
                );
            } else {
                player.displayClientMessage(
                        Component.translatable("message.framebound.captured_as_item",
                                Component.translatable(payload.kind().translationKey()),
                                defaultTitle)
                                .withStyle(payload.kind().chatColor()),
                        true
                );
            }
        }
    }

    private static void handleRequestImage(ServerPlayer player, ModPayloads.RequestPhotoImagePayload payload) {
        PhotoImageStorage.loadImage(player.server, payload.photoId())
                .ifPresent(bytes -> {
                    if (bytes.length > PhotoTransfer.CHUNK && !ServerPlayNetworking.canSend(player, ModPayloads.PhotoPart.TYPE)) {
                        if (bytes.length <= 524_288)
                            ServerPlayNetworking.send(player, new ModPayloads.PhotoImageDataPayload(payload.photoId(), bytes));
                        return;
                    }
                    byte[] tail = PhotoTransfer.split(bytes, (offset, part) -> ServerPlayNetworking.send(player,
                            new ModPayloads.PhotoPart(payload.photoId(), offset, bytes.length, part)));
                    ServerPlayNetworking.send(player, new ModPayloads.PhotoImageDataPayload(payload.photoId(), tail));
                });
    }

    private static void handleEnterPhoto(ServerPlayer player, ModPayloads.EnterPhotoPayload payload) {
        InteractionHand hand = payload.handOrdinal() == InteractionHand.OFF_HAND.ordinal()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);

        Optional<PhotoMetadata> target = Optional.empty();
        if (payload.fromAlbum() && stack.is(ModItems.TRAVELER_ALBUM)) {
            target = TravelerAlbumItem.getPhotos(stack).stream()
                    .filter(p -> p.photoId().equals(payload.photoId()))
                    .findFirst();
        } else if (!payload.fromAlbum() && stack.is(ModItems.PHOTO)) {
            PhotoMetadata data = stack.get(ModDataComponents.PHOTO_DATA);
            if (data != null && data.photoId().equals(payload.photoId())) {
                target = Optional.of(data);
            }
        }

        target.ifPresent(photo -> PhotoTravelService.enterPhoto(player, photo));
    }

    private static void handleUpdateNote(ServerPlayer player, ModPayloads.UpdatePhotoNotePayload payload) {
        InteractionHand hand = payload.handOrdinal() == InteractionHand.OFF_HAND.ordinal()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);

        String trimmedTitle = payload.title().length() > 36 ? payload.title().substring(0, 36) : payload.title();
        String trimmedNote = payload.note().length() > 120 ? payload.note().substring(0, 120) : payload.note();

        if (payload.fromAlbum() && stack.is(ModItems.TRAVELER_ALBUM)) {
            List<PhotoMetadata> photos = new ArrayList<>(TravelerAlbumItem.getPhotos(stack));
            for (int i = 0; i < photos.size(); i++) {
                PhotoMetadata existing = photos.get(i);
                if (existing.photoId().equals(payload.photoId())) {
                    PhotoMetadata updated = existing.withTitleAndNote(trimmedTitle, trimmedNote);
                    photos.set(i, updated);
                    stack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));
                    syncSlotTitle(player, updated);
                    break;
                }
            }
        } else if (!payload.fromAlbum() && stack.is(ModItems.PHOTO)) {
            PhotoMetadata existing = stack.get(ModDataComponents.PHOTO_DATA);
            if (existing != null && existing.photoId().equals(payload.photoId())) {
                PhotoMetadata updated = existing.withTitleAndNote(trimmedTitle, trimmedNote);
                stack.set(ModDataComponents.PHOTO_DATA, updated);
                syncSlotTitle(player, updated);
            }
        }
    }

    private static void handleAlbumManage(ServerPlayer player, ModPayloads.AlbumManagePayload payload) {
        InteractionHand hand = payload.handOrdinal() == InteractionHand.OFF_HAND.ordinal()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack albumStack = player.getItemInHand(hand);
        if (!albumStack.is(ModItems.TRAVELER_ALBUM)) {
            return;
        }

        List<PhotoMetadata> photos = new ArrayList<>(TravelerAlbumItem.getPhotos(albumStack));
        switch (payload.action()) {
            case EXTRACT -> {
                for (int i = 0; i < photos.size(); i++) {
                    if (photos.get(i).photoId().equals(payload.photoId())) {
                        PhotoMetadata extracted = photos.remove(i);
                        albumStack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));
                        ItemStack photoItem = new ItemStack(ModItems.PHOTO);
                        photoItem.set(ModDataComponents.PHOTO_DATA, extracted);
                        if (!player.getInventory().add(photoItem)) {
                            player.drop(photoItem, false);
                        }
                        break;
                    }
                }
            }
            case DELETE -> {
                photos.removeIf(p -> p.photoId().equals(payload.photoId()));
                albumStack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));
            }
            case TOGGLE_FAVORITE -> {
                for (int i = 0; i < photos.size(); i++) {
                    PhotoMetadata existing = photos.get(i);
                    if (existing.photoId().equals(payload.photoId())) {
                        photos.set(i, existing.toggleFavorite());
                        albumStack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));
                        break;
                    }
                }
            }
            case TOGGLE_LOCK -> {
                for (int i = 0; i < photos.size(); i++) {
                    PhotoMetadata existing = photos.get(i);
                    if (existing.photoId().equals(payload.photoId())) {
                        if (!existing.kind().isMemorySlice() || existing.memorySlot() < 0) {
                            break;
                        }
                        PhotoMetadata updated = existing.toggleLocked();
                        photos.set(i, updated);
                        albumStack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));

                        FrameboundSavedData data = FrameboundSavedData.get(player.server);
                        data.getMemorySlot(existing.memorySlot()).ifPresent(slot -> {
                            slot.locked = updated.locked();
                            data.setDirty();
                            PaintingCreatureManager.updateSlotState(player.server, slot);
                            PhotoTravelService.broadcastSlotAtmosphere(player.server, slot);
                        });
                        player.displayClientMessage(
                                Component.translatable(updated.locked()
                                                ? "message.framebound.memory_lock_enabled"
                                                : "message.framebound.memory_lock_disabled")
                                        .withStyle(updated.locked() ? ChatFormatting.GOLD : ChatFormatting.GREEN),
                                true
                        );
                        break;
                    }
                }
            }
            case RESET_MEMORY -> {
                for (PhotoMetadata existing : photos) {
                    if (existing.photoId().equals(payload.photoId())) {
                        if (!existing.kind().isMemorySlice() || existing.memorySlot() < 0) {
                            player.displayClientMessage(
                                    Component.translatable("message.framebound.memory_missing").withStyle(ChatFormatting.RED),
                                    true
                            );
                            break;
                        }
                        FrameboundSavedData data = FrameboundSavedData.get(player.server);
                        Optional<FrameboundSavedData.MemorySlotData> slotOpt = data.getMemorySlot(existing.memorySlot());
                        if (slotOpt.isEmpty()) {
                            player.displayClientMessage(
                                    Component.translatable("message.framebound.memory_missing").withStyle(ChatFormatting.RED),
                                    true
                            );
                        } else {
                            MemorySnapshotBackup.restoreSlotBackup(player.server, slotOpt.get(), player);
                        }
                        break;
                    }
                }
            }
            case IMPORT_ALL -> {
                int imported = 0;
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    ItemStack invStack = player.getInventory().getItem(i);
                    if (invStack.is(ModItems.PHOTO)) {
                        PhotoMetadata data = invStack.get(ModDataComponents.PHOTO_DATA);
                        if (data != null) {
                            photos.add(data);
                            invStack.shrink(1);
                            imported++;
                        }
                    }
                }
                if (imported > 0) {
                    albumStack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));
                    player.displayClientMessage(
                            Component.translatable("message.framebound.imported_photos", imported).withStyle(ChatFormatting.AQUA),
                            true
                    );
                }
            }
            case TOGGLE_CREATURE_FREEZE -> {
                for (int i = 0; i < photos.size(); i++) {
                    PhotoMetadata existing = photos.get(i);
                    if (existing.photoId().equals(payload.photoId())) {
                        if (!existing.kind().isMemorySlice() || existing.memorySlot() < 0) {
                            break;
                        }
                        PhotoMetadata updated = existing.toggleCreaturesFrozen();
                        photos.set(i, updated);
                        albumStack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));

                        FrameboundSavedData data = FrameboundSavedData.get(player.server);
                        data.getMemorySlot(existing.memorySlot()).ifPresent(slot -> {
                            slot.creaturesFrozen = updated.creaturesFrozen();
                            data.setDirty();
                            PaintingCreatureManager.updateSlotFrozenState(player.server, slot);
                        });
                        player.displayClientMessage(
                                Component.translatable(updated.creaturesFrozen()
                                                ? "message.framebound.creatures_frozen_on"
                                                : "message.framebound.creatures_frozen_off")
                                        .withStyle(updated.creaturesFrozen() ? ChatFormatting.AQUA : ChatFormatting.GREEN),
                                true
                        );
                        break;
                    }
                }
            }
        }
    }

    private static void handleUpdateCameraSettings(ServerPlayer player, ModPayloads.UpdateCameraSettingsPayload payload) {
        InteractionHand hand = payload.handOrdinal() == InteractionHand.OFF_HAND.ordinal()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);
        if (stack.is(ModItems.CAMERA)) {
            stack.set(ModDataComponents.CAMERA_SETTINGS, payload.settings().sanitized());
        }
    }

    private static void handleEnterStandPhoto(ServerPlayer player, ModPayloads.EnterStandPhotoPayload payload) {
        if (player.distanceToSqr(payload.standPos().getX() + 0.5, payload.standPos().getY() + 0.5, payload.standPos().getZ() + 0.5) > 64.0) {
            return;
        }
        if (player.serverLevel().getBlockEntity(payload.standPos()) instanceof AlbumStandBlockEntity stand && stand.hasAlbum()) {
            stand.getPhotos().stream()
                    .filter(p -> p.photoId().equals(payload.photoId()))
                    .findFirst()
                    .ifPresent(photo -> PhotoTravelService.enterPhoto(player, photo));
        }
    }

    private static void handleUploadPanorama(ServerPlayer player, ModPayloads.UploadPanoramaPayload payload) {
        if (!PhotoImageStorage.isValidPng(payload.panoPngBytes())) {
            return;
        }
        byte[] depthBytes = payload.depthBytes() != null ? payload.depthBytes() : new byte[0];
        if (depthBytes.length > PhotoPanoramaStorage.MAX_DEPTH_BYTES) {
            return;
        }
        // Only allow uploading panoramas for photos either captured recently (missing image or in memory slot)
        // or matching an existing photo file / memory slot.
        if (PhotoPanoramaStorage.savePanorama(player.server, payload.photoId(), payload.panoPngBytes(), depthBytes)) {
            ModPayloads.PanoramaDataPayload broadcast = new ModPayloads.PanoramaDataPayload(
                    payload.photoId(), payload.panoPngBytes(), depthBytes);
            for (ServerPlayer online : player.server.getPlayerList().getPlayers()) {
                ServerPlayNetworking.send(online, broadcast);
            }
            if (player.serverLevel().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.panorama_refreshed").withStyle(ChatFormatting.AQUA),
                        true
                );
            }
        }
    }

    private static void handleRequestPanorama(ServerPlayer player, ModPayloads.RequestPanoramaPayload payload) {
        Optional<byte[]> panoOpt = PhotoPanoramaStorage.loadPanoramaPng(player.server, payload.photoId());
        if (panoOpt.isPresent()) {
            byte[] depth = PhotoPanoramaStorage.loadDepthBytes(player.server, payload.photoId());
            ServerPlayNetworking.send(player, new ModPayloads.PanoramaDataPayload(
                    payload.photoId(), panoOpt.get(), depth));
        } else {
            // Empty response informs client not to keep re-requesting legacy photos
            ServerPlayNetworking.send(player, new ModPayloads.PanoramaDataPayload(
                    payload.photoId(), new byte[0], new byte[0]));
        }
    }

    private static void handleToggleFramePortal(ServerPlayer player, ModPayloads.ToggleFramePortalPayload payload) {
        Entity target = player.serverLevel().getEntity(payload.entityId());
        if (!(target instanceof PhotoFrameEntity frame) || frame.distanceToSqr(player) > 64.0) {
            return;
        }
        if (frame.getPhotoMetadata() == null) {
            return;
        }
        int mode = frame.cyclePortalMode();
        frame.level().playSound(null, frame.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.BLOCKS, 0.7f, mode == 0 ? 0.9f : (mode == 1 ? 1.25f : 1.45f));
        String msgKey = switch (mode) {
            case 1 -> "message.framebound.frame_portal_on";
            case 2 -> "message.framebound.frame_portal_track_on";
            default -> "message.framebound.frame_portal_off";
        };
        ChatFormatting color = switch (mode) {
            case 1 -> ChatFormatting.AQUA;
            case 2 -> ChatFormatting.GREEN;
            default -> ChatFormatting.GRAY;
        };
        player.displayClientMessage(Component.translatable(msgKey).withStyle(color), true);
    }

    private static void handleManageViewpoint(ServerPlayer player, ModPayloads.ManageViewpointPayload payload) {
        if (!player.serverLevel().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY) || payload.action() == null) {
            return;
        }
        switch (payload.action()) {
            case MOVE_ORIGIN -> PaintingViewpointManager.moveOriginViewpoint(
                    player, payload.x(), payload.y(), payload.z(), payload.yaw());
            case ADD_CAMERA -> PaintingViewpointManager.addCameraViewpoint(
                    player, payload.x(), payload.y(), payload.z(), payload.yaw());
            case CYCLE_VISIBILITY -> PaintingViewpointManager.cycleVisibilityForPlayer(player);
        }
    }

    private static void handlePhotoCreature(ServerPlayer player, ModPayloads.ReleasePhotoCreaturePayload payload, boolean recall) {
        if (!player.isAlive() || player.isSpectator()) return;
        InteractionHand hand = payload.handOrdinal() == InteractionHand.OFF_HAND.ordinal()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return;
        }
        Optional<PhotoMetadata> target = Optional.empty();
        if (payload.fromAlbum() && stack.is(ModItems.TRAVELER_ALBUM)) {
            target = TravelerAlbumItem.getPhotos(stack).stream()
                    .filter(p -> p.photoId().equals(payload.photoId()))
                    .findFirst();
        } else if (!payload.fromAlbum() && stack.is(ModItems.PHOTO)) {
            PhotoMetadata data = stack.get(ModDataComponents.PHOTO_DATA);
            if (data != null && data.photoId().equals(payload.photoId())) {
                target = Optional.of(data);
            }
        }
        if (target.isEmpty() || !target.get().hasReleasableMob()) {
            player.displayClientMessage(
                    Component.translatable("message.framebound.creature_release_missing").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }
        if (recall) {
            if (PaintingCreatureManager.recallPortraitCreature(player, target.get())) {
                player.getCooldowns().addCooldown(stack.getItem(), 10);
            }
            return;
        }
        Vec3 look = player.getLookAngle();
        Vec3 horiz = new Vec3(look.x, 0.0, look.z);
        if (horiz.lengthSqr() < 1.0e-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
        } else {
            horiz = horiz.normalize();
        }
        Vec3 placePos = player.position().add(horiz.scale(2.2));
        float facingYaw = net.minecraft.util.Mth.wrapDegrees(player.getYRot() + 180.0f);
        if (PaintingCreatureManager.releasePortraitCreature(player, target.get(), placePos, facingYaw)) {
            player.getCooldowns().addCooldown(stack.getItem(), 20);
        }
    }

    private static void handleUpdateMemoryAtmosphere(ServerPlayer player, ModPayloads.UpdateMemoryAtmospherePayload payload) {
        InteractionHand hand = payload.handOrdinal() == InteractionHand.OFF_HAND.ordinal()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack albumStack = player.getItemInHand(hand);
        if (!albumStack.is(ModItems.TRAVELER_ALBUM)) {
            return;
        }
        List<PhotoMetadata> photos = new ArrayList<>(TravelerAlbumItem.getPhotos(albumStack));
        for (int i = 0; i < photos.size(); i++) {
            PhotoMetadata existing = photos.get(i);
            if (!existing.photoId().equals(payload.photoId())) {
                continue;
            }
            if (!existing.kind().isMemorySlice() || existing.memorySlot() < 0) {
                return;
            }
            WeatherMode mode = payload.weatherMode() != null ? payload.weatherMode() : WeatherMode.AUTO;
            float newRain = mode.targetRainLevel(existing.rainLevel());
            float newThunder = mode.targetThunderLevel(existing.thunderLevel());
            long normalizedTime = Math.floorMod(payload.dayTime(), 24000L);
            PhotoMetadata updated = existing.withAtmosphere(normalizedTime, newRain, newThunder, mode);
            photos.set(i, updated);
            albumStack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(photos));

            FrameboundSavedData data = FrameboundSavedData.get(player.server);
            data.getMemorySlot(existing.memorySlot()).ifPresent(slot -> {
                slot.fixedDayTime = normalizedTime;
                slot.rainLevel = newRain;
                slot.thunderLevel = newThunder;
                slot.weatherMode = mode;
                data.setDirty();
                PhotoTravelService.broadcastSlotAtmosphere(player.server, slot);
            });
            break;
        }
    }

    private static void syncSlotTitle(ServerPlayer player, PhotoMetadata updated) {
        if (updated.kind().isMemorySlice() && updated.memorySlot() >= 0) {
            FrameboundSavedData data = FrameboundSavedData.get(player.server);
            data.getMemorySlot(updated.memorySlot()).ifPresent(slot -> {
                slot.title = updated.title();
                slot.note = updated.note();
                data.setDirty();
            });
        }
    }

    private static ItemStack findFirstAlbum(ServerPlayer player) {
        if (player.getMainHandItem().is(ModItems.TRAVELER_ALBUM)) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().is(ModItems.TRAVELER_ALBUM)) {
            return player.getOffhandItem();
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(ModItems.TRAVELER_ALBUM)) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    public static String buildDefaultTitle(String biomeId, long dayTime) {
        String path = biomeId.contains(":") ? biomeId.substring(biomeId.indexOf(':') + 1) : biomeId;
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
        }
        long day = (dayTime / 24000L) + 1;
        return "Day " + day + " · " + sb;
    }
}
