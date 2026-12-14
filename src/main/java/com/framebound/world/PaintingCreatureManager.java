package com.framebound.world;

import com.framebound.FrameboundMod;
import com.framebound.PhotoMetadata;
import com.framebound.network.ModPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles Living Photography creature capture into memory_world, Alive/Frozen toggling,
 * grief-proof AI containment, cluster island mirroring, and single-creature release from photos.
 */
public final class PaintingCreatureManager {
    private static final double BOUNDARY_EXTRA = 2.0;
    private static final Map<UUID, MobHome> MOB_HOMES = new HashMap<>();
    private static final Map<String, PendingSync> PENDING_SYNCS = new HashMap<>();

    private PaintingCreatureManager() {
    }

    private record PendingSync(int slotIndex, int clusterIndex, int islandIndex) {
    }

    public record CaptureSummary(
            int capturedCount,
            String primaryMobType,
            String primaryMobName,
            boolean rareSubject,
            boolean hasReleasableMob,
            List<UUID> subjects
    ) {
        public static final CaptureSummary EMPTY = new CaptureSummary(0, "", "", false, false, List.of());
    }

    private record MobHome(
            String ctxKey,
            int slotIndex,
            int maxRange,
            double homeX,
            double homeY,
            double homeZ,
            float homeYaw,
            float homeHeadYaw,
            float homePitch
    ) {
    }

    public static void clearRuntimeCache() {
        MOB_HOMES.clear();
        PENDING_SYNCS.clear();
    }

    public static CaptureSummary captureFromWorld(
            ServerPlayer player,
            FrameboundSavedData.MemorySlotData slot,
            UUID photoId,
            int focusedEntityId, boolean includeMobs
    ) {
        if (player == null || slot == null) {
            return CaptureSummary.EMPTY;
        }
        List<PhotoCreatureStorage.CapturedCreatureEntry> entries = new ArrayList<>();
        SceneProps.capture(player, slot, entries);
        if (!includeMobs) {
            if (!entries.isEmpty()) PhotoCreatureStorage.saveSlotCreatures(player.level().getServer(), slot.slotIndex, entries, true);
            return CaptureSummary.EMPTY;
        }
        ServerLevel level = player.level();
        double searchR = Math.max(slot.maxRange, slot.coreRadius) + 6.0;
        AABB searchBox = new AABB(
                player.getX() - searchR, player.getY() - 64.0, player.getZ() - searchR,
                player.getX() + searchR, player.getY() + 64.0, player.getZ() + searchR
        );
        List<Mob> candidates = level.getEntitiesOfClass(Mob.class, searchBox, Mob::isAlive);

        List<Mob> sceneMobs = new ArrayList<>();
        for (Mob mob : candidates) {
            double dx = mob.getX() - player.getX();
            double dz = mob.getZ() - player.getZ();
            double signed = MemorySnapshotBuilder.signedDistanceInside(
                    dx, dz, slot.yaw, slot.pitch,
                    slot.maxRange, slot.coreRadius, slot.horizontalAngle
            );
            if (signed >= -1.0) {
                sceneMobs.add(mob);
            }
        }
        sceneMobs.sort(Comparator.comparingDouble(m -> m.distanceToSqr(player)));
        if (sceneMobs.size() > CreatureSnapshotHelper.MAX_SCENE_MOBS) {
            sceneMobs = new ArrayList<>(sceneMobs.subList(0, CreatureSnapshotHelper.MAX_SCENE_MOBS));
        }

        Mob portraitMob = resolvePortraitTarget(player, level, focusedEntityId, candidates,
                Vec3.directionFromRotation(slot.pitch, slot.yaw));
        if (portraitMob != null && !sceneMobs.contains(portraitMob)) {
            sceneMobs.add(0, portraitMob);
            if (sceneMobs.size() > CreatureSnapshotHelper.MAX_SCENE_MOBS) {
                sceneMobs.remove(sceneMobs.size() - 1);
            }
        }

        if (sceneMobs.isEmpty()) {
            if (!entries.isEmpty()) PhotoCreatureStorage.saveSlotCreatures(player.level().getServer(), slot.slotIndex, entries, true);
            return CaptureSummary.EMPTY;
        }


        Mob primaryMob = portraitMob;
        for (Mob mob : sceneMobs) {
            CompoundTag cleanNbt = CreatureSnapshotHelper.sanitizeMobNbt(mob);
            Identifier key = EntityType.getKey(mob.getType());
            String entityId = key != null ? key.toString() : cleanNbt.getStringOr("id", "");
            String name = mob.getDisplayName().getString();
            boolean rare = CreatureSnapshotHelper.isRareVariant(mob);

            entries.add(new PhotoCreatureStorage.CapturedCreatureEntry(
                    entityId,
                    name,
                    rare,
                    mob.getX() - (Math.floor(player.getX()) + 0.5),
                    mob.getY() - Math.floor(player.getY()),
                    mob.getZ() - (Math.floor(player.getZ()) + 0.5),
                    Mth.wrapDegrees(mob.getYRot() - player.getYRot()),
                    Mth.wrapDegrees(mob.getYHeadRot() - player.getYRot()),
                    mob.getXRot(),
                    cleanNbt
            ));
            if (primaryMob == null || (rare && !CreatureSnapshotHelper.isRareVariant(primaryMob))) {
                primaryMob = mob;
            }
        }

        boolean hasReleasable = false;
        if (portraitMob != null) {
            CompoundTag cleanPortrait = CreatureSnapshotHelper.sanitizeMobNbt(portraitMob);
            Identifier key = EntityType.getKey(portraitMob.getType());
            String entityId = key != null ? key.toString() : cleanPortrait.getStringOr("id", "");
            PhotoCreatureStorage.savePortraitCreature(player.level().getServer(), photoId,
                    new PhotoCreatureStorage.PortraitCreatureData(
                            entityId,
                            portraitMob.getDisplayName().getString(),
                            CreatureSnapshotHelper.isRareVariant(portraitMob),
                            cleanPortrait
                    ));
            hasReleasable = true;
        }

        PhotoCreatureStorage.saveSlotCreatures(player.level().getServer(), slot.slotIndex, entries, true);

        if (primaryMob == null) {
            primaryMob = sceneMobs.get(0);
        }
        Identifier primaryKey = EntityType.getKey(primaryMob.getType());
        return new CaptureSummary(
                sceneMobs.size(),
                primaryKey != null ? primaryKey.toString() : "",
                primaryMob.getDisplayName().getString(),
                CreatureSnapshotHelper.isRareVariant(primaryMob),
                hasReleasable,
                sceneMobs.stream().map(Mob::getUUID).toList()
        );
    }

