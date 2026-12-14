package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import com.framebound.client.MemoryClientLightSync;
import com.framebound.world.ChunkLightingHelper;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.BitSet;

/**
 * Ensures incoming memory_world chunk and light packets commit their queued DataLayers
 * into visibleSectionData BEFORE Sodium marks FLAG_HAS_LIGHT_DATA, and schedules a
 * short delayed re-dirty for affected sections to flush any in-flight zero-light meshes.
 */
@Mixin(value = ClientPacketListener.class, priority = 900)
public abstract class ClientPacketListenerMixin {
    @Shadow
    private ClientLevel level;

    @Inject(method = "enableChunkLight", at = @At("RETURN"))
    private void framebound$commitLightAfterEnableChunkLight(
            LevelChunk chunk,
            int x,
            int z,
            CallbackInfo ci
    ) {
        if (this.level == null || chunk == null || !MemoryAtmosphereClient.isInMemoryWorld(this.level)) {
            return;
        }
        LevelLightEngine lightEngine = this.level.getChunkSource().getLightEngine();
        lightEngine.runLightUpdates();

        LevelChunkSection[] sections = chunk.getSections();
        boolean[] emptyFlags = new boolean[sections.length];
        for (int i = 0; i < sections.length; i++) {
            emptyFlags[i] = sections[i].hasOnlyAir();
        }
        int[] range = ChunkLightingHelper.computeDirtySectionRange(emptyFlags, this.level.getMinSectionY());
        if (range != null) {
            for (int secY = range[0]; secY <= range[1]; secY++) {
                this.level.setSectionDirtyWithNeighbors(x, secY, z);
            }
            MemoryClientLightSync.scheduleChunkRefresh(x, z, range[0], range[1]);
        }
    }

    @Inject(method = "applyLightData", at = @At("RETURN"))
    private void framebound$commitLightAndDirtySections(
            int x,
            int z,
            ClientboundLightUpdatePacketData data, boolean update,
            CallbackInfo ci
    ) {
        if (this.level == null || !MemoryAtmosphereClient.isInMemoryWorld(this.level)) {
            return;
        }
        LevelLightEngine lightEngine = this.level.getChunkSource().getLightEngine();
        lightEngine.runLightUpdates();

        int minLightSec = lightEngine.getMinLightSection();
        int minSec = this.level.getMinSectionY();
        int maxSec = this.level.getMaxSectionY()+1;
        BitSet skyMask = data.skyYMask();
        BitSet emptySkyMask = data.emptySkyYMask();
        BitSet blockMask = data.blockYMask();
        BitSet emptyBlockMask = data.emptyBlockYMask();

        int[] range = ChunkLightingHelper.computeMaskDirtySectionRange(
                skyMask, emptySkyMask, blockMask, emptyBlockMask, minLightSec, minSec, maxSec);
        if (range != null) {
            for (int secY = range[0]; secY <= range[1]; secY++) {
                int idx = secY - minLightSec;
                if (idx >= 0 && (skyMask.get(idx) || emptySkyMask.get(idx)
                        || blockMask.get(idx) || emptyBlockMask.get(idx))) {
                    this.level.setSectionDirtyWithNeighbors(x, secY, z);
                }
            }
            MemoryClientLightSync.scheduleChunkRefresh(x, z, range[0], range[1]);
        }
    }
}
