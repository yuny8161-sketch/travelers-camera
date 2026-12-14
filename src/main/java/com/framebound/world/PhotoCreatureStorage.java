package com.framebound.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persists captured scene creatures (current + original backup for reset) and single-target
 * releasable portrait creatures as compressed NBT files under world/data/framebound_creatures/.
 */
public final class PhotoCreatureStorage {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-creatures");

    private PhotoCreatureStorage() {
    }

    public record CapturedCreatureEntry(
            String entityId,
            String displayName,
            boolean rare,
            double relX,
            double relY,
            double relZ,
            float relYaw,
            float relHeadYaw,
            float pitch,
            CompoundTag sanitizedNbt
    ) {
        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("entityId", entityId != null ? entityId : "");
            tag.putString("displayName", displayName != null ? displayName : "");
            tag.putBoolean("rare", rare);
            tag.putDouble("relX", relX);
            tag.putDouble("relY", relY);
            tag.putDouble("relZ", relZ);
            tag.putFloat("relYaw", relYaw);
            tag.putFloat("relHeadYaw", relHeadYaw);
            tag.putFloat("pitch", pitch);
            if (sanitizedNbt != null) {
                tag.put("nbt", sanitizedNbt.copy());
            }
            return tag;
        }

        public static CapturedCreatureEntry fromTag(CompoundTag tag) {
            return new CapturedCreatureEntry(
                    tag.getString("entityId"),
                    tag.getString("displayName"),
                    tag.getBoolean("rare"),
                    tag.getDouble("relX"),
                    tag.getDouble("relY"),
                    tag.getDouble("relZ"),
                    tag.getFloat("relYaw"),
                    tag.getFloat("relHeadYaw"),
                    tag.getFloat("pitch"),
                    tag.contains("nbt", Tag.TAG_COMPOUND) ? tag.getCompound("nbt").copy() : new CompoundTag()
            );
        }
    }

    public record PortraitCreatureData(
            String entityId,
            String displayName,
            boolean rare,
            CompoundTag sanitizedNbt
    ) {
        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("entityId", entityId != null ? entityId : "");
            tag.putString("displayName", displayName != null ? displayName : "");
            tag.putBoolean("rare", rare);
            if (sanitizedNbt != null) {
                tag.put("nbt", sanitizedNbt.copy());
            }
            return tag;
        }

        public static PortraitCreatureData fromTag(CompoundTag tag) {
            return new PortraitCreatureData(
                    tag.getString("entityId"),
                    tag.getString("displayName"),
                    tag.getBoolean("rare"),
                    tag.contains("nbt", Tag.TAG_COMPOUND) ? tag.getCompound("nbt").copy() : new CompoundTag()
            );
        }
    }

    private static Path resolveDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("framebound_creatures");
    }

    private static Path resolveSlotPath(MinecraftServer server, int slotIndex, boolean original) {
        String suffix = original ? "_orig.nbt.gz" : ".nbt.gz";
        return resolveDir(server).resolve("slot_" + slotIndex + suffix);
    }

    private static Path resolvePortraitPath(MinecraftServer server, UUID photoId) {
        return resolveDir(server).resolve("portrait_" + photoId + ".nbt.gz");
    }

    public static void saveSlotCreatures(
            MinecraftServer server,
            int slotIndex,
            List<CapturedCreatureEntry> entries,
            boolean alsoSaveOriginal
    ) {
        if (server == null || slotIndex < 0) {
            return;
        }
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        if (entries != null) {
            for (CapturedCreatureEntry entry : entries) {
                list.add(entry.toTag());
            }
        }
        root.put("creatures", list);

        Path livePath = resolveSlotPath(server, slotIndex, false);
        writeCompressedAtomic(livePath, root);
        if (alsoSaveOriginal) {
            writeCompressedAtomic(resolveSlotPath(server, slotIndex, true), root);
        }
    }

    public static List<CapturedCreatureEntry> loadSlotCreatures(MinecraftServer server, int slotIndex) {
        if (server == null || slotIndex < 0) {
            return List.of();
        }
        return readCreatureList(resolveSlotPath(server, slotIndex, false));
    }

    public static List<CapturedCreatureEntry> restoreOriginalSlotCreatures(MinecraftServer server, int slotIndex) {
        if (server == null || slotIndex < 0) {
            return List.of();
        }
        Path origPath = resolveSlotPath(server, slotIndex, true);
        Path livePath = resolveSlotPath(server, slotIndex, false);
        if (!Files.isRegularFile(origPath)) {
            return loadSlotCreatures(server, slotIndex);
        }
        try {
            Files.createDirectories(livePath.getParent());
            Files.copy(origPath, livePath, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.warn("Failed to restore original creatures for slot {}", slotIndex, e);
        }
        return readCreatureList(livePath);
    }

    public static void savePortraitCreature(MinecraftServer server, UUID photoId, PortraitCreatureData data) {
        if (server == null || photoId == null || data == null) {
            return;
        }
        writeCompressedAtomic(resolvePortraitPath(server, photoId), data.toTag());
    }

    public static Optional<PortraitCreatureData> loadPortraitCreature(MinecraftServer server, UUID photoId) {
        if (server == null || photoId == null) {
            return Optional.empty();
        }
        Path path = resolvePortraitPath(server, photoId);
        if (!Files.isRegularFile(path)) {
            return Optional.empty();
        }
        try {
            CompoundTag tag = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
            PortraitCreatureData data = PortraitCreatureData.fromTag(tag);
            if (data.sanitizedNbt().isEmpty() && data.entityId().isBlank()) {
                return Optional.empty();
            }
            return Optional.of(data);
        } catch (IOException e) {
            LOGGER.warn("Failed to load portrait creature for {}", photoId, e);
            return Optional.empty();
        }
    }

    private static List<CapturedCreatureEntry> readCreatureList(Path path) {
        if (!Files.isRegularFile(path)) {
            return List.of();
        }
        try {
            CompoundTag root = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
            ListTag list = root.getList("creatures", Tag.TAG_COMPOUND);
            List<CapturedCreatureEntry> result = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                result.add(CapturedCreatureEntry.fromTag(list.getCompound(i)));
            }
            return result;
        } catch (IOException e) {
            LOGGER.warn("Failed to read creature snapshot {}", path, e);
            return List.of();
        }
    }

    static String releaseKey(UUID owner, UUID photo) {
        return "framebound_release:" + owner + ":" + photo + ":";
    }

    static boolean removeTaggedEntry(ListTag entries, String marker) {
        return entries.removeIf(entry -> entry instanceof CompoundTag record
                && record.getCompound("nbt").getList("Tags",Tag.TAG_STRING)
                .contains(net.minecraft.nbt.StringTag.valueOf(marker)));
    }

    static boolean removeRelease(MinecraftServer server, int slot, String marker) {
        Path path = resolveSlotPath(server,slot,false);
        if (!Files.exists(path)) return true;
        try {
            CompoundTag root = NbtIo.readCompressed(path,NbtAccounter.unlimitedHeap());
            ListTag entries = root.getList("creatures",Tag.TAG_COMPOUND);
            boolean changed = removeTaggedEntry(entries, marker);
            return !changed || writeCompressedAtomic(path,root);
        } catch (IOException e) {
            LOGGER.warn("Failed to update creature snapshot {}",path,e);
            return false;
        }
    }

    private static boolean writeCompressedAtomic(Path target, CompoundTag tag) {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.createDirectories(target.getParent());
            NbtIo.writeCompressed(tag, tmp);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            LOGGER.error("Failed to save creature NBT {}", target, e);
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
            return false;
        }
    }
}