    private static Mob resolvePortraitTarget(
            ServerPlayer player,
            ServerLevel level,
            int focusedEntityId,
            List<Mob> candidates,
            Vec3 look
    ) {
        if (focusedEntityId >= 0) {
            Entity candidate = level.getEntity(focusedEntityId);
            if (candidate instanceof Mob m && m.isAlive() && m.distanceToSqr(player) <= 32.0 * 32.0) {
                return m;
            }
        }
        Vec3 eye = player.getEyePosition();
        List<Mob> inFront = new ArrayList<>();
        for (Mob mob : candidates) {
            if (mob.distanceToSqr(player) > 16.0 * 16.0) {
                continue;
            }
            Vec3 toMob = mob.getBoundingBox().getCenter().subtract(eye);
            double dist = toMob.length();
            if (dist < 0.2) {
                continue;
            }
            double dot = toMob.scale(1.0 / dist).dot(look);
            if (dot >= 0.80) {
                inFront.add(mob);
            }
        }
        return inFront.size() == 1 ? inFront.get(0) : null;
    }

    public static void syncForPlayer(ServerPlayer player) {
        if (player == null || !player.level().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
        if (acOpt.isPresent()) {
            FrameboundSavedData.ActiveClusterState ac = acOpt.get();
            Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
            if (clOpt.isPresent() && ac.islandIndex() >= 0 && ac.islandIndex() < clOpt.get().islands.size()) {
                FrameboundSavedData.GalleryIslandNode island = clOpt.get().islands.get(ac.islandIndex());
                savedData.getMemorySlot(island.canonicalSlotIndex).ifPresent(slot ->
                        syncContext(memoryLevel, slot, island, ac.clusterIndex(), ac.islandIndex()));
                return;
            }
        }
        savedData.getActiveMemorySlot(player.getUUID())
                .flatMap(savedData::getMemorySlot)
                .ifPresent(slot -> syncContext(memoryLevel, slot, null, -1, -1));
    }

    public static void syncContext(
            ServerLevel memoryLevel,
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode islandOrNull,
            int clusterIndex
    ) {
        syncContext(memoryLevel, slot, islandOrNull, clusterIndex, -1);
    }

    public static void syncContext(
            ServerLevel memoryLevel,
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode islandOrNull,
            int clusterIndex,
            int islandIndex
    ) {
        if (memoryLevel == null || slot == null) {
            return;
        }
        MinecraftServer server = memoryLevel.getServer();
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        String ctxKey = PaintingViewpointManager.buildContextKey(slot.slotIndex, clusterIndex, islandIndex);
        String ctxTag = CreatureSnapshotHelper.CTX_TAG_PREFIX + ctxKey;
        boolean frozen = slot.creaturesFrozen;

        AABB box = contextBoundingBox(memoryLevel, slot, islandOrNull);
        if (savedData.isCreatureContextPopulated(ctxKey)) {
            PENDING_SYNCS.remove(ctxKey);
            List<Mob> existing = memoryLevel.getEntitiesOfClass(
                    Mob.class,
                    box,
                    m -> m.entityTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG) && m.entityTags().contains(ctxTag)
            );
            for (Mob mob : existing) {
                applyMemoryMobState(mob, frozen || CreatureSnapshotHelper.mustStayFrozenInMemory(mob), slot.locked);
                MOB_HOMES.computeIfAbsent(mob.getUUID(), id -> new MobHome(
                        ctxKey, slot.slotIndex, Math.max(slot.maxRange, slot.coreRadius),
                        mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getYHeadRot(), mob.getXRot()
                ));
            }
            return;
        }

        List<PhotoCreatureStorage.CapturedCreatureEntry> entries =
                PhotoCreatureStorage.loadSlotCreatures(server, slot.slotIndex);
        if (entries.isEmpty()) {
            PENDING_SYNCS.remove(ctxKey);
            savedData.markCreatureContextPopulated(ctxKey);
            return;
        }

        int baseCenterX = islandOrNull != null ? islandOrNull.centerX : slot.centerX;
        int baseCenterZ = islandOrNull != null ? islandOrNull.centerZ : slot.centerZ;
        long centerChunkKey = ChunkPos.pack(baseCenterX >> 4, baseCenterZ >> 4);
        if (!memoryLevel.areEntitiesLoaded(centerChunkKey)) {
            PENDING_SYNCS.put(ctxKey, new PendingSync(slot.slotIndex, clusterIndex, islandIndex));
            return;
        }

        List<Mob> existing = memoryLevel.getEntitiesOfClass(
                Mob.class,
                box,
                m -> m.entityTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG) && m.entityTags().contains(ctxTag)
        );
        if (!existing.isEmpty()) {
            savedData.markCreatureContextPopulated(ctxKey);
            PENDING_SYNCS.remove(ctxKey);
            for (Mob mob : existing) {
                applyMemoryMobState(mob, frozen || CreatureSnapshotHelper.mustStayFrozenInMemory(mob), slot.locked);
                MOB_HOMES.computeIfAbsent(mob.getUUID(), id -> new MobHome(
                        ctxKey, slot.slotIndex, Math.max(slot.maxRange, slot.coreRadius),
                        mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getYHeadRot(), mob.getXRot()
                ));
            }
            return;
        }

