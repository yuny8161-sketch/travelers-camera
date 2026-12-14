package com.framebound.client.gui;

import com.framebound.AlbumFilter;
import com.framebound.ModItems;
import com.framebound.PhotoFilter;
import com.framebound.PhotoKind;
import com.framebound.PhotoMetadata;
import com.framebound.TimePreset;
import com.framebound.WeatherMode;
import com.framebound.block.AlbumStandBlockEntity;
import com.framebound.client.ClientPhotoExporter;
import com.framebound.client.PhotoEntryTransitionClient;
import com.framebound.world.PhotoEntryTransitionMath.Rect;
import com.framebound.client.PassageOptions;
import com.framebound.FrameStyle;
import com.framebound.world.Passage.Source;
import com.framebound.client.ClientPhotoTextureManager;
import com.framebound.client.MemoryAtmosphereClient;
import com.framebound.item.TravelerAlbumItem;
import com.framebound.network.ModPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import com.framebound.world.AlbumMotion;
import net.minecraft.util.Util;
import net.minecraft.client.resources.language.I18n;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

public class AlbumScreen extends Screen {
    private net.minecraft.client.gui.Font font;
    private Rect photoRect;
    private static final int BOOK_W = 368;
    private static final int BOOK_H = 232;

    private static final int IMG_X_OFFSET = 15;
    private static final int IMG_Y_OFFSET = 40;
    private static final int IMG_W = 152;
    private static final int IMG_H = 86;

    private final InteractionHand hand;
    private final BlockPos standPos;
    private AlbumFilter activeFilter = AlbumFilter.ALL;
    private int currentIndex = 0;
    private boolean confirmDelete = false;
    private boolean confirmReset = false;
    private UUID selectedPhotoId = null;
    private UUID loadedPhotoId = null;
    private Component statusMessage = null;
    private int statusColor = 0xFF9DE69B;
    private int statusTicks = 0;

    private AlbumMotion motion;
    private final ItemStack displayBook = new ItemStack(ModItems.TRAVELER_ALBUM);
    private boolean claspSoundPlayed;
    private boolean pageTurnPlayed;
    private EditBox titleBox;
    private EditBox noteBox;
    private Button filterAllBtn;
    private Button filterFavBtn;
    private Button filterMemoryBtn;
    private Button filterWarpBtn;
    private Button filterCreaturesBtn;
    private Button favoriteButton;
    private Button prevButton;
    private Button nextButton;
    private Button enterButton;
    private Button releaseButton, recallButton;
    private Button returnButton;
    private Button creatureModeButton;
    private Button timeDialButton;
    private Button weatherDialButton;
    private Button lockButton;
    private Button resetButton;
    private Button saveButton;
    private Button viewButton;
    private Button exportButton;
    private Button extractButton;
    private Button importButton;
    private Button deleteButton;

    public AlbumScreen(InteractionHand hand) {
        super(Component.translatable("gui.framebound.album.title"));
        this.hand = hand;
        this.standPos = null;
    }

    public static AlbumScreen alreadyOpen(InteractionHand hand) {
        var screen = new AlbumScreen(hand);
        screen.motion = AlbumMotion.fromHand(Util.getMillis());
        screen.claspSoundPlayed = screen.pageTurnPlayed = true;
        return screen;
    }

    public AlbumScreen(BlockPos standPos) {
        super(Component.translatable("gui.framebound.album.title"));
        this.hand = InteractionHand.MAIN_HAND;
        this.standPos = standPos;
    }

    private boolean isStandMode() {
        return standPos != null;
    }

    private int leftX() {
        return (this.width - BOOK_W) / 2;
    }

    private int topY() {
        return (this.height - BOOK_H) / 2;
    }

    private List<PhotoMetadata> getAllPhotos() {
        if (this.minecraft == null || this.minecraft.player == null) {
            return List.of();
        }
        if (isStandMode()) {
            if (this.minecraft.level != null
                    && this.minecraft.level.getBlockEntity(standPos) instanceof AlbumStandBlockEntity stand
                    && stand.hasAlbum()) {
                return stand.getPhotos();
            }
            return List.of();
        }
        ItemStack stack = this.minecraft.player.getItemInHand(hand);
        if (!stack.is(ModItems.TRAVELER_ALBUM)) {
            return List.of();
        }
        return TravelerAlbumItem.getPhotos(stack);
    }

    private List<PhotoMetadata> getFilteredPhotos() {
        return AlbumFilter.filterAndSort(getAllPhotos(), activeFilter);
    }

    private PhotoMetadata currentPhoto(List<PhotoMetadata> photos) {
        if (photos.isEmpty()) {
            currentIndex = 0;
            selectedPhotoId = null;
            return null;
        }
        if (selectedPhotoId != null) {
            for (int i = 0; i < photos.size(); i++) {
                if (photos.get(i).photoId().equals(selectedPhotoId)) {
                    currentIndex = i;
                    return photos.get(i);
                }
            }
        }
        if (currentIndex >= photos.size()) {
            currentIndex = photos.size() - 1;
        }
        if (currentIndex < 0) {
            currentIndex = 0;
        }
        PhotoMetadata chosen = photos.get(currentIndex);
        selectedPhotoId = chosen.photoId();
        return chosen;
    }

