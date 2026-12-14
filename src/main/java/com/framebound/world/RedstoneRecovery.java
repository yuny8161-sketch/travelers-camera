package com.framebound.world;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

public final class RedstoneRecovery {
    private static final Set<LevelChunk> checked = Collections.newSetFromMap(new WeakHashMap<>());

    static int delay(long due, long now) {
        return (int)Math.clamp(due - now, 1L, Integer.MAX_VALUE);
    }

    static boolean machine(Block b) {
        return b instanceof ComparatorBlock || b instanceof HopperBlock || b instanceof DispenserBlock
                || b instanceof CrafterBlock || b instanceof DaylightDetectorBlock;
    }

    static boolean component(Block b) {
        return machine(b) || b instanceof DiodeBlock || b instanceof ObserverBlock
                || b instanceof RedstoneTorchBlock || b instanceof RedstoneWireBlock
                || b instanceof RedstoneLampBlock || b instanceof ButtonBlock
                || b instanceof BasePressurePlateBlock || b instanceof net.minecraft.world.level.block.piston.PistonBaseBlock;
    }

    // Old snapshots and gallery copies lack tick queues. Inspect only already loaded chunks.
    public static void tick(ServerLevel level) {
        if (level == null || level.players().isEmpty()) {
            checked.clear();
            return;
        }
        if (level.getGameTime() % 5 != 0) return;
        Set<LevelChunk> nearby = new LinkedHashSet<>();
        for (int r = 0; r <= 5; r++) {
            for (var player : level.players()) {
                ChunkPos center = player.chunkPosition();
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                    LevelChunk chunk = level.getChunkSource().getChunkNow(center.x() + x, center.z() + z);
                    if (chunk != null) nearby.add(chunk);
                }
            }
        }
        checked.retainAll(nearby);
        int budget = 12;
        for (LevelChunk chunk : nearby) {
            if (!checked.add(chunk)) continue;
            inspect(level, chunk);
            if (--budget == 0) break;
        }
    }

    private static void inspect(ServerLevel level, LevelChunk chunk) {
        for (int i = 0; i < chunk.getSections().length; i++) {
            var section = chunk.getSection(i);
            if (section.hasOnlyAir() || !section.maybeHas(s -> component(s.getBlock()))) continue;
            for (int n = 0; n < 4096; n++) {
                int x = n & 15, y = n >> 8, z = (n >> 4) & 15;
                BlockState state = section.getBlockState(x, y, z);
                Block b = state.getBlock();
                if (!component(b)) continue;
                BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x,
                        (chunk.getSectionYFromSectionIndex(i) << 4) + y, chunk.getPos().getMinBlockZ() + z);
                if (machine(b)) SceneProps.restoreShell(chunk, pos);
                if (level.getBlockTicks().hasScheduledTick(pos, b)) continue;
                if (b instanceof ObserverBlock || b instanceof ButtonBlock) {
                    if (state.getValue(BlockStateProperties.POWERED)) level.scheduleTick(pos, b, 2);
                } else if (b instanceof ComparatorBlock || b instanceof BasePressurePlateBlock) {
                    level.scheduleTick(pos, b, 2);
                } else if (!machine(b)) {
                    level.neighborChanged(pos, b, null);
                }
            }
        }
    }
}

