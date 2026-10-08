package com.jams.relicforge.realm;

import com.jams.relicforge.core.realm.FreshGround;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.slf4j.Logger;

/**
 * New ground for a fold's hole (rf153), the Minecraft half of {@link FreshGround}. A handful of places far
 * off in the same world are weighed by how well their surface meets the hole's rim; the best is generated
 * in scratch chunks (never the real ones) with the world's own generator, noise, surface, caves, ores,
 * trees and flowers, and the taken volume is copied out of it, raised or sunk to fit. All of it runs off
 * the server thread; anything that goes wrong just means the old regrowth (a copy of what was there).
 */
final class DonorGround {
    private DonorGround() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** One at a time, on its own thread: generating a few chunks takes a moment, and nothing waits on it. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "relicforge-fresh-ground");
        t.setDaemon(true);
        return t;
    });
    /** Generated chunks round the ones copied from (features reach into their neighbours), then empty ones for reads further out. */
    private static final int RING = 2, REACH = 8;

    /**
     * Starts growing new ground for {@code volume} (server thread: it reads the rim here). Completes with what
     * goes at each position, or null if it couldn't (then grow back what was there). {@code built} says which
     * positions near the rim were built by players, so a wall or roof isn't taken for the lie of the land.
     */
    static CompletableFuture<Map<BlockPos, BlockState>> grow(ServerLevel level, List<BlockPos> volume, long seed, Predicate<BlockPos> built) {
        if (volume.isEmpty()) return CompletableFuture.completedFuture(null);
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : volume) {
            x0 = Math.min(x0, p.getX());
            z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX());
            z1 = Math.max(z1, p.getZ());
        }
        List<int[]> rim = FreshGround.rim(x0, z0, x1, z1);
        int[] here = new int[rim.size()];
        for (int i = 0; i < here.length; i++) here[i] = ground(level, rim.get(i)[0], rim.get(i)[1], built);
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        RandomState rs = level.getChunkSource().randomState();
        List<BlockPos> copy = List.copyOf(volume);
        int[] box = {x0, z0, x1, z1};
        return CompletableFuture.supplyAsync(() -> {
            try {
                return build(level, gen, rs, copy, rim, here, box, seed);
            } catch (Throwable t) {
                LOG.warn("Fresh ground for a fold couldn't be grown; what was there grows back instead", t);
                return null;
            }
        }, WORKER);
    }

    /** The height of the natural ground in a column: its top, skipping down through what players built and the air under it. */
    private static int ground(ServerLevel level, int x, int z, Predicate<BlockPos> built) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top - 1, z);
        for (int floor = Math.max(level.getMinBuildHeight(), top - 24); p.getY() > floor; p.move(0, -1, 0)) {
            if (!built.test(p) && !level.getBlockState(p).isAir()) return p.getY() + 1;
        }
        return top;
    }

    private static Map<BlockPos, BlockState> build(ServerLevel level, ChunkGenerator gen, RandomState rs, List<BlockPos> volume,
                                                   List<int[]> rim, int[] here, int[] box, long seed) {
        // Which donor meets the rim best.
        int[][] donors = FreshGround.donors(seed);
        FreshGround.Match[] matches = new FreshGround.Match[donors.length];
        for (int i = 0; i < donors.length; i++) {
            int[] there = new int[rim.size()];
            for (int j = 0; j < there.length; j++) {
                there[j] = gen.getBaseHeight(rim.get(j)[0] + donors[i][0], rim.get(j)[1] + donors[i][1], Heightmap.Types.WORLD_SURFACE_WG, level, rs);
            }
            matches[i] = FreshGround.match(here, there);
        }
        int best = FreshGround.best(matches);
        if (best < 0) return null;
        int ox = donors[best][0], oz = donors[best][1], dy = matches[best].dy();

        // Scratch chunks: the donor's, generated with a ring round them; empty ones beyond, for reads.
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Map<Long, ProtoChunk> chunks = new HashMap<>();
        int cx0 = (box[0] + ox) >> 4, cz0 = (box[1] + oz) >> 4, cx1 = (box[2] + ox) >> 4, cz1 = (box[3] + oz) >> 4;
        List<ProtoChunk> core = new ArrayList<>();
        for (int cz = cz0 - RING; cz <= cz1 + RING; cz++) {
            for (int cx = cx0 - RING; cx <= cx1 + RING; cx++) {
                ProtoChunk c = chunk(level, biomes, chunks, cx, cz);
                c.setStatus(ChunkStatus.STRUCTURE_REFERENCES);
                WorldGenRegion one = new WorldGenRegion(level, List.of(c), ChunkStatus.NOISE, 0);
                StructureManager sm = level.structureManager().forWorldGenRegion(one);
                gen.createBiomes(Runnable::run, rs, Blender.empty(), sm, c).join();
                c.setStatus(ChunkStatus.BIOMES);
                gen.fillFromNoise(Runnable::run, Blender.empty(), rs, sm, c).join();
                c.setStatus(ChunkStatus.NOISE);
                gen.buildSurface(one, sm, rs, c);
                c.setStatus(ChunkStatus.SURFACE);
                if (cx >= cx0 && cx <= cx1 && cz >= cz0 && cz <= cz1) core.add(c);
            }
        }
        // Caves, then ores, trees and flowers, in the chunks copied from.
        for (ProtoChunk c : core) {
            WorldGenRegion around = region(level, biomes, chunks, c.getPos(), ChunkStatus.CARVERS, 0);
            gen.applyCarvers(around, level.getSeed(), rs, around.getBiomeManager(), level.structureManager().forWorldGenRegion(around), c,
                    GenerationStep.Carving.AIR);
        }
        for (ProtoChunk c : chunks.values()) if (c.getStatus() == ChunkStatus.SURFACE) c.setStatus(ChunkStatus.CARVERS);
        for (ProtoChunk c : core) {
            Heightmap.primeHeightmaps(c, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE));
            WorldGenRegion around = region(level, biomes, chunks, c.getPos(), ChunkStatus.FEATURES, 1);
            gen.applyBiomeDecoration(around, c, level.structureManager().forWorldGenRegion(around));
        }

        // Copy the taken volume out, shifted to meet the rim. Nothing with a block entity (a spawner, a bee nest).
        Map<BlockPos, BlockState> out = new HashMap<>();
        BlockPos.MutableBlockPos d = new BlockPos.MutableBlockPos();
        for (BlockPos p : volume) {
            int y = p.getY() - dy;
            if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) continue;
            d.set(p.getX() + ox, y, p.getZ() + oz);
            ProtoChunk c = chunks.get(ChunkPos.asLong(d.getX() >> 4, d.getZ() >> 4));
            if (c == null) continue;
            BlockState s = c.getBlockState(d);
            out.put(p, s.hasBlockEntity() ? Blocks.AIR.defaultBlockState() : s);
        }
        return out;
    }

    private static ProtoChunk chunk(ServerLevel level, Registry<Biome> biomes, Map<Long, ProtoChunk> chunks, int cx, int cz) {
        return chunks.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, level, biomes, null));
    }

    /** A region of scratch chunks centred on {@code at}, wide enough that nothing generating there reads past its edge. */
    private static WorldGenRegion region(ServerLevel level, Registry<Biome> biomes, Map<Long, ProtoChunk> chunks, ChunkPos at,
                                         ChunkStatus status, int writeRadius) {
        List<ChunkAccess> list = new ArrayList<>();
        for (int dz = -REACH; dz <= REACH; dz++) {
            for (int dx = -REACH; dx <= REACH; dx++) list.add(chunk(level, biomes, chunks, at.x + dx, at.z + dz));
        }
        return new WorldGenRegion(level, list, status, writeRadius);
    }
}
