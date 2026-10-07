package com.jams.relicforge.nav;

import com.jams.relicforge.core.nav.Sense;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * What the navigation senses find in the world (rf109, {@link Sense}): ore veins, chests, your grave and your
 * bed, and the nearest monster or player. Only loaded chunks are looked at, so a sense never loads the world.
 */
final class Seek {
    private Seek() {}

    /** An ore vein: where its best block is, which ore (registry path) and its colour. */
    record Vein(BlockPos pos, String ore, int rank, int colour) {}

    /** Ore within {@code radius} across and {@link Sense#ORE_DEPTH} up and down, one entry per vein. */
    static List<Vein> veins(ServerLevel level, BlockPos centre, int radius, int max) {
        List<Vein> found = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = centre.getX() + dx, z = centre.getZ() + dz;
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                for (int dy = -Sense.ORE_DEPTH; dy <= Sense.ORE_DEPTH; dy++) {
                    p.set(x, centre.getY() + dy, z);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    int rank = Sense.oreRank(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath());
                    if (rank < 0) continue;
                    BlockPos at = p.immutable();
                    boolean same = false;
                    for (int i = 0; i < found.size(); i++) {
                        Vein v = found.get(i);
                        if (v.pos().distManhattan(at) <= Sense.VEIN * 2 && v.pos().closerThan(at, Sense.VEIN + 0.5)) {
                            same = true;
                            break;
                        }
                    }
                    if (same) continue;
                    MapColor mc = s.getMapColor(level, at);
                    found.add(new Vein(at, BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(), rank, oreColour(s, mc)));
                    if (found.size() >= max * 4) break;
                }
            }
        }
        found.sort(Comparator.comparingInt(Vein::rank).thenComparingDouble(v -> v.pos().distSqr(centre)));
        return found.size() > max ? new ArrayList<>(found.subList(0, max)) : found;
    }

    /** The ore's own colour where it reads (diamond blue, gold yellow, redstone red...), else its block's map colour. */
    private static int oreColour(BlockState s, MapColor mc) {
        String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        if (path.contains("diamond")) return 0x5CDBD5;
        if (path.contains("emerald")) return 0x17DD62;
        if (path.contains("gold")) return 0xFCEE4B;
        if (path.contains("lapis")) return 0x1F4FC4;
        if (path.contains("redstone")) return 0xE02020;
        if (path.contains("iron")) return 0xD8AF93;
        if (path.contains("copper")) return 0xE0743C;
        if (path.contains("coal")) return 0x2E2E2E;
        if (path.contains("quartz")) return 0xEDE6DE;
        if (path.contains("debris")) return 0x6A4A3E;
        return mc == MapColor.NONE ? 0xE0C050 : mc.col;
    }

    /** Chests, barrels and the like within {@code radius}; unopened loot first, then nearest. */
    static List<BlockPos> caches(ServerLevel level, BlockPos centre, int radius, int max) {
        List<BlockEntity> found = new ArrayList<>();
        int c0x = (centre.getX() - radius) >> 4, c1x = (centre.getX() + radius) >> 4;
        int c0z = (centre.getZ() - radius) >> 4, c1z = (centre.getZ() + radius) >> 4;
        for (int cx = c0x; cx <= c1x; cx++) {
            for (int cz = c0z; cz <= c1z; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof Container)) continue;
                    BlockPos p = be.getBlockPos();
                    if (Math.abs(p.getX() - centre.getX()) > radius || Math.abs(p.getZ() - centre.getZ()) > radius
                            || Math.abs(p.getY() - centre.getY()) > 48) continue;
                    found.add(be);
                }
            }
        }
        found.sort(Comparator.<BlockEntity>comparingInt(be -> unopened(be) ? 0 : 1)
                .thenComparingDouble(be -> be.getBlockPos().distSqr(centre)));
        List<BlockPos> out = new ArrayList<>();
        for (BlockEntity be : found) {
            if (out.size() >= max) break;
            out.add(be.getBlockPos());
        }
        return out;
    }

    private static boolean unopened(BlockEntity be) {
        // A loot chest keeps its table until someone first opens it.
        return be instanceof RandomizableContainerBlockEntity r && r.saveWithoutMetadata().contains("LootTable");
    }

    /** Where you last died, if it was in this dimension. */
    @Nullable
    static BlockPos grave(ServerPlayer player) {
        Optional<GlobalPos> last = player.getLastDeathLocation();
        if (last.isEmpty() || !last.get().dimension().equals(player.level().dimension())) return null;
        return last.get().pos();
    }

    /** Your bed (or respawn anchor) if it's in this dimension, else the world's spawn in the overworld. */
    @Nullable
    static BlockPos home(ServerPlayer player) {
        BlockPos bed = player.getRespawnPosition();
        if (bed != null && player.getRespawnDimension().equals(player.level().dimension())) return bed;
        if (player.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return player.serverLevel().getSharedSpawnPos();
        return null;
    }

    /** The nearest living monster (or other player) within {@code reach}, not hidden. */
    @Nullable
    static LivingEntity nearest(ServerPlayer player, boolean players, double reach) {
        return player.serverLevel().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach, 32, reach),
                        e -> e != player && e.isAlive() && !e.isSpectator() && !com.jams.relicforge.stealth.Vanish.hidden(e)
                                && (players ? e instanceof ServerPlayer : e instanceof Enemy))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
    }

    @SuppressWarnings("unused")
    private static boolean loaded(ServerLevel level, BlockPos p) {
        return level.hasChunk(new ChunkPos(p).x, new ChunkPos(p).z);
    }
}