        for (PhotoCreatureStorage.CapturedCreatureEntry entry : entries) {
            spawnContextEntry(memoryLevel, slot, islandOrNull, ctxKey, ctxTag, entry);
        }
        savedData.markCreatureContextPopulated(ctxKey);
        PENDING_SYNCS.remove(ctxKey);
    }

    private static void spawnContextEntry(
            ServerLevel memoryLevel,
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode islandOrNull,
            String ctxKey,
            String ctxTag,
            PhotoCreatureStorage.CapturedCreatureEntry entry
    ) {
        double baseX;
        double baseY;
        double baseZ;
        double rx;
        double rz;
        float baseYaw;
        Rotation rot;
        if (islandOrNull == null) {
            baseX = slot.centerX + 0.5;
            baseY = slot.centerY;
            baseZ = slot.centerZ + 0.5;
            rx = entry.relX();
            rz = entry.relZ();
            baseYaw = slot.yaw;
            rot = Rotation.NONE;
        } else {
            double[] rotated = GalleryClusterManager.rotateOffset(entry.relX(), entry.relZ(), islandOrNull.rotation);
            baseX = islandOrNull.centerX + 0.5;
            baseY = islandOrNull.centerY;
            baseZ = islandOrNull.centerZ + 0.5;
            rx = rotated[0];
            rz = rotated[1];
            baseYaw = islandOrNull.alignedYaw;
            rot = islandOrNull.rotation;
        }

        double wx = baseX + rx;
        double wy = baseY + entry.relY();
        double wz = baseZ + rz;
        float yaw = Mth.wrapDegrees(baseYaw + entry.relYaw());
        float headYaw = Mth.wrapDegrees(baseYaw + entry.relHeadYaw());

        if (SceneProps.MARKER.equals(entry.entityId())) {
            Entity prop = SceneProps.create(memoryLevel, entry.sanitizedNbt());
            if (prop == null) prop = new com.framebound.entity.ScenePropEntity(memoryLevel, entry.sanitizedNbt());
            prop.snapTo(wx, wy, wz, yaw, entry.pitch());
            prop.addTag(ctxTag);
            prop.addTag(SceneProps.MARKER);
            memoryLevel.addFreshEntity(prop);
            return;
        }
        CompoundTag spawnTag = CreatureSnapshotHelper.prepareSpawnTag(
                entry.sanitizedNbt(), wx, wy, wz, yaw, headYaw, entry.pitch());
        if (!spawnTag.contains("id") && !entry.entityId().isBlank()) {
            spawnTag.putString("id", entry.entityId());
        }
        Entity created = EntityType.loadEntityRecursive(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,memoryLevel.registryAccess(),spawnTag), memoryLevel, net.minecraft.world.entity.EntitySpawnReason.LOAD, e -> e);
        if (!(created instanceof Mob mob)) {
            return;
        }
        mob.snapTo(wx, wy, wz, yaw, entry.pitch());
        mob.setYHeadRot(headYaw);
        mob.yBodyRot = yaw;
        mob.clearFire();
        mob.addTag(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG);
        mob.addTag(ctxTag);
        applyMemoryMobState(mob, slot.creaturesFrozen || CreatureSnapshotHelper.mustStayFrozenInMemory(mob), slot.locked);

        memoryLevel.addFreshEntity(mob);
        MOB_HOMES.put(mob.getUUID(), new MobHome(
                ctxKey, slot.slotIndex, Math.max(slot.maxRange, slot.coreRadius),
                wx, wy, wz, yaw, headYaw, entry.pitch()
        ));
    }

    public static void applyMemoryMobState(Mob mob, boolean frozen) {
        applyMemoryMobState(mob, frozen, false);
    }

    public static void applyMemoryMobState(Mob mob, boolean frozen, boolean locked) {
        mob.setPersistenceRequired();
        mob.setPermanentlyInvulnerable(locked);
        mob.setTarget(null);
        mob.setAggressive(false);
        mob.setNoAi(frozen);
        mob.setNoGravity(frozen);
        mob.setSilent(frozen);
        mob.clearFire();
        if (mob instanceof AbstractPiglin piglin) {
            piglin.setImmuneToZombification(true);
        }
        if (mob instanceof Hoglin hoglin) {
            hoglin.setImmuneToZombification(true);
        }
        if (frozen) {
            mob.setDeltaMovement(Vec3.ZERO);
        }
    }

    public static void updateSlotFrozenState(MinecraftServer server, FrameboundSavedData.MemorySlotData slot) {
        updateSlotState(server, slot);
    }

    public static void updateSlotState(MinecraftServer server, FrameboundSavedData.MemorySlotData slot) {
        if (server == null || slot == null) {
            return;
        }
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        List<String> tags = collectTagsForSlot(savedData, slot.slotIndex);
        for (Entity entity : memoryLevel.getAllEntities()) {
            if (entity instanceof Mob mob && mob.entityTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG)) {
                if (hasAnyTag(mob, tags)) {
                    applyMemoryMobState(mob, slot.creaturesFrozen || CreatureSnapshotHelper.mustStayFrozenInMemory(mob), slot.locked);
                }
            }
        }
    }

    public static void restoreOriginalSlotCreatures(MinecraftServer server, FrameboundSavedData.MemorySlotData slot) {
        if (server == null || slot == null) {
            return;
        }
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return;
        }
        String standaloneCtxKey = PaintingViewpointManager.buildContextKey(slot.slotIndex, -1, -1);
        String standaloneTag = CreatureSnapshotHelper.CTX_TAG_PREFIX + standaloneCtxKey;
        for (Entity entity : List.copyOf(toIterableList(memoryLevel.getAllEntities()))) {
            if (entity.entityTags().contains(SceneProps.MARKER) && entity.entityTags().contains(standaloneTag)) entity.discard();
            if (entity instanceof Mob mob && mob.entityTags().contains(standaloneTag)) {
                MOB_HOMES.remove(mob.getUUID());
                mob.discard();
            }
        }
        FrameboundSavedData.get(server).clearCreatureContextPopulated(standaloneCtxKey);
        PENDING_SYNCS.remove(standaloneCtxKey);
        PhotoCreatureStorage.restoreOriginalSlotCreatures(server, slot.slotIndex);
        if (!memoryLevel.players().isEmpty()) {
            syncContext(memoryLevel, slot, null, -1, -1);
        }
    }

    public static void clearClusterCreatures(ServerLevel memoryLevel, FrameboundSavedData.GalleryClusterRecord cluster) {
        if (memoryLevel == null || cluster == null) {
            return;
        }
        FrameboundSavedData.get(memoryLevel.getServer()).clearClusterCreatureContexts(cluster.clusterIndex);
        String marker = "_c" + cluster.clusterIndex + "_";
        PENDING_SYNCS.keySet().removeIf(k -> k.startsWith("c" + cluster.clusterIndex + "_") || k.contains(marker));
        String prefix = CreatureSnapshotHelper.CTX_TAG_PREFIX + "c" + cluster.clusterIndex + "_";
        for (Entity entity : toIterableList(memoryLevel.getAllEntities())) {
            if (entity.entityTags().contains(SceneProps.MARKER)
                    && entity.entityTags().stream().anyMatch(t -> t.startsWith(prefix) || t.contains(marker))) entity.discard();
            if (entity instanceof Mob mob && mob.entityTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG)) {
                for (String t : mob.entityTags()) {
                    if (t.startsWith(prefix) || t.contains(marker)) {
                        MOB_HOMES.remove(mob.getUUID());
                        mob.discard();
                        break;
                    }
                }
            }
        }
    }

    private static void processPendingSyncs(MinecraftServer server, ServerLevel memoryLevel) {
        if (PENDING_SYNCS.isEmpty() || memoryLevel.players().isEmpty()) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        List<PendingSync> snapshot = new ArrayList<>(PENDING_SYNCS.values());
        for (PendingSync ps : snapshot) {
            Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(ps.slotIndex());
            if (slotOpt.isEmpty()) {
                PENDING_SYNCS.remove(PaintingViewpointManager.buildContextKey(ps.slotIndex(), ps.clusterIndex(), ps.islandIndex()));
                continue;
            }
            FrameboundSavedData.GalleryIslandNode island = null;
            if (ps.clusterIndex() >= 0) {
                Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ps.clusterIndex());
                if (clOpt.isEmpty() || ps.islandIndex() < 0 || ps.islandIndex() >= clOpt.get().islands.size()) {
                    PENDING_SYNCS.remove(PaintingViewpointManager.buildContextKey(ps.slotIndex(), ps.clusterIndex(), ps.islandIndex()));
                    continue;
                }
                island = clOpt.get().islands.get(ps.islandIndex());
            }
            syncContext(memoryLevel, slotOpt.get(), island, ps.clusterIndex(), ps.islandIndex());
        }
    }

    public static void tickMemoryCreatures(MinecraftServer server) {
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return;
        }
        processPendingSyncs(server, memoryLevel);

        if (server.getTickCount() % 5 != 0) {
            return;
        }
        for (Entity entity : memoryLevel.getAllEntities()) {
            if (!(entity instanceof Mob mob) || !mob.entityTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG)) {
                continue;
            }
            mob.setTarget(null);
            mob.setAggressive(false);
            mob.setLastHurtByMob(null);
            if (mob instanceof Creeper creeper) {
                creeper.setSwellDir(-1);
            }
            if (mob.isInvulnerable() && mob.getHealth() < mob.getMaxHealth()) {
                mob.setHealth(mob.getMaxHealth());
            }
            if ((mob.isNoAi() || mob.isInvulnerable()) && mob.getRemainingFireTicks() > 0) {
                mob.clearFire();
            }
            if (!mob.isNoAi()) {
                MobHome home = MOB_HOMES.get(mob.getUUID());
                if (home != null) {
                    double dx = mob.getX() - home.homeX();
                    double dz = mob.getZ() - home.homeZ();
                    double maxAllowed = home.maxRange() + BOUNDARY_EXTRA;
                    if (mob.getY() < home.homeY() - 24.0 || dx * dx + dz * dz > maxAllowed * maxAllowed) {
                        mob.setDeltaMovement(Vec3.ZERO);
                        mob.fallDistance = 0.0f;
                        mob.snapTo(home.homeX(), home.homeY(), home.homeZ(), home.homeYaw(), home.homePitch());
                        mob.setYHeadRot(home.homeHeadYaw());
                    }
                }
            }
        }
    }

    // Only explicit releases carry this tag. Natural mobs and the original scene never do.
    public static boolean recallPortraitCreature(ServerPlayer player, PhotoMetadata photo) {
        ServerLevel level = player.level();
        String prefix = PhotoCreatureStorage.releaseKey(player.getUUID(), photo.photoId());
        var nearest = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(64),
                mob -> mob.isAlive() && mob.distanceToSqr(player) <= 64*64
                        && mob.entityTags().stream().anyMatch(tag -> tag.startsWith(prefix)))
                .stream().min(Comparator.comparingDouble(mob -> mob.distanceToSqr(player)));
        if (nearest.isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.framebound.recall_missing"));
            return false;
        }
        Mob mob = nearest.get();
        if (mob.isVehicle() || mob.isPassenger() || mob.isLeashed()
                || (mob instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isTame() && !pet.isOwnedBy(player))) {
            player.sendOverlayMessage(Component.translatable("message.framebound.recall_busy"));
            return false;
        }
        String marker = mob.entityTags().stream().filter(tag -> tag.startsWith(prefix)).findFirst().orElseThrow();
        int slot;
        try {
            slot = Integer.parseInt(marker.substring(prefix.length(), marker.lastIndexOf(':')));
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            return false;
        }
        if (slot >= 0) {
            var data = FrameboundSavedData.get(player.level().getServer());
            if (data.getMemorySlot(slot).map(s -> s.locked).orElse(true)) {
                player.sendOverlayMessage(Component.translatable("message.framebound.memory_locked"));
                return false;
            }
            if (!PhotoCreatureStorage.removeRelease(player.level().getServer(),slot,marker)) {
                player.sendOverlayMessage(Component.translatable("message.framebound.recall_failed"));
                return false;
            }
        }
        var name = mob.getDisplayName();
        Vec3 pos = mob.getBoundingBox().getCenter();
        MOB_HOMES.remove(mob.getUUID());
        mob.discard();
        level.playSound(null,pos.x,pos.y,pos.z,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.6f,.85f);
        level.sendParticles(ParticleTypes.END_ROD,pos.x,pos.y,pos.z,8,.22,.28,.22,.015);
        player.sendOverlayMessage(Component.translatable("message.framebound.recalled",name).withStyle(ChatFormatting.GREEN));
        return true;
    }

    public static boolean releasePortraitCreature(
            ServerPlayer player,
            PhotoMetadata photo,
            Vec3 requestedPos,
            float yaw
    ) {
        if (player == null || photo == null) {
            return false;
        }
        Optional<PhotoCreatureStorage.PortraitCreatureData> dataOpt =
                PhotoCreatureStorage.loadPortraitCreature(player.level().getServer(), photo.photoId());
        if (dataOpt.isEmpty()) {
            player.sendOverlayMessage(
                    Component.translatable("message.framebound.creature_release_missing").withStyle(ChatFormatting.YELLOW));
            return false;
        }

        ServerLevel level = player.level();
        boolean inMemoryWorld = level.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY);
        FrameboundSavedData savedData = FrameboundSavedData.get(player.level().getServer());
        FrameboundSavedData.MemorySlotData targetSlot = null;
        FrameboundSavedData.GalleryIslandNode targetIsland = null;
        int clusterIdx = -1;
        int islandIdx = -1;

        if (inMemoryWorld) {
            Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
            if (acOpt.isPresent()) {
                FrameboundSavedData.ActiveClusterState ac = acOpt.get();
                Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
                if (clOpt.isPresent() && ac.islandIndex() >= 0 && ac.islandIndex() < clOpt.get().islands.size()) {
                    targetIsland = clOpt.get().islands.get(ac.islandIndex());
                    targetSlot = savedData.getMemorySlot(targetIsland.canonicalSlotIndex).orElse(null);
                    clusterIdx = ac.clusterIndex();
                    islandIdx = ac.islandIndex();
                }
            }
            if (targetSlot == null) {
                targetSlot = savedData.getActiveMemorySlot(player.getUUID())
                        .flatMap(savedData::getMemorySlot)
                        .orElse(null);
            }
            if (targetSlot != null && targetSlot.locked) {
                player.sendOverlayMessage(
                        Component.translatable("message.framebound.memory_locked").withStyle(ChatFormatting.YELLOW));
                return false;
            }
        }

        Vec3 spawnPos = resolveSafeReleasePos(level, requestedPos);
        PhotoCreatureStorage.PortraitCreatureData data = dataOpt.get();
        CompoundTag spawnTag = CreatureSnapshotHelper.prepareSpawnTag(
                data.sanitizedNbt(), spawnPos.x, spawnPos.y, spawnPos.z, yaw, yaw, 0.0f);
        if (!spawnTag.contains("id") && !data.entityId().isBlank()) {
            spawnTag.putString("id", data.entityId());
        }
        Entity created = EntityType.loadEntityRecursive(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,level.registryAccess(),spawnTag), level, net.minecraft.world.entity.EntitySpawnReason.LOAD, e -> e);
        if (!(created instanceof Mob mob)) {
            player.sendOverlayMessage(
                    Component.translatable("message.framebound.creature_release_missing").withStyle(ChatFormatting.RED));
            return false;
        }

        mob.snapTo(spawnPos.x, spawnPos.y, spawnPos.z, yaw, 0.0f);
        mob.setYHeadRot(yaw);
        mob.yBodyRot = yaw;
        mob.clearFire();

        String marker = PhotoCreatureStorage.releaseKey(player.getUUID(),photo.photoId())
                + (targetSlot == null ? -1 : targetSlot.slotIndex) + ":" + mob.getUUID();
        if (!mob.addTag(marker)) return false;
        if (inMemoryWorld && targetSlot != null) {
            String ctxKey = PaintingViewpointManager.buildContextKey(targetSlot.slotIndex, clusterIdx, islandIdx);
            mob.addTag(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG);
            mob.addTag(CreatureSnapshotHelper.CTX_TAG_PREFIX + ctxKey);
            applyMemoryMobState(mob, targetSlot.creaturesFrozen || CreatureSnapshotHelper.mustStayFrozenInMemory(mob), targetSlot.locked);
            MOB_HOMES.put(mob.getUUID(), new MobHome(
                    ctxKey, targetSlot.slotIndex, Math.max(targetSlot.maxRange, targetSlot.coreRadius),
                    spawnPos.x, spawnPos.y, spawnPos.z, yaw, yaw, 0.0f
            ));

            if (!level.addFreshEntity(mob)) {
                MOB_HOMES.remove(mob.getUUID());
                return false;
            }
            // Only the live slot gets provenance. Never mutate the reusable portrait.
            CompoundTag liveNbt = data.sanitizedNbt().copy();
            var tags = new net.minecraft.nbt.ListTag();
            tags.add(net.minecraft.nbt.StringTag.valueOf(marker));
            liveNbt.put("Tags", tags);
            List<PhotoCreatureStorage.CapturedCreatureEntry> current =
                    new ArrayList<>(PhotoCreatureStorage.loadSlotCreatures(player.level().getServer(), targetSlot.slotIndex));
            double baseX = targetIsland == null ? targetSlot.centerX + 0.5 : targetIsland.centerX + 0.5;
            double baseY = targetIsland == null ? targetSlot.centerY : targetIsland.centerY;
            double baseZ = targetIsland == null ? targetSlot.centerZ + 0.5 : targetIsland.centerZ + 0.5;
            float baseYaw = targetIsland == null ? targetSlot.yaw : targetIsland.alignedYaw;
            Rotation rot = targetIsland == null ? Rotation.NONE : targetIsland.rotation;
            double[] unrot = GalleryClusterManager.unrotateOffset(spawnPos.x - baseX, spawnPos.z - baseZ, rot);
            float relYaw = Mth.wrapDegrees(yaw - baseYaw);
            current.add(new PhotoCreatureStorage.CapturedCreatureEntry(
                    data.entityId(), data.displayName(), data.rare(),
                    unrot[0], spawnPos.y - baseY, unrot[1],
                    relYaw, relYaw, 0.0f, liveNbt
            ));
            PhotoCreatureStorage.saveSlotCreatures(player.level().getServer(), targetSlot.slotIndex, current, false);
        } else if (!level.addFreshEntity(mob)) {
            return false;
        }
        level.playSound(null, spawnPos.x, spawnPos.y, spawnPos.z,
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.3f);
        level.sendParticles(ParticleTypes.END_ROD,
                spawnPos.x, spawnPos.y + mob.getBbHeight() * 0.5, spawnPos.z,
                20, 0.35, 0.45, 0.35, 0.03);
        PhotoTravelService.broadcastVisualEffect(level, spawnPos.x, spawnPos.y, spawnPos.z, 48.0,
                new ModPayloads.VisualEffectPayload(
                        ModPayloads.VisualEffectKind.CREATURE_SUMMON,
                        spawnPos.x, spawnPos.y, spawnPos.z,
                        yaw, 0.0f,
                        mob.getBbWidth(), mob.getBbHeight(),
                        mob.getId(),
                        data.rare() ? 0xFFE066 : 0x6BF0AA
                ));
        player.sendOverlayMessage(
                Component.translatable("message.framebound.creature_released", mob.getDisplayName())
                        .withStyle(ChatFormatting.GREEN));
        return true;
    }

    private static Vec3 resolveSafeReleasePos(ServerLevel level, Vec3 requested) {
        BlockPos base = BlockPos.containing(requested);
        if (level.getBlockState(base).getCollisionShape(level, base).isEmpty()) {
            return requested;
        }
        return SafeTeleportHelper.findSafeSpot(level, requested.x, requested.y + 1.0, requested.z, true)
                .orElse(new Vec3(requested.x, requested.y + 1.0, requested.z));
    }

    private static AABB contextBoundingBox(
            ServerLevel level,
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode island
    ) {
        int r = Math.max(slot.maxRange, slot.coreRadius) + 24;
        int cx = island != null ? island.centerX : slot.centerX;
        int cz = island != null ? island.centerZ : slot.centerZ;
        return new AABB(cx - r, level.getMinY(), cz - r, cx + r, level.getMaxY() + 1, cz + r);
    }

    private static List<String> collectTagsForSlot(FrameboundSavedData savedData, int slotIndex) {
        List<String> tags = new ArrayList<>();
        tags.add(CreatureSnapshotHelper.CTX_TAG_PREFIX + PaintingViewpointManager.buildContextKey(slotIndex, -1, -1));
        for (FrameboundSavedData.GalleryClusterRecord cl : savedData.findClustersByCanonicalSlot(slotIndex)) {
            for (int i = 0; i < cl.islands.size(); i++) {
                if (cl.islands.get(i).canonicalSlotIndex == slotIndex) {
                    tags.add(CreatureSnapshotHelper.CTX_TAG_PREFIX
                            + PaintingViewpointManager.buildContextKey(slotIndex, cl.clusterIndex, i));
                }
            }
        }
        return tags;
    }

    private static boolean hasAnyTag(Mob mob, List<String> tags) {
        for (String t : tags) {
            if (mob.entityTags().contains(t)) {
                return true;
            }
        }
        return false;
    }

    private static List<Entity> toIterableList(Iterable<Entity> all) {
        List<Entity> out = new ArrayList<>();
        for (Entity e : all) {
            out.add(e);
        }
        return out;
    }
}
