package com.framebound.world;

import com.framebound.EdgeStyle;
import com.framebound.FrameboundMod;
import com.framebound.PhotoFilter;
import com.framebound.PhotoMetadata;
import com.framebound.WeatherMode;
import com.framebound.entity.PhotoFrameEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class FrameboundSavedData extends SavedData {
    private static final String DATA_NAME = "framebound_state";
    public static final int GRID_STRIDE = 2048;
    public static final int GRID_COLUMNS = 64;
    public static final int SLOT_CENTER_Y = 80;
    public static final int MAX_VIEWPOINTS_PER_SLOT = 6;

    public static final class MemoryViewpoint {
        public UUID viewpointId;
        public double relX;
        public double relY;
        public double relZ;
        public float relYaw;
        public String label;
        public boolean origin;

        public MemoryViewpoint(
                UUID viewpointId,
                double relX,
                double relY,
                double relZ,
                float relYaw,
                String label,
                boolean origin
        ) {
            this.viewpointId = viewpointId != null ? viewpointId : UUID.randomUUID();
            this.relX = relX;
            this.relY = relY;
            this.relZ = relZ;
            this.relYaw = relYaw;
            this.label = label != null ? label : "";
            this.origin = origin;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.store("viewpointId", net.minecraft.core.UUIDUtil.CODEC, viewpointId);
            tag.putDouble("relX", relX);
            tag.putDouble("relY", relY);
            tag.putDouble("relZ", relZ);
            tag.putFloat("relYaw", relYaw);
            tag.putString("label", label != null ? label : "");
            tag.putBoolean("origin", origin);
            return tag;
        }

        public static MemoryViewpoint fromTag(CompoundTag tag) {
            return new MemoryViewpoint(
                    tag.read("viewpointId", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("viewpointId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : UUID.randomUUID(),
                    tag.getDoubleOr("relX", 0d),
                    tag.getDoubleOr("relY", 0d),
                    tag.getDoubleOr("relZ", 0d),
                    tag.getFloatOr("relYaw", 0f),
                    tag.getStringOr("label", ""),
                    tag.contains("origin") && tag.getBooleanOr("origin", false)
            );
        }
    }

    private int nextMemorySlot = 0;
    private int nextClusterIndex = 0;
    private final Map<Integer, MemorySlotData> memorySlots = new HashMap<>();
    private final Map<UUID, ReturnAnchor> playerReturns = new HashMap<>();
    private final Map<UUID, Integer> playerActiveMemorySlot = new HashMap<>();
    private final Map<UUID, ActiveFrameContext> playerActiveFrame = new HashMap<>();
    private final Map<Integer, GalleryClusterRecord> galleryClusters = new HashMap<>();
    private final Map<UUID, ActiveClusterState> playerActiveCluster = new HashMap<>();
    private final Set<String> populatedCreatureContexts = new HashSet<>();

    public static final SavedDataType<FrameboundSavedData> FACTORY = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("framebound", DATA_NAME), FrameboundSavedData::new,
            CompoundTag.CODEC.xmap(FrameboundSavedData::load, data -> data.save(new CompoundTag())), null);

    public static FrameboundSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY);
    }

    public static int slotCenterX(int slotIndex) {
        return (slotIndex % GRID_COLUMNS) * GRID_STRIDE;
    }

    public static int slotCenterZ(int slotIndex) {
        return (slotIndex / GRID_COLUMNS) * GRID_STRIDE;
    }

    public synchronized int allocateSlotIndex() {
        int slot = this.nextMemorySlot++;
        setDirty();
        return slot;
    }

    public synchronized int allocateClusterIndex() {
        int idx = this.nextClusterIndex++;
        setDirty();
        return idx;
    }

    public static int clusterCenterZ(int clusterIndex) {
        return -4096 - clusterIndex * GRID_STRIDE;
    }

    public synchronized void putMemorySlot(MemorySlotData slot) {
        this.memorySlots.put(slot.slotIndex, slot);
        setDirty();
    }

    public synchronized Optional<MemorySlotData> getMemorySlot(int slotIndex) {
        return Optional.ofNullable(this.memorySlots.get(slotIndex));
    }

    public synchronized Optional<ReturnAnchor> getReturnAnchor(UUID playerId) {
        return Optional.ofNullable(this.playerReturns.get(playerId));
    }

    public synchronized void recordDeparture(UUID playerId, ReturnAnchor anchor) {
        // A new outside trip supersedes the previous one. Island hops keep the outside exit.
        if (!PhotoTravelService.isValidReturnDimension(anchor.dimension())) return;
        this.playerReturns.put(playerId, anchor);
        setDirty();
    }

    public synchronized void clearReturnAnchor(UUID playerId) {
        if (this.playerReturns.remove(playerId) != null) {
            setDirty();
        }
    }

    public synchronized void setActiveMemorySlot(UUID playerId, Integer slotIndex) {
        if (slotIndex == null) {
            if (this.playerActiveMemorySlot.remove(playerId) != null) {
                setDirty();
            }
        } else {
            this.playerActiveMemorySlot.put(playerId, slotIndex);
            setDirty();
        }
    }

    public synchronized Optional<Integer> getActiveMemorySlot(UUID playerId) {
        return Optional.ofNullable(this.playerActiveMemorySlot.get(playerId));
    }

    public synchronized void setActiveFrame(UUID playerId, ActiveFrameContext context) {
        if (context == null) {
            if (this.playerActiveFrame.remove(playerId) != null) {
                setDirty();
            }
        } else {
            this.playerActiveFrame.put(playerId, context);
            setDirty();
        }
    }

    public synchronized Optional<ActiveFrameContext> getActiveFrame(UUID playerId) {
        return Optional.ofNullable(this.playerActiveFrame.get(playerId));
    }

    public synchronized void putCluster(GalleryClusterRecord cluster) {
        if (cluster == null) {
            return;
        }
        this.galleryClusters.put(cluster.clusterIndex, cluster);
        setDirty();
    }

    public synchronized Optional<GalleryClusterRecord> getCluster(int clusterIndex) {
        return Optional.ofNullable(this.galleryClusters.get(clusterIndex));
    }

    public synchronized Optional<GalleryClusterRecord> removeCluster(int clusterIndex) {
        GalleryClusterRecord removed = this.galleryClusters.remove(clusterIndex);
        if (removed != null) {
            setDirty();
        }
        return Optional.ofNullable(removed);
    }

    public synchronized List<GalleryClusterRecord> getAllClusters() {
        return List.copyOf(this.galleryClusters.values());
    }

    public synchronized Optional<GalleryClusterRecord> findClusterByWallFrame(UUID wallFrameId) {
        if (wallFrameId == null) {
            return Optional.empty();
        }
        for (GalleryClusterRecord cluster : this.galleryClusters.values()) {
            if (cluster.containsWallFrame(wallFrameId)) {
                return Optional.of(cluster);
            }
        }
        return Optional.empty();
    }

    public synchronized List<GalleryClusterRecord> findClustersByCanonicalSlot(int slotIndex) {
        List<GalleryClusterRecord> out = new ArrayList<>();
        for (GalleryClusterRecord cluster : this.galleryClusters.values()) {
            for (GalleryIslandNode node : cluster.islands) {
                if (node.canonicalSlotIndex == slotIndex) {
                    out.add(cluster);
                    break;
                }
            }
        }
        return out;
    }

    public synchronized Optional<ClusterIslandHit> findClusterIslandAt(int x, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        ClusterIslandHit best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (GalleryClusterRecord cluster : this.galleryClusters.values()) {
            for (int i = 0; i < cluster.islands.size(); i++) {
                GalleryIslandNode node = cluster.islands.get(i);
                if (cx >= node.minChunkX && cx <= node.maxChunkX && cz >= node.minChunkZ && cz <= node.maxChunkZ) {
                    double dx = x - node.centerX;
                    double dz = z - node.centerZ;
                    double dSq = dx * dx + dz * dz;
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        best = new ClusterIslandHit(cluster, i, node);
                    }
                }
            }
        }
        return Optional.ofNullable(best);
    }

    public synchronized Optional<GalleryClusterRecord> findClusterContainingBridgePos(BlockPos pos) {
        for (GalleryClusterRecord cluster : this.galleryClusters.values()) {
            for (GalleryBridgeSpan b : cluster.bridges) {
                if (b.containsBlockPos(pos)) {
                    return Optional.of(cluster);
                }
            }
        }
        return Optional.empty();
    }

    public synchronized void setActiveCluster(UUID playerId, ActiveClusterState state) {
        if (state == null) {
            if (this.playerActiveCluster.remove(playerId) != null) {
                setDirty();
            }
        } else {
            this.playerActiveCluster.put(playerId, state);
            setDirty();
        }
    }

    public synchronized Optional<ActiveClusterState> getActiveCluster(UUID playerId) {
        return Optional.ofNullable(this.playerActiveCluster.get(playerId));
    }

    public synchronized boolean isCreatureContextPopulated(String ctxKey) {
        return ctxKey != null && this.populatedCreatureContexts.contains(ctxKey);
    }

    public synchronized void markCreatureContextPopulated(String ctxKey) {
        if (ctxKey != null && !ctxKey.isBlank() && this.populatedCreatureContexts.add(ctxKey)) {
            setDirty();
        }
    }

    public synchronized void clearCreatureContextPopulated(String ctxKey) {
        if (ctxKey != null && this.populatedCreatureContexts.remove(ctxKey)) {
            setDirty();
        }
    }

    public synchronized void clearClusterCreatureContexts(int clusterIndex) {
        String marker = "_c" + clusterIndex + "_";
        if (this.populatedCreatureContexts.removeIf(key -> key.startsWith("c" + clusterIndex + "_") || key.contains(marker))) {
            setDirty();
        }
    }

    public synchronized Optional<MemorySlotData> findSlotContaining(int x, int z) {
        for (MemorySlotData slot : this.memorySlots.values()) {
            if (x >= slot.minX - 8 && x <= slot.maxX + 8 && z >= slot.minZ - 8 && z <= slot.maxZ + 8) {
                return Optional.of(slot);
            }
        }
        return Optional.empty();
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        tag.putInt("nextMemorySlot", this.nextMemorySlot);
        tag.putInt("nextClusterIndex", this.nextClusterIndex);

        ListTag slotList = new ListTag();
        for (MemorySlotData slot : this.memorySlots.values()) {
            slotList.add(slot.toTag());
        }
        tag.put("memorySlots", slotList);

        ListTag returnList = new ListTag();
        for (Map.Entry<UUID, ReturnAnchor> entry : this.playerReturns.entrySet()) {
            CompoundTag r = entry.getValue().toTag();
            r.store("playerId", net.minecraft.core.UUIDUtil.CODEC, entry.getKey());
            returnList.add(r);
        }
        tag.put("playerReturns", returnList);

        ListTag activeList = new ListTag();
        for (Map.Entry<UUID, Integer> entry : this.playerActiveMemorySlot.entrySet()) {
            CompoundTag a = new CompoundTag();
            a.store("playerId", net.minecraft.core.UUIDUtil.CODEC, entry.getKey());
            a.putInt("slotIndex", entry.getValue());
            activeList.add(a);
        }
        tag.put("playerActiveMemorySlot", activeList);

        ListTag frameList = new ListTag();
        for (Map.Entry<UUID, ActiveFrameContext> entry : this.playerActiveFrame.entrySet()) {
            CompoundTag f = entry.getValue().toTag();
            f.store("playerId", net.minecraft.core.UUIDUtil.CODEC, entry.getKey());
            frameList.add(f);
        }
        tag.put("playerActiveFrame", frameList);

        ListTag clusterList = new ListTag();
        for (GalleryClusterRecord cluster : this.galleryClusters.values()) {
            clusterList.add(cluster.toTag());
        }
        tag.put("galleryClusters", clusterList);

        ListTag activeClusterList = new ListTag();
        for (Map.Entry<UUID, ActiveClusterState> entry : this.playerActiveCluster.entrySet()) {
            CompoundTag c = entry.getValue().toTag();
            c.store("playerId", net.minecraft.core.UUIDUtil.CODEC, entry.getKey());
            activeClusterList.add(c);
        }
        tag.put("playerActiveCluster", activeClusterList);

        ListTag populatedList = new ListTag();
        for (String ctxKey : this.populatedCreatureContexts) {
            populatedList.add(StringTag.valueOf(ctxKey));
        }
        tag.put("populatedCreatureContexts", populatedList);
        return tag;
    }

    public static FrameboundSavedData load(CompoundTag tag) {
        FrameboundSavedData data = new FrameboundSavedData();
        data.nextMemorySlot = tag.getIntOr("nextMemorySlot", 0);
        data.nextClusterIndex = tag.getIntOr("nextClusterIndex", 0);

        ListTag slotList = tag.getListOrEmpty("memorySlots");
        for (int i = 0; i < slotList.size(); i++) {
            MemorySlotData slot = MemorySlotData.fromTag(slotList.getCompoundOrEmpty(i));
            data.memorySlots.put(slot.slotIndex, slot);
        }

        ListTag returnList = tag.getListOrEmpty("playerReturns");
        for (int i = 0; i < returnList.size(); i++) {
            CompoundTag r = returnList.getCompoundOrEmpty(i);
            if (r.read("playerId", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                data.playerReturns.put(r.read("playerId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), ReturnAnchor.fromTag(r));
            }
        }

        ListTag activeList = tag.getListOrEmpty("playerActiveMemorySlot");
        for (int i = 0; i < activeList.size(); i++) {
            CompoundTag a = activeList.getCompoundOrEmpty(i);
            if (a.read("playerId", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                data.playerActiveMemorySlot.put(a.read("playerId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), a.getIntOr("slotIndex", 0));
            }
        }

        ListTag frameList = tag.getListOrEmpty("playerActiveFrame");
        for (int i = 0; i < frameList.size(); i++) {
            CompoundTag f = frameList.getCompoundOrEmpty(i);
            if (f.read("playerId", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                data.playerActiveFrame.put(f.read("playerId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), ActiveFrameContext.fromTag(f));
            }
        }

        if (tag.contains("galleryClusters")) {
            ListTag clusterList = tag.getListOrEmpty("galleryClusters");
            for (int i = 0; i < clusterList.size(); i++) {
                GalleryClusterRecord cluster = GalleryClusterRecord.fromTag(clusterList.getCompoundOrEmpty(i));
                data.galleryClusters.put(cluster.clusterIndex, cluster);
            }
        }

        if (tag.contains("playerActiveCluster")) {
            ListTag acList = tag.getListOrEmpty("playerActiveCluster");
            for (int i = 0; i < acList.size(); i++) {
                CompoundTag c = acList.getCompoundOrEmpty(i);
                if (c.read("playerId", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                    data.playerActiveCluster.put(c.read("playerId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), ActiveClusterState.fromTag(c));
                }
            }
        }

        if (tag.contains("populatedCreatureContexts")) {
            ListTag popList = tag.getListOrEmpty("populatedCreatureContexts");
            for (int i = 0; i < popList.size(); i++) {
                String ctxKey = popList.getString(i).orElseThrow();
                if (!ctxKey.isBlank()) {
                    data.populatedCreatureContexts.add(ctxKey);
                }
            }
        }
        return data;
    }

    public static final class MemorySlotData {
        public final int slotIndex;
        public final UUID photoId;
        public final int centerX;
        public final int centerY;
        public final int centerZ;
        public final int minX;
        public final int maxX;
        public final int minZ;
        public final int maxZ;
        public final int radius;
        public int minY;
        public int maxY;
        public final float yaw;
        public final float pitch;
        public final float zoom;
        public final float fovDegrees;
        public final int maxRange;
        public final int coreRadius;
        public final int horizontalAngle;
        public final boolean cloudRim;
        public final String biomeId;
        public long fixedDayTime;
        public float rainLevel;
        public float thunderLevel;
        public String title;
        public String note;
        public final Set<Long> playerPlacedBlocks;
        public boolean locked;
        public final EdgeStyle edgeStyle;
        public WeatherMode weatherMode;
        public final PhotoFilter filter;
        public final boolean applyFilterInWorld;
        public final List<MemoryViewpoint> viewpoints = new ArrayList<>();
        public int windowDisplayMode = 0;
        public boolean creaturesFrozen = false;
        public boolean lightRepaired = true;

        public MemorySlotData(
                int slotIndex, UUID photoId, int centerX, int centerY, int centerZ,
                int minX, int maxX, int minZ, int maxZ,
                int radius, int minY, int maxY,
                float yaw, float pitch, float zoom, float fovDegrees, int maxRange,
                int coreRadius, int horizontalAngle, boolean cloudRim, String biomeId,
                long fixedDayTime, float rainLevel, float thunderLevel,
                String title, String note, Set<Long> playerPlacedBlocks
        ) {
            this(
                    slotIndex, photoId, centerX, centerY, centerZ,
                    minX, maxX, minZ, maxZ,
                    radius, minY, maxY,
                    yaw, pitch, zoom, fovDegrees, maxRange,
                    coreRadius, horizontalAngle, cloudRim, biomeId,
                    fixedDayTime, rainLevel, thunderLevel,
                    title, note, playerPlacedBlocks, false
            );
        }

        public MemorySlotData(
                int slotIndex, UUID photoId, int centerX, int centerY, int centerZ,
                int minX, int maxX, int minZ, int maxZ,
                int radius, int minY, int maxY,
                float yaw, float pitch, float zoom, float fovDegrees, int maxRange,
                int coreRadius, int horizontalAngle, boolean cloudRim, String biomeId,
                long fixedDayTime, float rainLevel, float thunderLevel,
                String title, String note, Set<Long> playerPlacedBlocks, boolean locked
        ) {
            this(
                    slotIndex, photoId, centerX, centerY, centerZ,
                    minX, maxX, minZ, maxZ,
                    radius, minY, maxY,
                    yaw, pitch, zoom, fovDegrees, maxRange,
                    coreRadius, horizontalAngle, cloudRim, biomeId,
                    fixedDayTime, rainLevel, thunderLevel,
                    title, note, playerPlacedBlocks, locked,
                    cloudRim ? EdgeStyle.CLOUD_LANTERN : EdgeStyle.MINIMAL_MIST,
                    WeatherMode.AUTO, PhotoFilter.NONE, true
            );
        }

        public MemorySlotData(
                int slotIndex, UUID photoId, int centerX, int centerY, int centerZ,
                int minX, int maxX, int minZ, int maxZ,
                int radius, int minY, int maxY,
                float yaw, float pitch, float zoom, float fovDegrees, int maxRange,
                int coreRadius, int horizontalAngle, boolean cloudRim, String biomeId,
                long fixedDayTime, float rainLevel, float thunderLevel,
                String title, String note, Set<Long> playerPlacedBlocks, boolean locked,
                EdgeStyle edgeStyle, WeatherMode weatherMode, PhotoFilter filter, boolean applyFilterInWorld
        ) {
            this.slotIndex = slotIndex;
            this.photoId = photoId;
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.minX = minX;
            this.maxX = maxX;
            this.minZ = minZ;
            this.maxZ = maxZ;
            this.radius = radius;
            this.minY = minY;
            this.maxY = maxY;
            this.yaw = yaw;
            this.pitch = pitch;
            this.zoom = zoom;
            this.fovDegrees = fovDegrees;
            this.maxRange = maxRange;
            this.coreRadius = coreRadius;
            this.horizontalAngle = horizontalAngle;
            this.cloudRim = cloudRim;
            this.biomeId = biomeId;
            this.fixedDayTime = fixedDayTime;
            this.rainLevel = rainLevel;
            this.thunderLevel = thunderLevel;
            this.title = title;
            this.note = note;
            this.playerPlacedBlocks = playerPlacedBlocks;
            this.locked = locked;
            this.edgeStyle = edgeStyle != null ? edgeStyle : (cloudRim ? EdgeStyle.CLOUD_LANTERN : EdgeStyle.MINIMAL_MIST);
            this.weatherMode = weatherMode != null ? weatherMode : WeatherMode.AUTO;
            this.filter = filter != null ? filter : PhotoFilter.NONE;
            this.applyFilterInWorld = applyFilterInWorld;
            ensureOriginViewpoint();
        }

        public MemoryViewpoint ensureOriginViewpoint() {
            for (MemoryViewpoint vp : viewpoints) {
                if (vp.origin) {
                    return vp;
                }
            }
            MemoryViewpoint originVp = new MemoryViewpoint(this.photoId, 0.0, 0.0, 0.0, 0.0f, "", true);
            viewpoints.add(0, originVp);
            return originVp;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("slotIndex", slotIndex);
            tag.store("photoId", net.minecraft.core.UUIDUtil.CODEC, photoId);
            tag.putInt("centerX", centerX);
            tag.putInt("centerY", centerY);
            tag.putInt("centerZ", centerZ);
            tag.putInt("minX", minX);
            tag.putInt("maxX", maxX);
            tag.putInt("minZ", minZ);
            tag.putInt("maxZ", maxZ);
            tag.putInt("radius", radius);
            tag.putInt("minY", minY);
            tag.putInt("maxY", maxY);
            tag.putFloat("yaw", yaw);
            tag.putFloat("pitch", pitch);
            tag.putFloat("zoom", zoom);
            tag.putFloat("fovDegrees", fovDegrees);
            tag.putInt("maxRange", maxRange);
            tag.putInt("coreRadius", coreRadius);
            tag.putInt("horizontalAngle", horizontalAngle);
            tag.putBoolean("cloudRim", cloudRim);
            tag.putString("biomeId", biomeId);
            tag.putLong("fixedDayTime", fixedDayTime);
            tag.putFloat("rainLevel", rainLevel);
            tag.putFloat("thunderLevel", thunderLevel);
            tag.putString("title", title);
            tag.putString("note", note);
            long[] packed = playerPlacedBlocks.stream().mapToLong(Long::longValue).toArray();
            tag.put("playerPlacedBlocks", new LongArrayTag(packed));
            tag.putBoolean("locked", locked);
            tag.putString("edgeStyle", edgeStyle.getSerializedName());
            tag.putString("weatherMode", weatherMode.getSerializedName());
            tag.putString("filter", filter.getSerializedName());
            tag.putBoolean("applyFilterInWorld", applyFilterInWorld);
            tag.putInt("windowDisplayMode", windowDisplayMode);
            tag.putBoolean("creaturesFrozen", creaturesFrozen);
            tag.putBoolean("lightRepaired", lightRepaired);
            ListTag vpList = new ListTag();
            for (MemoryViewpoint vp : viewpoints) {
                vpList.add(vp.toTag());
            }
            tag.put("viewpoints", vpList);
            return tag;
        }

        public static MemorySlotData fromTag(CompoundTag tag) {
            Set<Long> placed = new HashSet<>();
            for (long pos : tag.getLongArray("playerPlacedBlocks").orElseThrow()) {
                placed.add(pos);
            }
            int cx = tag.getIntOr("centerX", 0);
            int cz = tag.getIntOr("centerZ", 0);
            int rad = tag.getIntOr("radius", 0);
            int minX = tag.contains("minX") ? tag.getIntOr("minX", 0) : cx - rad;
            int maxX = tag.contains("maxX") ? tag.getIntOr("maxX", 0) : cx + rad;
            int minZ = tag.contains("minZ") ? tag.getIntOr("minZ", 0) : cz - rad;
            int maxZ = tag.contains("maxZ") ? tag.getIntOr("maxZ", 0) : cz + rad;
            float yaw = tag.contains("yaw") ? tag.getFloatOr("yaw", 0f) : 0.0f;
            float pitch = tag.contains("pitch") ? tag.getFloatOr("pitch", 0f) : 0.0f;
            float zoom = tag.contains("zoom") ? tag.getFloatOr("zoom", 0f) : 1.0f;
            float fov = tag.contains("fovDegrees") ? tag.getFloatOr("fovDegrees", 0f) : 70.0f;
            int maxRange = tag.contains("maxRange") ? tag.getIntOr("maxRange", 0) : rad;
            int coreRadius = tag.contains("coreRadius") ? tag.getIntOr("coreRadius", 0) : 28;
            int horizontalAngle = tag.contains("horizontalAngle") ? tag.getIntOr("horizontalAngle", 0) : 115;
            boolean cloudRim = !tag.contains("cloudRim") || tag.getBooleanOr("cloudRim", false);
            String biomeId = tag.contains("biomeId") ? tag.getStringOr("biomeId", "") : "minecraft:plains";
            boolean locked = tag.contains("locked") && tag.getBooleanOr("locked", false);
            EdgeStyle edgeStyle = tag.contains("edgeStyle")
                    ? EdgeStyle.byName(tag.getStringOr("edgeStyle", ""))
                    : (cloudRim ? EdgeStyle.CLOUD_LANTERN : EdgeStyle.MINIMAL_MIST);
            WeatherMode weatherMode = tag.contains("weatherMode")
                    ? WeatherMode.byName(tag.getStringOr("weatherMode", ""))
                    : WeatherMode.AUTO;
            PhotoFilter filter = tag.contains("filter")
                    ? PhotoFilter.byName(tag.getStringOr("filter", ""))
                    : PhotoFilter.NONE;
            boolean applyFilterInWorld = !tag.contains("applyFilterInWorld") || tag.getBooleanOr("applyFilterInWorld", false);
            MemorySlotData slotData = new MemorySlotData(
                    tag.getIntOr("slotIndex", 0),
                    tag.read("photoId", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("photoId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : UUID.randomUUID(),
                    cx,
                    tag.getIntOr("centerY", 0),
                    cz,
                    minX,
                    maxX,
                    minZ,
                    maxZ,
                    rad,
                    tag.getIntOr("minY", 0),
                    tag.getIntOr("maxY", 0),
                    yaw,
                    pitch,
                    zoom,
                    fov,
                    maxRange,
                    coreRadius,
                    horizontalAngle,
                    cloudRim,
                    biomeId,
                    tag.getLongOr("fixedDayTime", 0L),
                    tag.getFloatOr("rainLevel", 0f),
                    tag.getFloatOr("thunderLevel", 0f),
                    tag.getStringOr("title", ""),
                    tag.getStringOr("note", ""),
                    placed,
                    locked,
                    edgeStyle,
                    weatherMode,
                    filter,
                    applyFilterInWorld
            );
            slotData.windowDisplayMode = tag.contains("windowDisplayMode") ? Math.max(0, Math.min(2, tag.getIntOr("windowDisplayMode", 0))) : 0;
            slotData.creaturesFrozen = tag.contains("creaturesFrozen") && tag.getBooleanOr("creaturesFrozen", false);
            slotData.lightRepaired = tag.getBooleanOr("lightRepaired", false);
            if (tag.contains("viewpoints")) {
                slotData.viewpoints.clear();
                ListTag vpList = tag.getListOrEmpty("viewpoints");
                for (int i = 0; i < vpList.size(); i++) {
                    slotData.viewpoints.add(MemoryViewpoint.fromTag(vpList.getCompoundOrEmpty(i)));
                }
            }
            slotData.ensureOriginViewpoint();
            return slotData;
        }
    }

    public record ReturnAnchor(
            Identifier dimension,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            String summary
    ) {
        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", dimension.toString());
            tag.putDouble("x", x);
            tag.putDouble("y", y);
            tag.putDouble("z", z);
            tag.putFloat("yaw", yaw);
            tag.putFloat("pitch", pitch);
            tag.putString("summary", summary);
            return tag;
        }

        public static ReturnAnchor fromTag(CompoundTag tag) {
            Identifier dim = Identifier.tryParse(tag.getStringOr("dimension", ""));
            if (dim == null) {
                dim = FrameboundMod.OVERWORLD_ID;
            }
            return new ReturnAnchor(
                    dim,
                    tag.getDoubleOr("x", 0d),
                    tag.getDoubleOr("y", 0d),
                    tag.getDoubleOr("z", 0d),
                    tag.getFloatOr("yaw", 0f),
                    tag.getFloatOr("pitch", 0f),
                    tag.getStringOr("summary", "")
            );
        }
    }

    public record ActiveFrameContext(
            Identifier wallDimension,
            UUID frameEntityId,
            double frameX,
            double frameY,
            double frameZ
    ) {
        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("wallDimension", wallDimension.toString());
            tag.store("frameEntityId", net.minecraft.core.UUIDUtil.CODEC, frameEntityId);
            tag.putDouble("frameX", frameX);
            tag.putDouble("frameY", frameY);
            tag.putDouble("frameZ", frameZ);
            return tag;
        }

        public static ActiveFrameContext fromTag(CompoundTag tag) {
            Identifier dim = Identifier.tryParse(tag.getStringOr("wallDimension", ""));
            if (dim == null) {
                dim = FrameboundMod.OVERWORLD_ID;
            }
            UUID entityId = tag.read("frameEntityId", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("frameEntityId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : new UUID(0L, 0L);
            return new ActiveFrameContext(
                    dim,
                    entityId,
                    tag.getDoubleOr("frameX", 0d),
                    tag.getDoubleOr("frameY", 0d),
                    tag.getDoubleOr("frameZ", 0d)
            );
        }
    }

    public record ActiveClusterState(int clusterIndex, int islandIndex) {
        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("clusterIndex", clusterIndex);
            tag.putInt("islandIndex", islandIndex);
            return tag;
        }

        public static ActiveClusterState fromTag(CompoundTag tag) {
            return new ActiveClusterState(tag.getIntOr("clusterIndex", 0), tag.getIntOr("islandIndex", 0));
        }
    }

    public record ClusterIslandHit(GalleryClusterRecord cluster, int islandIndex, GalleryIslandNode island) {
    }

    public static final class GalleryIslandNode {
        public final UUID wallFrameId;
        public final double wallX;
        public final double wallY;
        public final double wallZ;
        public final Direction wallFacing;
        public final int canonicalSlotIndex;
        public final UUID photoId;
        public final String title;
        public final int centerX;
        public final int centerY;
        public final int centerZ;
        public final Rotation rotation;
        public final float alignedYaw;
        public final int minChunkX;
        public final int maxChunkX;
        public final int minChunkZ;
        public final int maxChunkZ;

        public GalleryIslandNode(
                UUID wallFrameId,
                double wallX,
                double wallY,
                double wallZ,
                Direction wallFacing,
                int canonicalSlotIndex,
                UUID photoId,
                String title,
                int centerX,
                int centerY,
                int centerZ,
                Rotation rotation,
                float alignedYaw,
                int minChunkX,
                int maxChunkX,
                int minChunkZ,
                int maxChunkZ
        ) {
            this.wallFrameId = wallFrameId;
            this.wallX = wallX;
            this.wallY = wallY;
            this.wallZ = wallZ;
            this.wallFacing = wallFacing != null && wallFacing.getAxis().isHorizontal() ? wallFacing : Direction.SOUTH;
            this.canonicalSlotIndex = canonicalSlotIndex;
            this.photoId = photoId;
            this.title = title != null ? title : "";
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.rotation = rotation != null ? rotation : Rotation.NONE;
            this.alignedYaw = alignedYaw;
            this.minChunkX = minChunkX;
            this.maxChunkX = maxChunkX;
            this.minChunkZ = minChunkZ;
            this.maxChunkZ = maxChunkZ;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.store("wallFrameId", net.minecraft.core.UUIDUtil.CODEC, wallFrameId);
            tag.putDouble("wallX", wallX);
            tag.putDouble("wallY", wallY);
            tag.putDouble("wallZ", wallZ);
            tag.putByte("wallFacing", (byte) wallFacing.get2DDataValue());
            tag.putInt("canonicalSlotIndex", canonicalSlotIndex);
            tag.store("photoId", net.minecraft.core.UUIDUtil.CODEC, photoId);
            tag.putString("title", title);
            tag.putInt("centerX", centerX);
            tag.putInt("centerY", centerY);
            tag.putInt("centerZ", centerZ);
            tag.putInt("rotation", rotation.ordinal());
            tag.putFloat("alignedYaw", alignedYaw);
            tag.putInt("minChunkX", minChunkX);
            tag.putInt("maxChunkX", maxChunkX);
            tag.putInt("minChunkZ", minChunkZ);
            tag.putInt("maxChunkZ", maxChunkZ);
            return tag;
        }

        public static GalleryIslandNode fromTag(CompoundTag tag) {
            Rotation[] rots = Rotation.values();
            Rotation rot = rots[Math.floorMod(tag.getIntOr("rotation", 0), rots.length)];
            return new GalleryIslandNode(
                    tag.read("wallFrameId", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("wallFrameId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : new UUID(0L, 0L),
                    tag.getDoubleOr("wallX", 0d),
                    tag.getDoubleOr("wallY", 0d),
                    tag.getDoubleOr("wallZ", 0d),
                    Direction.from2DDataValue(tag.getByteOr("wallFacing", (byte)0)),
                    tag.getIntOr("canonicalSlotIndex", 0),
                    tag.read("photoId", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("photoId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : new UUID(0L, 0L),
                    tag.getStringOr("title", ""),
                    tag.getIntOr("centerX", 0),
                    tag.getIntOr("centerY", 0),
                    tag.getIntOr("centerZ", 0),
                    rot,
                    tag.getFloatOr("alignedYaw", 0f),
                    tag.getIntOr("minChunkX", 0),
                    tag.getIntOr("maxChunkX", 0),
                    tag.getIntOr("minChunkZ", 0),
                    tag.getIntOr("maxChunkZ", 0)
            );
        }
    }

    public static final class GalleryBridgeSpan {
        public final int leftIndex;
        public final int rightIndex;
        public final int midX;
        public final int minX;
        public final int maxX;
        public final int minY;
        public final int maxY;
        public final int minZ;
        public final int maxZ;
        public final int gatewayStartX;
        public final int gatewayEndX;
        public final boolean alongZ;
        public final int startCross;
        public final int endCross;
        public final boolean hasRailway;
        public final int railStartX;
        public final int railStartY;
        public final int railStartZ;
        public final int railEndX;
        public final int railEndY;
        public final int railEndZ;

        public GalleryBridgeSpan(
                int leftIndex,
                int rightIndex,
                int midX,
                int minX,
                int maxX,
                int minY,
                int maxY,
                int minZ,
                int maxZ
        ) {
            this(leftIndex, rightIndex, midX, minX, maxX, minY, maxY, minZ, maxZ,
                    minX, maxX, false, (minZ + maxZ) / 2, (minZ + maxZ) / 2);
        }

        public GalleryBridgeSpan(
                int leftIndex,
                int rightIndex,
                int midX,
                int minX,
                int maxX,
                int minY,
                int maxY,
                int minZ,
                int maxZ,
                int gatewayStartX,
                int gatewayEndX
        ) {
            this(leftIndex, rightIndex, midX, minX, maxX, minY, maxY, minZ, maxZ,
                    gatewayStartX, gatewayEndX, false, (minZ + maxZ) / 2, (minZ + maxZ) / 2);
        }

        public GalleryBridgeSpan(
                int leftIndex,
                int rightIndex,
                int midX,
                int minX,
                int maxX,
                int minY,
                int maxY,
                int minZ,
                int maxZ,
                int gatewayStartX,
                int gatewayEndX,
                boolean alongZ,
                int startCross,
                int endCross
        ) {
            this(leftIndex, rightIndex, midX, minX, maxX, minY, maxY, minZ, maxZ,
                    gatewayStartX, gatewayEndX, alongZ, startCross, endCross,
                    false, 0, 0, 0, 0, 0, 0);
        }

        public GalleryBridgeSpan(
                int leftIndex,
                int rightIndex,
                int midX,
                int minX,
                int maxX,
                int minY,
                int maxY,
                int minZ,
                int maxZ,
                int gatewayStartX,
                int gatewayEndX,
                boolean alongZ,
                int startCross,
                int endCross,
                boolean hasRailway,
                int railStartX,
                int railStartY,
                int railStartZ,
                int railEndX,
                int railEndY,
                int railEndZ
        ) {
            this.leftIndex = leftIndex;
            this.rightIndex = rightIndex;
            this.midX = midX;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.minZ = minZ;
            this.maxZ = maxZ;
            this.gatewayStartX = gatewayStartX;
            this.gatewayEndX = gatewayEndX;
            this.alongZ = alongZ;
            this.startCross = startCross;
            this.endCross = endCross;
            this.hasRailway = hasRailway;
            this.railStartX = railStartX;
            this.railStartY = railStartY;
            this.railStartZ = railStartZ;
            this.railEndX = railEndX;
            this.railEndY = railEndY;
            this.railEndZ = railEndZ;
        }

        public boolean containsPlayer(double x, double y, double z) {
            if (y < minY || y > maxY) {
                return false;
            }
            if (startCross == endCross) {
                return x >= minX - 0.5 && x <= maxX + 1.5
                        && z >= minZ - 0.5 && z <= maxZ + 1.5;
            }
            double primary = alongZ ? z : x;
            double cross = alongZ ? x : z;
            int minP = alongZ ? minZ : minX;
            int maxP = alongZ ? maxZ : maxX;
            return isInsideDoglegStrips(primary, cross, minP, maxP, midX, startCross, endCross, 0.5, 1.5);
        }

        public boolean containsColumn(int x, int z, int pad) {
            if (startCross == endCross) {
                return x >= minX - pad && x <= maxX + pad && z >= minZ - pad && z <= maxZ + pad;
            }
            int primary = alongZ ? z : x;
            int cross = alongZ ? x : z;
            int minP = alongZ ? minZ : minX;
            int maxP = alongZ ? maxZ : maxX;
            return isInsideDoglegStrips(primary, cross, minP, maxP, midX, startCross, endCross, pad, pad);
        }

        public boolean protectsBlock(int x, int y, int z, int pad) {
            return y >= minY - 1 && y <= maxY + 2 && containsColumn(x, z, pad);
        }

        public boolean containsBlockPos(BlockPos pos) {
            int px = pos.getX();
            int py = pos.getY();
            int pz = pos.getZ();
            if (py < minY || py > maxY) {
                return false;
            }
            if (startCross == endCross) {
                return px >= minX && px <= maxX && pz >= minZ && pz <= maxZ;
            }
            int primary = alongZ ? pz : px;
            int cross = alongZ ? px : pz;
            int minP = alongZ ? minZ : minX;
            int maxP = alongZ ? maxZ : maxX;
            return isInsideDoglegStrips(primary, cross, minP, maxP, midX, startCross, endCross, 0.0, 0.0);
        }

        private static boolean isInsideDoglegStrips(
                double primary,
                double cross,
                int minP,
                int maxP,
                int midP,
                int startC,
                int endC,
                double negPad,
                double posPad
        ) {
            int loP = Math.min(minP, maxP);
            int hiP = Math.max(minP, maxP);
            if (primary >= loP - negPad && primary <= midP + 3.0 + posPad
                    && cross >= startC - 3.0 - negPad && cross <= startC + 3.0 + posPad) {
                return true;
            }
            int cLo = Math.min(startC, endC);
            int cHi = Math.max(startC, endC);
            if (primary >= midP - 3.0 - negPad && primary <= midP + 3.0 + posPad
                    && cross >= cLo - 3.0 - negPad && cross <= cHi + 3.0 + posPad) {
                return true;
            }
            return primary >= midP - 3.0 - negPad && primary <= hiP + posPad
                    && cross >= endC - 3.0 - negPad && cross <= endC + 3.0 + posPad;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("leftIndex", leftIndex);
            tag.putInt("rightIndex", rightIndex);
            tag.putInt("midX", midX);
            tag.putInt("minX", minX);
            tag.putInt("maxX", maxX);
            tag.putInt("minY", minY);
            tag.putInt("maxY", maxY);
            tag.putInt("minZ", minZ);
            tag.putInt("maxZ", maxZ);
            tag.putInt("gatewayStartX", gatewayStartX);
            tag.putInt("gatewayEndX", gatewayEndX);
            tag.putBoolean("alongZ", alongZ);
            tag.putInt("startCross", startCross);
            tag.putInt("endCross", endCross);
            tag.putBoolean("hasRailway", hasRailway);
            if (hasRailway) {
                tag.putInt("railStartX", railStartX);
                tag.putInt("railStartY", railStartY);
                tag.putInt("railStartZ", railStartZ);
                tag.putInt("railEndX", railEndX);
                tag.putInt("railEndY", railEndY);
                tag.putInt("railEndZ", railEndZ);
            }
            return tag;
        }

        public static GalleryBridgeSpan fromTag(CompoundTag tag) {
            int minX = tag.getIntOr("minX", 0);
            int maxX = tag.getIntOr("maxX", 0);
            int minZ = tag.getIntOr("minZ", 0);
            int maxZ = tag.getIntOr("maxZ", 0);
            boolean alongZ = tag.getBooleanOr("alongZ", false);
            int gatewayStartX = tag.contains("gatewayStartX") ? tag.getIntOr("gatewayStartX", 0) : (alongZ ? minZ : minX);
            int gatewayEndX = tag.contains("gatewayEndX") ? tag.getIntOr("gatewayEndX", 0) : (alongZ ? maxZ : maxX);
            int defCross = alongZ ? (minX + maxX) / 2 : (minZ + maxZ) / 2;
            int startCross = tag.contains("startCross") ? tag.getIntOr("startCross", 0) : defCross;
            int endCross = tag.contains("endCross") ? tag.getIntOr("endCross", 0) : defCross;
            boolean hasRailway = tag.getBooleanOr("hasRailway", false);
            return new GalleryBridgeSpan(
                    tag.getIntOr("leftIndex", 0),
                    tag.getIntOr("rightIndex", 0),
                    tag.getIntOr("midX", 0),
                    minX,
                    maxX,
                    tag.getIntOr("minY", 0),
                    tag.getIntOr("maxY", 0),
                    minZ,
                    maxZ,
                    gatewayStartX,
                    gatewayEndX,
                    alongZ,
                    startCross,
                    endCross,
                    hasRailway,
                    tag.getIntOr("railStartX", 0),
                    tag.getIntOr("railStartY", 0),
                    tag.getIntOr("railStartZ", 0),
                    tag.getIntOr("railEndX", 0),
                    tag.getIntOr("railEndY", 0),
                    tag.getIntOr("railEndZ", 0)
            );
        }
    }

    public static final class GalleryClusterRecord {
        public final int clusterIndex;
        public final Identifier wallDimension;
        public final List<GalleryIslandNode> islands;
        public final List<GalleryBridgeSpan> bridges;
        public final int layoutVersion;
        public final Map<Long, Integer> pendingChunks = new HashMap<>();
        public final Set<Long> copiedChunks = new HashSet<>();
        public boolean copiedUnknown = false;

        public GalleryClusterRecord(
                int clusterIndex,
                Identifier wallDimension,
                List<GalleryIslandNode> islands,
                List<GalleryBridgeSpan> bridges
        ) {
            this(clusterIndex, wallDimension, islands, bridges, GalleryClusterManager.CURRENT_LAYOUT_VERSION);
        }

        public GalleryClusterRecord(
                int clusterIndex,
                Identifier wallDimension,
                List<GalleryIslandNode> islands,
                List<GalleryBridgeSpan> bridges,
                int layoutVersion
        ) {
            this.clusterIndex = clusterIndex;
            this.wallDimension = wallDimension != null ? wallDimension : FrameboundMod.OVERWORLD_ID;
            this.islands = List.copyOf(islands);
            this.bridges = List.copyOf(bridges);
            this.layoutVersion = layoutVersion;
        }

        public boolean containsWallFrame(UUID frameId) {
            for (GalleryIslandNode node : islands) {
                if (node.wallFrameId.equals(frameId)) {
                    return true;
                }
            }
            return false;
        }

        public int findIslandIndexByWallFrame(UUID frameId) {
            for (int i = 0; i < islands.size(); i++) {
                if (islands.get(i).wallFrameId.equals(frameId)) {
                    return i;
                }
            }
            return -1;
        }

        public boolean matchesWallGraph(
                List<PhotoFrameEntity> frames,
                List<GalleryLinkService.WallGraphEdge> edges
        ) {
            if (!matchesWallRow(frames) || edges == null || bridges.size() != edges.size()) {
                return false;
            }
            for (GalleryLinkService.WallGraphEdge edge : edges) {
                boolean matched = false;
                for (GalleryBridgeSpan b : bridges) {
                    if (b.leftIndex == edge.fromIndex()
                            && b.rightIndex == edge.toIndex()
                            && b.alongZ == edge.alongZ()) {
                        matched = true;
                        break;
                    }
                }
                if (!matched) {
                    return false;
                }
            }
            return true;
        }

        public boolean matchesWallRow(List<PhotoFrameEntity> row) {
            if (row == null || row.size() != islands.size()) {
                return false;
            }
            for (int i = 0; i < row.size(); i++) {
                PhotoFrameEntity frame = row.get(i);
                PhotoMetadata meta = frame.getPhotoMetadata();
                GalleryIslandNode node = islands.get(i);
                if (meta == null
                        || !node.wallFrameId.equals(frame.getUUID())
                        || !node.photoId.equals(meta.photoId())
                        || node.canonicalSlotIndex != meta.memorySlot()) {
                    return false;
                }
            }
            return true;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("clusterIndex", clusterIndex);
            tag.putString("wallDimension", wallDimension.toString());
            ListTag islandList = new ListTag();
            for (GalleryIslandNode node : islands) {
                islandList.add(node.toTag());
            }
            tag.put("islands", islandList);
            ListTag bridgeList = new ListTag();
            for (GalleryBridgeSpan bridge : bridges) {
                bridgeList.add(bridge.toTag());
            }
            tag.put("bridges", bridgeList);
            tag.putInt("layoutVersion", layoutVersion);
            long[] pendingKeys = new long[pendingChunks.size()];
            int[] pendingIslands = new int[pendingChunks.size()];
            int pIdx = 0;
            for (Map.Entry<Long, Integer> entry : pendingChunks.entrySet()) {
                pendingKeys[pIdx] = entry.getKey();
                pendingIslands[pIdx] = entry.getValue();
                pIdx++;
            }
            tag.putLongArray("pendingKeys", pendingKeys);
            tag.putIntArray("pendingIslands", pendingIslands);
            long[] copied = new long[copiedChunks.size()];
            int cIdx = 0;
            for (long key : copiedChunks) {
                copied[cIdx++] = key;
            }
            tag.putLongArray("copiedChunks", copied);
            tag.putBoolean("copiedUnknown", copiedUnknown);
            return tag;
        }

        public static GalleryClusterRecord fromTag(CompoundTag tag) {
            Identifier dim = Identifier.tryParse(tag.getStringOr("wallDimension", ""));
            if (dim == null) {
                dim = FrameboundMod.OVERWORLD_ID;
            }
            ListTag islandList = tag.getListOrEmpty("islands");
            List<GalleryIslandNode> islands = new ArrayList<>(islandList.size());
            for (int i = 0; i < islandList.size(); i++) {
                islands.add(GalleryIslandNode.fromTag(islandList.getCompoundOrEmpty(i)));
            }
            ListTag bridgeList = tag.getListOrEmpty("bridges");
            List<GalleryBridgeSpan> bridges = new ArrayList<>(bridgeList.size());
            for (int i = 0; i < bridgeList.size(); i++) {
                bridges.add(GalleryBridgeSpan.fromTag(bridgeList.getCompoundOrEmpty(i)));
            }
            int layoutVersion = tag.contains("layoutVersion") ? tag.getIntOr("layoutVersion", 0) : 1;
            GalleryClusterRecord record = new GalleryClusterRecord(
                    tag.getIntOr("clusterIndex", 0), dim, islands, bridges, layoutVersion);
            if (!tag.contains("copiedChunks")) {
                record.copiedUnknown = true;
            } else {
                long[] copied = tag.getLongArray("copiedChunks").orElseThrow();
                for (long key : copied) {
                    record.copiedChunks.add(key);
                }
                record.copiedUnknown = tag.getBooleanOr("copiedUnknown", false);
            }
            long[] pendingKeys = tag.getLongArray("pendingKeys").orElseThrow();
            int[] pendingIslands = tag.getIntArray("pendingIslands").orElseThrow();
            int count = Math.min(pendingKeys.length, pendingIslands.length);
            for (int i = 0; i < count; i++) {
                record.pendingChunks.put(pendingKeys[i], pendingIslands[i]);
            }
            return record;
        }
    }
}