    @Override
    protected void init() {
        this.font = new AlbumFont(minecraft.font);
        if (motion == null) {
            motion = new AlbumMotion(Util.getMillis());
            claspSoundPlayed = pageTurnPlayed = false;
        }
        String draftTitle = titleBox == null ? "" : titleBox.getValue();
        String draftNote = noteBox == null ? "" : noteBox.getValue();
        int lx = leftX();
        int ty = topY();
        int rx = lx + BOOK_W / 2 + 12;
        int rw = BOOK_W / 2 - 24;
        int halfW = (rw - 4) / 2;

        this.filterAllBtn = new AlbumButton(Component.translatable(AlbumFilter.ALL.translationKey()),
                        btn -> switchFilter(AlbumFilter.ALL),
                lx + 8, ty + 6, 30, 16);
        this.addRenderableWidget(this.filterAllBtn);

        this.filterFavBtn = new AlbumButton(Component.translatable(AlbumFilter.FAVORITES.translationKey()),
                        btn -> switchFilter(AlbumFilter.FAVORITES),
                lx + 40, ty + 6, 36, 16);
        this.addRenderableWidget(this.filterFavBtn);

        this.filterMemoryBtn = new AlbumButton(Component.translatable(AlbumFilter.MEMORY.translationKey()),
                        btn -> switchFilter(AlbumFilter.MEMORY),
                lx + 78, ty + 6, 28, 16);
        this.addRenderableWidget(this.filterMemoryBtn);

        this.filterWarpBtn = new AlbumButton(Component.translatable(AlbumFilter.WARP.translationKey()),
                        btn -> switchFilter(AlbumFilter.WARP),
                lx + 108, ty + 6, 30, 16);
        this.addRenderableWidget(this.filterWarpBtn);

        this.filterCreaturesBtn = new AlbumButton(Component.translatable(AlbumFilter.CREATURES.translationKey()),
                        btn -> switchFilter(AlbumFilter.CREATURES),
                lx + 140, ty + 6, 34, 16);
        this.addRenderableWidget(this.filterCreaturesBtn);

        this.favoriteButton = new AlbumButton(Component.translatable("gui.framebound.album.favorite"),
                        btn -> toggleFavoriteCurrent(),
                rx + rw - 66, ty + 6, 66, 16);
        this.addRenderableWidget(this.favoriteButton);

        this.titleBox = new EditBox(this.font, rx, ty + 24, rw, 17, Component.translatable("gui.framebound.album.field_title"));
        this.titleBox.setMaxLength(36);
        this.titleBox.setValue(draftTitle);
        this.addRenderableWidget(this.titleBox);

        this.noteBox = new EditBox(this.font, rx, ty + 44, rw, 17, Component.translatable("gui.framebound.album.field_note"));
        this.noteBox.setMaxLength(120);
        this.noteBox.setValue(draftNote);
        this.addRenderableWidget(this.noteBox);
        for (EditBox field : List.of(titleBox, noteBox)) {
            field.setBordered(false);
            field.setTextShadow(false);
            field.setTextColor(0xFF282019);
            field.setX(rx + 4);
            field.setY(field.getY() + 4);
            field.setWidth(rw - 8);
            field.setHeight(12);
        }

        this.saveButton = new AlbumButton(Component.translatable("gui.framebound.album.save"), btn -> saveCurrentNote(),
                rx, ty + 64, rw, 17);
        this.addRenderableWidget(this.saveButton);

        this.enterButton = new AlbumButton(Component.translatable("gui.framebound.album.enter"), btn -> enterCurrentPhoto(),
                rx, ty + 84, rw, 20);
        this.addRenderableWidget(this.enterButton);

        this.releaseButton = new AlbumButton(Component.translatable("gui.framebound.album.release_creature"), btn -> useCreature(false),
                rx + 70, ty + 84, 43, 20);
        this.recallButton = new AlbumButton(Component.translatable("gui.framebound.album.recall_creature"),
                btn -> useCreature(true), rx + 117, ty + 84, 43, 20);
        recallButton.setTooltip(Tooltip.create(Component.translatable("gui.framebound.album.recall_hint")));
        this.addRenderableWidget(recallButton);
        this.addRenderableWidget(this.releaseButton);

        this.returnButton = new AlbumButton(Component.translatable("gui.framebound.album.return"), btn -> {
                    PhotoEntryTransitionClient.home();
                },
                rx, ty + 107, rw, 17);
        this.addRenderableWidget(this.returnButton);

        this.creatureModeButton = new AlbumButton(Component.translatable("gui.framebound.album.creature_alive"), btn -> toggleCreatureFreezeCurrent(),
                rx + halfW + 4, ty + 107, halfW, 17);
        this.addRenderableWidget(this.creatureModeButton);

        this.timeDialButton = new AlbumButton(Component.literal(""), btn -> cycleTimeDial(),
                rx, ty + 127, halfW, 17);
        timeDialButton.setTooltip(Tooltip.create(Component.translatable("gui.framebound.album.dial_hint")));
        this.addRenderableWidget(this.timeDialButton);

        this.weatherDialButton = new AlbumButton(Component.literal(""), btn -> cycleWeatherDial(),
                rx + halfW + 4, ty + 127, halfW, 17);
        weatherDialButton.setTooltip(Tooltip.create(Component.translatable("gui.framebound.album.dial_hint")));
        this.addRenderableWidget(this.weatherDialButton);

        this.lockButton = new AlbumButton(Component.translatable("gui.framebound.album.lock_off"), btn -> toggleLockCurrent(),
                rx, ty + 147, halfW, 17);
        this.addRenderableWidget(this.lockButton);

        this.resetButton = new AlbumButton(Component.translatable("gui.framebound.album.reset"), btn -> handleResetClick(),
                rx + halfW + 4, ty + 147, halfW, 17);
        this.addRenderableWidget(this.resetButton);

        this.exportButton = new AlbumButton(Component.translatable("gui.framebound.album.export"), btn -> exportCurrentPhoto(),
                rx, ty + 167, halfW, 17);
        this.addRenderableWidget(this.exportButton);

        this.extractButton = new AlbumButton(Component.translatable("gui.framebound.album.extract"), btn -> {
                    PhotoMetadata photo = currentPhoto(getFilteredPhotos());
                    if (photo != null) {
                        ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(hand.ordinal(), ModPayloads.AlbumAction.EXTRACT, photo.photoId()));
                        this.confirmDelete = false;
                        this.confirmReset = false;
                        this.selectedPhotoId = null;
                        this.loadedPhotoId = null;
                    }
                },
                rx + halfW + 4, ty + 167, halfW, 17);
        this.addRenderableWidget(this.extractButton);

