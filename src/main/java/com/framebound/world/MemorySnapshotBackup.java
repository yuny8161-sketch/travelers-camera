package com.framebound.world;

import com.framebound.FrameboundMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Saves and restores compressed pristine backups of each memory painting slot
 * so players can freely build or sculpt inside a painting and reset it in one click.
 */
public final class MemorySnapshotBackup {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-backup");
    public static final int SECTION_CELLS = 4096;

    private MemorySnapshotBackup() {
    }

    public record RestoredChunkData(
            int chunkX,
            int chunkZ,
            int chunkDistSq,
            List<CompoundTag> sections,
            List<CompoundTag> blockEntities
    ) {
    }

    public static byte[] packByteIndices(int[] indices) {
        if (indices == null || indices.length != SECTION_CELLS) {
            throw new IllegalArgumentException("Expected 4096 section indices");
        }
        byte[] packed = new byte[SECTION_CELLS];
        for (int i = 0; i < SECTION_CELLS; i++) {
            packed[i] = (byte) (indices[i] & 0xFF);
        }
        return packed;
    }

    public static int[] unpackByteIndices(byte[] packed) {
        if (packed == null || packed.length != SECTION_CELLS) {
            throw new IllegalArgumentException("Expected 4096 packed byte indices");
        }
        int[] indices = new int[SECTION_CELLS];
        for (int i = 0; i < SECTION_CELLS; i++) {
            indices[i] = packed[i] & 0xFF;
        }
        return indices;
    }