        this.deleteButton = new AlbumButton(Component.translatable("gui.framebound.album.delete"), btn -> {
                    PhotoMetadata photo = currentPhoto(getFilteredPhotos());
                    if (photo == null) {
                        return;
                    }
                    if (!confirmDelete) {
                        confirmDelete = true;
                        confirmReset = false;
                        updateWidgetsState();
                    } else {
                        ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(hand.ordinal(), ModPayloads.AlbumAction.DELETE, photo.photoId()));
                        confirmDelete = false;
                        confirmReset = false;
                        selectedPhotoId = null;
                        loadedPhotoId = null;
                    }
                },
                rx, ty + 187, rw, 16);
        this.addRenderableWidget(this.deleteButton);

        this.viewButton = new AlbumButton(Component.translatable("gui.framebound.album.view_large"), btn -> openLightbox(),
                lx + 15, ty + 172, 74, 17);
        this.addRenderableWidget(this.viewButton);

        this.importButton = new AlbumButton(Component.translatable("gui.framebound.album.import"), btn -> {
                    ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(hand.ordinal(), ModPayloads.AlbumAction.IMPORT_ALL, new UUID(0L, 0L)));
                },
                lx + 93, ty + 172, 74, 17);
        this.addRenderableWidget(this.importButton);

        this.prevButton = new AlbumButton(Component.translatable("gui.framebound.album.prev"), btn -> {
                    List<PhotoMetadata> photos = getFilteredPhotos();
                    if (currentIndex > 0 && currentIndex - 1 < photos.size()) {
                        currentIndex--;
                        pageSound(1.03f);
                        selectedPhotoId = photos.get(currentIndex).photoId();
                        confirmDelete = false;
                        confirmReset = false;
                        loadedPhotoId = null;
                        updateWidgetsState();
                    }
                },
                lx + 11, ty + 206, 59, 19);
        this.addRenderableWidget(this.prevButton);

        this.nextButton = new AlbumButton(Component.translatable("gui.framebound.album.next"), btn -> {
                    List<PhotoMetadata> photos = getFilteredPhotos();
                    if (currentIndex + 1 < photos.size()) {
                        currentIndex++;
                        pageSound(1.03f);
                        selectedPhotoId = photos.get(currentIndex).photoId();
                        confirmDelete = false;
                        confirmReset = false;
                        loadedPhotoId = null;
                        updateWidgetsState();
                    }
                },
                lx + BOOK_W - 11 - 59, ty + 206, 59, 19);
        this.addRenderableWidget(this.nextButton);

        AlbumButton animation = new AlbumButton(animationLabel(), btn -> {
            PassageOptions.toggleAlbum();
            btn.setMessage(animationLabel());
        }, lx+74, ty+206, 61, 19);
        animation.setTooltip(Tooltip.create(Component.translatable("gui.framebound.album.animation_hint")));
        addRenderableWidget(animation);

        AlbumButton close = new AlbumButton(Component.literal("×"), btn -> onClose(),
                lx + BOOK_W - 94, ty + 206, 19, 19);
        close.setTooltip(Tooltip.create(Component.literal("Esc")));
        addRenderableWidget(close);

        updateWidgetsState();
    }

    private Component animationLabel() {
        return Component.translatable(PassageOptions.albumEnabled()
                ? "gui.framebound.album.animation_on" : "gui.framebound.album.animation_off");
    }

    private void switchFilter(AlbumFilter filter) {
        if (this.activeFilter == filter) {
            return;
        }
        this.activeFilter = filter;
        this.currentIndex = 0;
        this.selectedPhotoId = null;
        this.loadedPhotoId = null;
        this.confirmDelete = false;
        this.confirmReset = false;
        updateWidgetsState();
    }

    private void openLightbox() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null || this.minecraft == null) {
            return;
        }
        if (isStandMode()) {
            this.minecraft.gui.setScreen(new PhotoViewerScreen(
                    this,
                    standPos,
                    activeFilter,
                    photo.photoId(),
                    id -> {
                        this.selectedPhotoId = id;
                        this.loadedPhotoId = null;
                    }
            ));
        } else {
            this.minecraft.gui.setScreen(new PhotoViewerScreen(
                    this,
                    hand,
                    activeFilter,
                    photo.photoId(),
                    id -> {
                        this.selectedPhotoId = id;
                        this.loadedPhotoId = null;
                    }
            ));
        }
    }

    private void cycleTimeDial() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null || !photo.kind().isMemorySlice()) {
            return;
        }
        TimePreset currentTime = TimePreset.fromDayTime(photo.capturedDayTime());
        TimePreset nextTime = net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? currentTime.prev() : currentTime.next();
        WeatherMode currentWeather = photo.weatherMode() != null ? photo.weatherMode() : WeatherMode.AUTO;
        ClientPlayNetworking.send(new ModPayloads.UpdateMemoryAtmospherePayload(
                hand.ordinal(),
                photo.photoId(),
                nextTime.dayTime(),
                currentWeather
        ));
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, 1.25f);
        }
    }

    private void cycleWeatherDial() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null || !photo.kind().isMemorySlice()) {
            return;
        }
        WeatherMode currentWeather = photo.weatherMode() != null ? photo.weatherMode() : WeatherMode.AUTO;
        WeatherMode nextWeather = net.minecraft.client.Minecraft.getInstance().hasShiftDown()
                ? currentWeather.prevDial(photo.rainLevel(), photo.thunderLevel(), photo.biomeId())
                : currentWeather.nextDial(photo.rainLevel(), photo.thunderLevel(), photo.biomeId());
        ClientPlayNetworking.send(new ModPayloads.UpdateMemoryAtmospherePayload(
                hand.ordinal(),
                photo.photoId(),
                photo.capturedDayTime(),
                nextWeather
        ));
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, 1.1f);
        }
    }

    private void useCreature(boolean recall) {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null || !photo.hasReleasableMob()) {
            return;
        }
        if (recall) ClientPlayNetworking.send(new ModPayloads.RecallPhotoCreaturePayload(true, hand.ordinal(), photo.photoId()));
        else ClientPlayNetworking.send(new ModPayloads.ReleasePhotoCreaturePayload(true, hand.ordinal(), photo.photoId()));
        this.onClose();
    }

    private void toggleCreatureFreezeCurrent() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null || !photo.kind().isMemorySlice()) {
            return;
        }
        selectedPhotoId = photo.photoId();
        ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(
                hand.ordinal(),
                ModPayloads.AlbumAction.TOGGLE_CREATURE_FREEZE,
                photo.photoId()
        ));
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, photo.creaturesFrozen() ? 1.3f : 0.9f);
        }
    }

    private void toggleFavoriteCurrent() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null) {
            return;
        }
        selectedPhotoId = photo.photoId();
        confirmReset = false;
        ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(
                hand.ordinal(),
                ModPayloads.AlbumAction.TOGGLE_FAVORITE,
                photo.photoId()
        ));
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.45f, photo.favorite() ? 0.9f : 1.35f);
        }
    }

    private void toggleLockCurrent() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null || !photo.kind().isMemorySlice()) {
            return;
        }
        selectedPhotoId = photo.photoId();
        confirmReset = false;
        confirmDelete = false;
        ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(
                hand.ordinal(),
                ModPayloads.AlbumAction.TOGGLE_LOCK,
                photo.photoId()
        ));
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.IRON_DOOR_CLOSE, 0.45f, photo.locked() ? 1.35f : 0.95f);
        }
    }

    private void handleResetClick() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null || !photo.kind().isMemorySlice()) {
            return;
        }
        if (!confirmReset) {
            confirmReset = true;
            confirmDelete = false;
            updateWidgetsState();
            return;
        }
        confirmReset = false;
        ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(
                hand.ordinal(),
                ModPayloads.AlbumAction.RESET_MEMORY,
                photo.photoId()
        ));
        this.onClose();
    }

    private void exportCurrentPhoto() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null) {
            return;
        }
        String typedTitle = titleBox.getValue().isBlank() ? photo.title() : titleBox.getValue();
        ClientPhotoExporter.ExportResult result = ClientPhotoExporter.exportPhoto(photo, typedTitle);
        this.statusMessage = result.statusMessage();
        this.statusColor = result.success() ? 0xFFA4F09C : 0xFFFFB28A;
        this.statusTicks = 90;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX=event.x(),mouseY=event.y(); int button=event.button();
        if (!ready()) return true;
        mouseX = AlbumMotion.unscale(mouseX, width/2, bookScale());
        mouseY = AlbumMotion.unscale(mouseY, height/2, bookScale());
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            int imgX = leftX() + IMG_X_OFFSET;
            int imgY = topY() + IMG_Y_OFFSET;
            if (mouseX >= imgX && mouseX <= imgX + IMG_W && mouseY >= imgY && mouseY <= imgY + IMG_H) {
                if (currentPhoto(getFilteredPhotos()) != null) {
                    openLightbox();
                    return true;
                }
            }
        }
        return super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX,mouseY,event.buttonInfo()),doubleClick);
    }

    @Override
    public void tick() {
        super.tick();
        if (motion.ended(Util.getMillis())) {
            super.onClose();
            return;
        }
        var state = motion.pose(Util.getMillis());
        if (!claspSoundPlayed && (motion.closing() ? state.latch() < .3f : state.latch() > .65f)) {
            claspSoundPlayed = true;
            if (minecraft.player != null) minecraft.player.playSound(SoundEvents.TRIPWIRE_CLICK_ON, .16f, 1.6f);
        }
        if (motion.closing()) return;
        if (!pageTurnPlayed && state.opening() > .12f) {
            pageTurnPlayed = true;
            pageSound(1.12f);
        }
        if (statusTicks > 0) {
            statusTicks--;
        }
        updateWidgetsState();
    }

    private void updateWidgetsState() {
        List<PhotoMetadata> photos = getFilteredPhotos();
        PhotoMetadata photo = currentPhoto(photos);
        boolean hasPhoto = photo != null;
        boolean stand = isStandMode();
        boolean isMemory = hasPhoto && photo.kind().isMemorySlice();
        boolean canRelease = !stand && hasPhoto && photo.hasReleasableMob();
        boolean hasCreatures = !stand && isMemory && photo.capturedMobCount() > 0;
        int rw = BOOK_W / 2 - 24;
        int halfW = (rw - 4) / 2;

        if (hasPhoto && !photo.photoId().equals(loadedPhotoId)) {
            loadedPhotoId = photo.photoId();
            titleBox.setValue(photo.title());
            noteBox.setValue(photo.note());
            confirmDelete = false;
            confirmReset = false;
        } else if (!hasPhoto && loadedPhotoId != null) {
            loadedPhotoId = null;
            titleBox.setValue("");
            noteBox.setValue("");
            confirmDelete = false;
            confirmReset = false;
        }

        filterAllBtn.active = activeFilter != AlbumFilter.ALL;
        filterFavBtn.active = activeFilter != AlbumFilter.FAVORITES;
        filterMemoryBtn.active = activeFilter != AlbumFilter.MEMORY;
        filterWarpBtn.active = activeFilter != AlbumFilter.WARP;
        filterCreaturesBtn.active = activeFilter != AlbumFilter.CREATURES;

        favoriteButton.visible = !stand && hasPhoto;
        if (!stand && hasPhoto) {
            favoriteButton.setMessage(photo.favorite()
                    ? Component.translatable("gui.framebound.album.favorited").withStyle(ChatFormatting.GOLD)
                    : Component.translatable("gui.framebound.album.favorite"));
        }

        titleBox.visible = !stand && hasPhoto;
        noteBox.visible = !stand && hasPhoto;
        saveButton.visible = !stand && hasPhoto;
        enterButton.visible = hasPhoto;
        enterButton.setWidth(canRelease ? 66 : rw);
        recallButton.visible = canRelease;
        releaseButton.visible = canRelease;
        returnButton.setWidth(hasCreatures ? halfW : rw);
        creatureModeButton.visible = hasCreatures;
        if (hasCreatures) {
            creatureModeButton.setMessage(Component.translatable(
                    photo.creaturesFrozen()
                            ? "gui.framebound.album.creature_frozen"
                            : "gui.framebound.album.creature_alive"
            ));
        }
        timeDialButton.visible = !stand && isMemory;
        weatherDialButton.visible = !stand && isMemory;
        lockButton.visible = !stand && isMemory;
        resetButton.visible = !stand && isMemory;
        viewButton.visible = hasPhoto;
        viewButton.setWidth(stand ? 152 : 74);
        importButton.visible = !stand;
        exportButton.visible = hasPhoto;
        exportButton.setWidth(stand ? (BOOK_W / 2 - 24) : ((BOOK_W / 2 - 24 - 4) / 2));
        extractButton.visible = !stand && hasPhoto;
        deleteButton.visible = !stand && hasPhoto;

        if (!stand && isMemory) {
            TimePreset preset = TimePreset.fromDayTime(photo.capturedDayTime());
            timeDialButton.setMessage(Component.translatable("gui.framebound.album.time_dial",
                    Component.translatable(preset.translationKey())));

            WeatherMode wMode = photo.weatherMode() != null ? photo.weatherMode() : WeatherMode.AUTO;
            WeatherMode displayWeather = wMode.resolveEffective(
                    photo.rainLevel(), photo.thunderLevel(), photo.biomeId());
            weatherDialButton.setMessage(Component.translatable("gui.framebound.album.weather_dial",
                    Component.translatable(displayWeather.translationKey())));

            lockButton.setMessage(photo.locked()
                    ? Component.translatable("gui.framebound.album.lock_on").withStyle(ChatFormatting.GOLD)
                    : Component.translatable("gui.framebound.album.lock_off"));
            resetButton.setMessage(Component.translatable(
                    confirmReset ? "gui.framebound.album.reset_confirm" : "gui.framebound.album.reset"
            ));
        }

        exportButton.active = hasPhoto && ClientPhotoTextureManager.hasPngBytes(photo.photoId());
        returnButton.active = MemoryAtmosphereClient.hasReturnAnchor();
        prevButton.active = hasPhoto && currentIndex > 0;
        nextButton.active = hasPhoto && currentIndex + 1 < photos.size();

        deleteButton.setMessage(Component.translatable(
                confirmDelete ? "gui.framebound.album.delete_confirm" : "gui.framebound.album.delete"
        ));
    }

    private void saveCurrentNote() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null) {
            return;
        }
        ClientPlayNetworking.send(new ModPayloads.UpdatePhotoNotePayload(
                true,
                hand.ordinal(),
                photo.photoId(),
                titleBox.getValue(),
                noteBox.getValue()
        ));
    }

    private void enterCurrentPhoto() {
        PhotoMetadata photo = currentPhoto(getFilteredPhotos());
        if (photo == null) {
            return;
        }
        if (isStandMode()) {
            PhotoEntryTransitionClient.fromPage(photo, Source.STAND, getAllPhotos(), photoRect,
                    () -> ClientPlayNetworking.send(new ModPayloads.EnterStandPhotoPayload(standPos, photo.photoId())));
            return;
        }
        if (!titleBox.getValue().equals(photo.title()) || !noteBox.getValue().equals(photo.note())) {
            saveCurrentNote();
        }
        PhotoEntryTransitionClient.fromPage(photo, Source.ALBUM, getAllPhotos(), photoRect,
                () -> ClientPlayNetworking.send(new ModPayloads.EnterPhotoPayload(true, hand.ordinal(), photo.photoId())));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // The book animation draws its own backdrop.
    }

    private void drawSpread(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int lx = leftX(), ty = topY();
        int midX = lx + BOOK_W / 2;
        AlbumArt.spread(graphics, lx, ty, BOOK_W, BOOK_H);
        List<PhotoMetadata> allPhotos = getAllPhotos();
        List<PhotoMetadata> photos = getFilteredPhotos();
        PhotoMetadata photo = currentPhoto(photos);

        if (allPhotos.isEmpty()) {
            graphics.text(this.font, Component.translatable("gui.framebound.album.title"), lx + 15, ty + 30, 0xFF4A2E1B, false);
            graphics.textWithWordWrap(this.font, Component.translatable("gui.framebound.album.empty_line1"), lx + 15, ty + 54, BOOK_W / 2 - 28, 0xFF5A4632);
            graphics.textWithWordWrap(this.font, Component.translatable("gui.framebound.album.empty_line2"), lx + 15, ty + 78, BOOK_W / 2 - 28, 0xFF6B5640);
            graphics.textWithWordWrap(this.font, Component.translatable("gui.framebound.album.empty_line3"), lx + 15, ty + 112, BOOK_W / 2 - 28, 0xFF6B5640);
        } else if (photo == null) {
            graphics.text(this.font, Component.translatable(activeFilter.translationKey()), lx + 15, ty + 32, 0xFF4A2E1B, false);
            graphics.textWithWordWrap(this.font, Component.translatable("gui.framebound.album.filter_empty"), lx + 15, ty + 58, BOOK_W / 2 - 28, 0xFF6B5640);
        } else {
            renderLeftPage(graphics, lx, ty, photo, mouseX, mouseY);
            renderRightPageHeader(graphics, midX + 12, ty, photo);
        }

        if (photo == null) {
            int cx = midX + BOOK_W/4;
            graphics.outline(cx-32, ty+33, 64, 42, 0xFFAE8851);
            graphics.outline(cx-29, ty+36, 58, 36, 0xFFCAAB73);
            graphics.fill(cx-12, ty+54, cx+13, ty+55, 0xFFAD8545);
            graphics.fill(cx, ty+42, cx+1, ty+67, 0xFFAD8545);
            graphics.fill(cx-2, ty+52, cx+3, ty+57, 0xFFC39448);
            int total = allPhotos.size();
            Component count = Component.translatable("tooltip.framebound.album.count", total);
            graphics.text(font, count, cx-font.width(count)/2, ty+84, 0xFF5B422C, false);
        }

        String pageText = photos.isEmpty()
                ? "0 / 0"
                : Component.translatable("gui.framebound.album.page", currentIndex + 1, photos.size()).getString();
        if (font.width(pageText)>76) pageText = (currentIndex+1) + "/" + photos.size();
        int half = font.width(pageText)/2 + 9;
        graphics.fill(midX-half, ty+207, midX+half, ty+224, 0xFF234944);
        graphics.outline(midX-half, ty+207, half*2, 17, 0xFFC79651);
        graphics.text(font, pageText, midX-font.width(pageText)/2, ty+211, 0xFFFFE7B5, false);

        if (statusTicks > 0 && statusMessage != null) {
            String status = font.plainSubstrByWidth(statusMessage.getString(), BOOK_W - 18);
            int msgW = font.width(status) + 18;
            int msgX = lx + (BOOK_W - msgW) / 2;
            int msgY = Math.min(this.height - 16, ty + BOOK_H + 6);
            graphics.fill(msgX, msgY, msgX + msgW, msgY + 14, 0xDD251812);
            graphics.outline(msgX, msgY, msgW, 14, 0xFFD9AE62);
            graphics.centeredText(this.font, status, lx + BOOK_W / 2, msgY + 3, statusColor);
        }
    }

    private final class AlbumButton extends Button {
        AlbumButton(Component label, OnPress action, int x, int y, int w, int h) {
            super(x, y, w, h, label, action, DEFAULT_NARRATION);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
            boolean tab = this == filterAllBtn || this == filterFavBtn || this == filterMemoryBtn
                    || this == filterWarpBtn || this == filterCreaturesBtn;
            boolean primary = this == enterButton || this == releaseButton || (tab && !active);
            boolean danger = this == deleteButton || (this == resetButton && confirmReset);
            boolean hot = active && isHoveredOrFocused();
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int edge = hot ? 0xFFB47729 : primary ? 0xFF163D39 : 0xFFC8A979;
            int paper = hot ? 0xFFFFF6DA : active ? 0xFFF4E4C3 : 0xFFE6D8BD;
            int ink = active ? 0xFF332419 : 0xFF6B5946;
            if (primary) {
                paper = hot ? 0xFF376D60 : 0xFF204B45;
                ink = 0xFFFFE8AC;
            } else if (danger) {
                paper = hot ? 0xFF923A2B : 0xFFF5DDC6;
                ink = hot ? 0xFFFFF1CE : 0xFF8A3427;
                edge = 0xFFB57253;
            }
            g.fill(x, y, x+w, y+h, paper);
            g.outline(x, y, w, h, edge);
            if (primary) g.fill(x+2, y+h-2, x+w-2, y+h-1, 0xFFE3BB70);
            String text = getMessage().getString();
            float fit = Math.min(1f, (w-4f) / Math.max(1, font.width(text)));
            g.pose().pushMatrix();
            g.pose().translate(x+w/2, y+h/2);
            g.pose().scale(fit, fit);
            g.text(font, text, -font.width(text)/2, -font.lineHeight/2, ink, false);
            g.pose().popMatrix();
        }
    }

    private float bookScale() {
        return AlbumMotion.fit(width, height, BOOK_W, BOOK_H);
    }

    private boolean ready() {
        return motion != null && !motion.closing() && motion.position(Util.getMillis()) >= 1;
    }

    private void pageSound(float pitch) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(SoundEvents.BOOK_PAGE_TURN, .55f, pitch);
        }
    }

    @Override
    public void onClose() {
        if (motion == null) {
            super.onClose();
        } else if (!motion.closing()) {
            motion.close(Util.getMillis());
            claspSoundPlayed = false;
            setFocused(null);
            setDragging(false);
            pageSound(.83f);
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key=event.key(), scanCode=event.keycode(), modifiers=event.modifiers();
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (!ready()) return true;
        if (getFocused() != titleBox && getFocused() != noteBox) {
            if (key == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT && prevButton.active) {
                prevButton.onPress(event);
                return true;
            }
            if (key == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT && nextButton.active) {
                nextButton.onPress(event);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return !ready() || super.charTyped(event);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double x=event.x(), y=event.y();
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(AlbumMotion.unscale(x, width/2, bookScale()),
                AlbumMotion.unscale(y, height/2, bookScale()), event.buttonInfo()));
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double x=event.x(), y=event.y();
        float scale = bookScale();
        return !ready() || super.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(AlbumMotion.unscale(x, width/2, scale),
                AlbumMotion.unscale(y, height/2, scale), event.buttonInfo()), dx/scale, dy/scale);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        var state = motion.pose(now);
        float scale = bookScale();
        int mid = width/2, top = topY();
        boolean moving = motion.closing() || state.controls() < 1;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(0, 0);
        g.fillGradient(0, 0, width, height, 0x810D1416, 0xAB100D0B);
        pose.popMatrix();
        pose.pushMatrix();
        pose.translate(mid, height/2);
        pose.scale(scale, scale);
        if (state.controls() < 1) {
            PhotoMetadata photo = currentPhoto(getFilteredPhotos());
            AlbumArt.model(g, displayBook, photo == null ? null : photo.photoId(), state);
        }
        if (state.controls() <= 0) {
            pose.popMatrix();
            return;
        }
        pose.translate(-mid, -height/2);
        int localX = moving ? -1000 : (int)AlbumMotion.unscale(mouseX, mid, scale);
        int localY = moving ? -1000 : (int)AlbumMotion.unscale(mouseY, height/2, scale);
        try {
            drawSpread(g, localX, localY);
            super.extractRenderState(g, localX, localY, partialTick);
        } finally {
            pose.popMatrix();
        }
        if (isStandMode() && localX >= mid+12 && localX < mid+172 && localY >= top+44 && localY < top+79) {
            PhotoMetadata photo = currentPhoto(getFilteredPhotos());
            if (photo != null && !photo.note().isBlank()) {
                g.setTooltipForNextFrame(font, font.split(Component.literal(photo.note()), Math.min(200, width/2)), mouseX, mouseY);
            }
        }
    }

    private void renderLeftPage(GuiGraphicsExtractor graphics, int lx, int ty, PhotoMetadata photo, int mouseX, int mouseY) {
        int pageX = lx + IMG_X_OFFSET;
        int imgY = ty + IMG_Y_OFFSET;

        int accent = switch (photo.kind()) {
            case MEMORY -> 0xFFFFD187;
            case WARP -> 0xFFE2C3FF;
            case LIVING -> 0xFF97F3BD;
        };
        Component kindComp = Component.translatable(photo.kind().translationKey());
        graphics.fill(pageX, ty + 25, pageX + this.font.width(kindComp) + 8, ty + 36, 0xFF3A291F);
        graphics.text(this.font, kindComp, pageX + 4, ty + 27, accent, false);

        int badgeCursorRight = pageX + IMG_W;
        if (photo.favorite()) {
            String star = "★";
            int starW = this.font.width(star) + 8;
            int badgeX = badgeCursorRight - starW;
            graphics.fill(badgeX, ty + 26, badgeCursorRight, ty + 37, 0xFF4F2B1D);
            graphics.text(this.font, star, badgeX + 4, ty + 28, 0xFFFFD55A, false);
            badgeCursorRight = badgeX - 3;
        }
        if (photo.kind().isMemorySlice() && photo.locked()) {
            String lock = "🔒";
            int lockW = this.font.width(lock) + 6;
            int lockX = badgeCursorRight - lockW;
            graphics.fill(lockX, ty + 26, badgeCursorRight, ty + 37, 0xFF3A291F);
            graphics.text(this.font, lock, lockX + 3, ty + 28, 0xFFF5D87A, false);
        }

        boolean hovered = mouseX >= pageX && mouseX <= pageX + IMG_W && mouseY >= imgY && mouseY <= imgY + IMG_H;

        graphics.fill(pageX - 3, imgY - 3, pageX + IMG_W + 3, imgY + IMG_H + 10, 0xFFDFD1B8);
        graphics.fill(pageX - 4, imgY - 4, pageX + IMG_W + 4, imgY + IMG_H + 8, 0xFFFCF8EE);
        graphics.outline(pageX - 4, imgY - 4, IMG_W + 8, IMG_H + 12,
                hovered ? 0xFFF0C46B : (photo.favorite() ? 0xFFD9AE62 : 0xFFBFA98A));

        float s = bookScale();
        photoRect = new Rect(width/2 + s*(pageX-width/2),height/2 + s*(imgY-height/2),s*IMG_W,s*IMG_H);
        Identifier tex = ClientPhotoTextureManager.getOrRequest(photo.photoId());
        if (tex != null) {
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex,pageX,imgY,0f,0f,IMG_W,IMG_H,1, 1, 1, 1);
            if (hovered) {
                Component hint = Component.translatable("gui.framebound.album.click_zoom");
                int hw = this.font.width(hint) + 10;
                int hx = pageX + (IMG_W - hw) / 2;
                int hy = imgY + IMG_H - 16;
                graphics.fill(hx, hy, hx + hw, hy + 13, 0xCC1E140E);
                graphics.centeredText(this.font, hint, pageX + IMG_W / 2, hy + 2, 0xFFFFE59A);
            }
        } else {
            graphics.fill(pageX, imgY, pageX + IMG_W, imgY + IMG_H, 0xFF2B2420);
            graphics.centeredText(this.font, Component.translatable("gui.framebound.album.loading"),
                    pageX + IMG_W / 2, imgY + IMG_H / 2 - 4, 0xFFE6D6B8);
        }

        int infoY = ty + 138;
        String biomeShort = photo.biomeId().contains(":")
                ? photo.biomeId().substring(photo.biomeId().indexOf(':') + 1)
                : photo.biomeId();
        String key = "biome." + photo.biomeId().replace(':', '.').replace('/', '.');
        String biome = !I18n.get(key).equals(key) ? I18n.get(key) : biomeShort.replace('_', ' ');
        graphics.text(font, font.plainSubstrByWidth(biome, IMG_W), pageX, infoY, 0xFF215449, false);
        graphics.text(this.font, String.format("XYZ: %d, %d, %d",
                (int) Math.floor(photo.x()), (int) Math.floor(photo.y()), (int) Math.floor(photo.z())),
                pageX, infoY + 10, 0xFF503E2E, false);

        TimePreset timePreset = TimePreset.fromDayTime(photo.capturedDayTime());
        WeatherMode effectiveWeather = (photo.weatherMode() != null && photo.weatherMode() != WeatherMode.AUTO)
                ? photo.weatherMode()
                : (photo.rainLevel() > 0.15f ? WeatherMode.RAIN : WeatherMode.CLEAR);
        String line3 = Component.translatable(timePreset.translationKey()).getString() + " · "
                + Component.translatable(effectiveWeather.translationKey()).getString();
        if (photo.filter() != null && photo.filter() != PhotoFilter.NONE) {
            line3 += " · " + Component.translatable(photo.filter().translationKey()).getString();
        }
        graphics.text(this.font, font.plainSubstrByWidth(line3, IMG_W), pageX, infoY + 20, 0xFF503E2E, false);

        if (photo.capturedMobCount() > 0 || photo.hasReleasableMob()) {
            String mobName = (photo.primaryMobName() != null && !photo.primaryMobName().isBlank())
                    ? photo.primaryMobName() : photo.primaryMobType();
            String rareMark = photo.rareSubject() ? " ★" : "";
            String mobBadge = "🐾 " + mobName + rareMark + (photo.capturedMobCount() > 1 ? " ×" + photo.capturedMobCount() : "");
            graphics.text(this.font, font.plainSubstrByWidth(mobBadge, IMG_W), pageX, ty + 190,
                    photo.rareSubject() ? 0xFFC27B12 : 0xFF287A4B, false);
        } else if (activeFilter == AlbumFilter.CREATURES) {
            int speciesCount = AlbumFilter.countUniqueSpecies(getAllPhotos());
            graphics.text(this.font,
                    Component.translatable("gui.framebound.album.species_count", speciesCount),
                    pageX, ty + 190, 0xFF287A4B, false);
        }
    }

    private void renderRightPageHeader(GuiGraphicsExtractor graphics, int rx, int ty, PhotoMetadata photo) {
        int rw = BOOK_W / 2 - 24;
        graphics.text(this.font, Component.translatable("gui.framebound.album.field_title"), rx, ty + 10, 0xFF4A2E1B, false);
        if (isStandMode()) {
            Component badge = Component.translatable("gui.framebound.album.stand_shared");
            int bw = this.font.width(badge) + 8;
            graphics.fill(rx + rw - bw, ty + 7, rx + rw, ty + 19, 0xFF4F2B1D);
            graphics.text(this.font, badge, rx + rw - bw + 4, ty + 9, 0xFFFFD55A, false);

            graphics.fill(rx, ty + 24, rx + rw, ty + 41, 0xFFE9DAC0);
            graphics.outline(rx, ty + 24, rw, 17, 0xFFBFA98A);
            graphics.text(this.font, font.plainSubstrByWidth(photo.title(), rw-10), rx + 5, ty + 29, 0xFF3E2818, false);

            graphics.fill(rx, ty + 44, rx + rw, ty + 79, 0xFFE9DAC0);
            graphics.outline(rx, ty + 44, rw, 35, 0xFFBFA98A);
            if (!photo.note().isBlank()) {
                int line = 0;
                for (var text : font.split(Component.literal(photo.note()), rw-10)) {
                    if (line >= 3) break;
                    graphics.text(font, text, rx+5, ty+48+line*10, 0xFF5A4632, false);
                    line++;
                }
            } else {
                graphics.text(this.font, Component.translatable("gui.framebound.album.field_note"), rx + 5, ty + 49, 0xFF685844, false);
            }
        }
        if (!isStandMode()) {
            for (EditBox field : List.of(titleBox, noteBox)) {
                int y = field.getY() - 4;
                graphics.fill(rx, y, rx+rw, y+17, 0xFFFFF8E6);
                graphics.outline(rx, y, rw, 17, field.isFocused() ? 0xFF3A7565 : 0xFFC8AD81);
                if (field == noteBox && !field.isFocused() && field.getValue().isEmpty()) {
                    graphics.text(font, Component.translatable("gui.framebound.album.field_note"),
                            field.getX(), field.getY(), 0xFF685844, false);
                }
            }
        }
        int glowColor = (photo.kind().accentColor() & 0x00FFFFFF) | 0x44000000;
        graphics.fill(rx - 2, ty + 82, rx + rw + 2, ty + 106, glowColor);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