    private static Path resolveBackupPath(MinecraftServer server, int slotIndex) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("framebound_snapshots")
                .resolve("slot_" + slotIndex + ".nbt.gz");
    }

    public static boolean hasBackup(MinecraftServer server, int slotIndex) {
        return slotIndex >= 0 && Files.isRegularFile(resolveBackupPath(server, slotIndex));
    }

    public static void saveSlotBackup(
            MinecraftServer server,
            ServerLevel memoryLevel,
            FrameboundSavedData.MemorySlotData slot
    ) {
        if (slot == null || memoryLevel == null) {
            return;
        }
        int pad = MemorySnapshotBuilder.RIM_WIDTH + 6;
        int minChunkX = (slot.minX - pad) >> 4;
        int maxChunkX = (slot.maxX + pad) >> 4;
        int minChunkZ = (slot.minZ - pad) >> 4;
        int maxChunkZ = (slot.maxZ + pad) >> 4;

        HolderLookup.Provider registries = server.registryAccess();
        ListTag chunkList = new ListTag();

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                LevelChunk chunk = memoryLevel.getChunk(cx, cz);
                CompoundTag chunkTag = serializeChunk(chunk, registries);
                if (chunkTag != null) {
                    chunkList.add(chunkTag);
                }
            }
        }

        CompoundTag root = new CompoundTag();
        root.putInt("slotIndex", slot.slotIndex);
        root.putInt("minChunkX", minChunkX);
        root.putInt("maxChunkX", maxChunkX);
        root.putInt("minChunkZ", minChunkZ);
        root.putInt("maxChunkZ", maxChunkZ);
        root.put("chunks", chunkList);

        Path target = resolveBackupPath(server, slot.slotIndex);
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.createDirectories(target.getParent());
            NbtIo.writeCompressed(root, tmp);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.error("Failed to save snapshot backup for slot {}", slot.slotIndex, e);
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }

    private static CompoundTag serializeChunk(LevelChunk chunk, HolderLookup.Provider registries) {
        ListTag sectionsTag = new ListTag();
        LevelChunkSection[] sections = chunk.getSections();
        for (int secIdx = 0; secIdx < sections.length; secIdx++) {
            LevelChunkSection sec = sections[secIdx];
            if (sec.hasOnlyAir()) {
                continue;
            }

            List<BlockState> palette = new ArrayList<>();
            Map<BlockState, Integer> paletteIds = new HashMap<>();
            int[] indices = new int[SECTION_CELLS];

            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = sec.getBlockState(x, y, z);
                        Integer id = paletteIds.get(state);
                        if (id == null) {
                            id = palette.size();
                            palette.add(state);
                            paletteIds.put(state, id);
                        }
                        indices[(y << 8) | (z << 4) | x] = id;
                    }
                }
            }

            ListTag paletteTag = new ListTag();
            for (BlockState state : palette) {
                paletteTag.add(NbtUtils.writeBlockState(state));
            }

            CompoundTag secTag = new CompoundTag();
            secTag.putInt("secY", chunk.getSectionYFromSectionIndex(secIdx));
            secTag.put("palette", paletteTag);
            if (palette.size() <= 256) {
                secTag.putByteArray("b", packByteIndices(indices));
            } else {
                secTag.put("i", new IntArrayTag(indices));
            }
            sectionsTag.add(secTag);
        }

        ListTag beTagList = new ListTag();
        for (BlockPos bePos : chunk.getBlockEntitiesPos()) {
            BlockEntity be = chunk.getBlockEntity(bePos);
            if (isSafeDecorativeBlockEntity(be)) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("x", bePos.getX());
                entry.putInt("y", bePos.getY());
                entry.putInt("z", bePos.getZ());
                entry.put("data", be.saveWithoutMetadata(registries));
                beTagList.add(entry);
            }
        }

        if (sectionsTag.isEmpty() && beTagList.isEmpty()) {
            return null;
        }

        CompoundTag chunkTag = new CompoundTag();
        chunkTag.putInt("cx", chunk.getPos().x);
        chunkTag.putInt("cz", chunk.getPos().z);
        chunkTag.put("sections", sectionsTag);
        if (!beTagList.isEmpty()) {
            chunkTag.put("bes", beTagList);
        }
        return chunkTag;
    }

    public static boolean restoreSlotBackup(
            MinecraftServer server,
            FrameboundSavedData.MemorySlotData slot,
            ServerPlayer requester
    ) {
        if (MemorySnapshotCopyQueue.isSlotPending(slot.slotIndex)) {
            if (requester != null) {
                requester.displayClientMessage(
                        Component.translatable("message.framebound.memory_reset_busy").withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
            return false;
        }

        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return false;
        }

        Path backupPath = resolveBackupPath(server, slot.slotIndex);
        if (!Files.isRegularFile(backupPath)) {
            if (requester != null) {
                requester.displayClientMessage(
                        Component.translatable("message.framebound.memory_reset_unavailable").withStyle(ChatFormatting.RED),
                        true
                );
            }
            return false;
        }

        CompoundTag root;
        try {
            root = NbtIo.readCompressed(backupPath, NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            LOGGER.error("Failed to read snapshot backup for slot {}", slot.slotIndex, e);
            if (requester != null) {
                requester.displayClientMessage(
                        Component.translatable("message.framebound.memory_reset_unavailable").withStyle(ChatFormatting.RED),
                        true
                );
            }
            return false;
        }

        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        for (FrameboundSavedData.GalleryClusterRecord cluster : savedData.findClustersByCanonicalSlot(slot.slotIndex)) {
            GalleryClusterManager.dismantleCluster(server, cluster, null);
        }
        // Clear any blocks placed beyond the backed-up chunk perimeter too
        for (long packed : List.copyOf(slot.playerPlacedBlocks)) {
            BlockPos pos = BlockPos.of(packed);
            memoryLevel.removeBlockEntity(pos);
            memoryLevel.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        slot.playerPlacedBlocks.clear();
        savedData.setDirty();

        // Remove dropped items left in the painting
        int pad = MemorySnapshotBuilder.RIM_WIDTH + 16;
        AABB slotBox = new AABB(
                slot.minX - pad, memoryLevel.getMinBuildHeight(), slot.minZ - pad,
                slot.maxX + pad, memoryLevel.getMaxBuildHeight(), slot.maxZ + pad
        );
        for (ItemEntity item : memoryLevel.getEntitiesOfClass(ItemEntity.class, slotBox)) {
            item.discard();
        }

        int centerChunkX = slot.centerX >> 4;
        int centerChunkZ = slot.centerZ >> 4;

        Map<Long, RestoredChunkData> chunkMap = new HashMap<>();
        ListTag chunksTag = root.getList("chunks", Tag.TAG_COMPOUND);
        for (int i = 0; i < chunksTag.size(); i++) {
            CompoundTag cTag = chunksTag.getCompound(i);
            int cx = cTag.getInt("cx");
            int cz = cTag.getInt("cz");
            ListTag secList = cTag.getList("sections", Tag.TAG_COMPOUND);
            List<CompoundTag> secs = new ArrayList<>(secList.size());
            for (int s = 0; s < secList.size(); s++) {
                secs.add(secList.getCompound(s));
            }
            ListTag beList = cTag.getList("bes", Tag.TAG_COMPOUND);
            List<CompoundTag> bes = new ArrayList<>(beList.size());
            for (int b = 0; b < beList.size(); b++) {
                bes.add(beList.getCompound(b));
            }
            int cdx = cx - centerChunkX;
            int cdz = cz - centerChunkZ;
            chunkMap.put(ChunkPos.asLong(cx, cz), new RestoredChunkData(cx, cz, cdx * cdx + cdz * cdz, secs, bes));
        }

        int minCx = root.contains("minChunkX") ? root.getInt("minChunkX") : ((slot.minX - MemorySnapshotBuilder.RIM_WIDTH - 6) >> 4);
        int maxCx = root.contains("maxChunkX") ? root.getInt("maxChunkX") : ((slot.maxX + MemorySnapshotBuilder.RIM_WIDTH + 6) >> 4);
        int minCz = root.contains("minChunkZ") ? root.getInt("minChunkZ") : ((slot.minZ - MemorySnapshotBuilder.RIM_WIDTH - 6) >> 4);
        int maxCz = root.contains("maxChunkZ") ? root.getInt("maxChunkZ") : ((slot.maxZ + MemorySnapshotBuilder.RIM_WIDTH + 6) >> 4);

        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                long key = ChunkPos.asLong(cx, cz);
                if (!chunkMap.containsKey(key)) {
                    int cdx = cx - centerChunkX;
                    int cdz = cz - centerChunkZ;
                    chunkMap.put(key, new RestoredChunkData(cx, cz, cdx * cdx + cdz * cdz, List.of(), List.of()));
                }
            }
        }

        List<RestoredChunkData> immediate = new ArrayList<>();
        List<RestoredChunkData> deferred = new ArrayList<>();
        for (RestoredChunkData chunkData : chunkMap.values()) {
            if (chunkData.chunkDistSq() <= 4) {
                immediate.add(chunkData);
            } else {
                deferred.add(chunkData);
            }
        }
        immediate.sort(Comparator.comparingInt(RestoredChunkData::chunkDistSq));
        deferred.sort(Comparator.comparingInt(RestoredChunkData::chunkDistSq));

        HolderLookup.Provider registries = server.registryAccess();
        HolderLookup.RegistryLookup<Block> blockLookup = registries.lookupOrThrow(Registries.BLOCK);
        for (RestoredChunkData chunkData : immediate) {
            restoreChunk(server, memoryLevel, registries, blockLookup, chunkData);
        }
        PaintingCreatureManager.restoreOriginalSlotCreatures(server, slot);

        // Safely relocate players in this slot if their spot is now inside solid blocks
        for (ServerPlayer p : List.copyOf(memoryLevel.players())) {
            int pSlot = savedData.getActiveMemorySlot(p.getUUID()).orElse(-1);
            if (pSlot == slot.slotIndex) {
                BlockPos feet = p.blockPosition();
                if (!SafeTeleportHelper.isAirSafePos(memoryLevel, feet)) {
                    p.fallDistance = 0.0f;
                    p.teleportTo(memoryLevel, slot.centerX + 0.5, slot.centerY, slot.centerZ + 0.5, Set.of(), p.getYRot(), p.getXRot());
                }
            }
        }

        if (deferred.isEmpty()) {
            if (requester != null) {
                requester.displayClientMessage(
                        Component.translatable("message.framebound.memory_reset_done", slot.title).withStyle(ChatFormatting.GOLD),
                        true
                );
            }
        } else {
            MemorySnapshotCopyQueue.enqueueRestore(new MemorySnapshotCopyQueue.RestoreTask(
                    requester != null ? requester.getUUID() : null,
                    memoryLevel.dimension(),
                    slot.slotIndex,
                    slot.title,
                    deferred
            ));
            if (requester != null) {
                requester.displayClientMessage(
                        Component.translatable("message.framebound.memory_reset_started", slot.title).withStyle(ChatFormatting.AQUA),
                        true
                );
            }
        }
        return true;
    }

    public static void restoreChunk(
            MinecraftServer server,
            ServerLevel memoryLevel,
            HolderLookup.Provider registries,
            HolderLookup.RegistryLookup<Block> blockLookup,
            RestoredChunkData data
    ) {
        LevelChunk dstChunk = memoryLevel.getChunk(data.chunkX(), data.chunkZ());
        ThreadedLevelLightEngine lightEngine = memoryLevel.getChunkSource().getLightEngine();

        for (BlockPos bePos : new ArrayList<>(dstChunk.getBlockEntitiesPos())) {
            memoryLevel.removeBlockEntity(bePos);
        }

        LevelChunkSection[] sections = dstChunk.getSections();
        for (int secIdx = 0; secIdx < sections.length; secIdx++) {
            LevelChunkSection sec = sections[secIdx];
            if (sec.hasOnlyAir()) {
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!sec.getBlockState(x, y, z).isAir()) {
                            sec.setBlockState(x, y, z, Blocks.AIR.defaultBlockState(), false);
                        }
                    }
                }
            }
            lightEngine.updateSectionStatus(
                    SectionPos.of(dstChunk.getPos(), dstChunk.getSectionYFromSectionIndex(secIdx)),
                    true
            );
        }

        BlockState air = Blocks.AIR.defaultBlockState();
        for (CompoundTag secTag : data.sections()) {
            int secY = secTag.getInt("secY");
            int secIdx = dstChunk.getSectionIndex(secY << 4);
            if (secIdx < 0 || secIdx >= sections.length) {
                continue;
            }
            ListTag paletteTag = secTag.getList("palette", Tag.TAG_COMPOUND);
            BlockState[] palette = new BlockState[paletteTag.size()];
            for (int p = 0; p < paletteTag.size(); p++) {
                palette[p] = NbtUtils.readBlockState(blockLookup, paletteTag.getCompound(p));
            }
            int[] indices = secTag.contains("b", Tag.TAG_BYTE_ARRAY)
                    ? unpackByteIndices(secTag.getByteArray("b"))
                    : secTag.getIntArray("i");
            if (indices.length != SECTION_CELLS || palette.length == 0) {
                continue;
            }

            LevelChunkSection dstSec = sections[secIdx];
            boolean wasEmpty = dstSec.hasOnlyAir();
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int idx = indices[(y << 8) | (z << 4) | x];
                        BlockState state = (idx >= 0 && idx < palette.length) ? palette[idx] : air;
                        if (!state.isAir()) {
                            dstSec.setBlockState(x, y, z, state, false);
                            if (state.hasBlockEntity()) SceneProps.restoreShell(dstChunk,
                                    new BlockPos(dstChunk.getPos().getMinBlockX()+x, (secY << 4)+y, dstChunk.getPos().getMinBlockZ()+z));
                        }
                    }
                }
            }
            if (wasEmpty && !dstSec.hasOnlyAir()) {
                lightEngine.updateSectionStatus(SectionPos.of(dstChunk.getPos(), secY), false);
            }
        }

        for (CompoundTag beEntry : data.blockEntities()) {
            BlockPos pos = new BlockPos(beEntry.getInt("x"), beEntry.getInt("y"), beEntry.getInt("z"));
            BlockState state = dstChunk.getBlockState(pos);
            if (state.hasBlockEntity()) {
                memoryLevel.setBlock(pos, air, Block.UPDATE_KNOWN_SHAPE);
                memoryLevel.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                BlockEntity dstBe = memoryLevel.getBlockEntity(pos);
                if (dstBe != null) {
                    dstBe.loadWithComponents(beEntry.getCompound("data"), registries);
                    dstBe.setChanged();
                }
            }
        }

        ChunkLightingHelper.relightChunk(server, memoryLevel, dstChunk, false, true);
    }

    private static boolean isSafeDecorativeBlockEntity(BlockEntity be) {
        if (be == null || be instanceof Container) {
            return false;
        }
        return be instanceof net.minecraft.world.level.block.entity.SkullBlockEntity
                || be instanceof SignBlockEntity
                || be instanceof BannerBlockEntity
                || be instanceof CampfireBlockEntity;
    }
}
