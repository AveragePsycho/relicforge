package com.jams.relicforge.plenum;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.Pressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * The Mains near players, every few seconds: their gauges turned to their pressure (design 3.2), and Mains built into
 * Nether chunks made before them (design 6b, the retrofit). A chunk is settled once: found with its Mains, built, or
 * left out because a fortress, a bastion, something a player made or a claim the player can't build in is in the way.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MainsTicker {
    private MainsTicker() {}

    /** Ticks between looks round the players. */
    static final int EVERY = 100;
    /** How near a player gauges are turned. */
    static final int GAUGE_RADIUS = 96;
    /** How near a player (in chunks) older chunks are retrofitted: about where they load, mostly before they're in sight. */
    static final int RETROFIT_CHUNKS = 6;
    /** Most chunks built into a look, across the server. */
    static final int RETROFIT_BUDGET = 2;

    /** Blocks that mean a player built here: a Main is left out rather than cut through them. */
    private static final List<TagKey<Block>> MADE = List.of(BlockTags.PLANKS, BlockTags.WOOL, BlockTags.BEDS, BlockTags.DOORS,
            BlockTags.STAIRS, BlockTags.SLABS, BlockTags.WALLS, BlockTags.FENCES, BlockTags.FENCE_GATES, BlockTags.TRAPDOORS,
            BlockTags.RAILS, BlockTags.CANDLES, BlockTags.BANNERS, BlockTags.ALL_SIGNS, BlockTags.WOOL_CARPETS,
            Tags.Blocks.GLASS, Tags.Blocks.GLASS_PANES, Tags.Blocks.STORAGE_BLOCKS);

    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != net.minecraft.world.level.Level.NETHER) return;
        if (level.getGameTime() % EVERY != 0 || !ServerConfig.plenumMains() || level.players().isEmpty()) return;
        MainsData data = MainsData.of(level);
        long seed = level.getSeed(), now = level.getGameTime();
        int budget = RETROFIT_BUDGET;
        // Design 5.5: after the cure the Mains regrow twice as fast; during the Peel they shudder.
        com.jams.relicforge.core.archivist.Stage stage = com.jams.relicforge.archivist.ArchivistState.of(level.getServer()).stage();
        MainsData.boost = stage == com.jams.relicforge.core.archivist.Stage.CURED ? MainsData.CURED_BOOST : 1;
        boolean peel = stage == com.jams.relicforge.core.archivist.Stage.OPENING;
        for (ServerPlayer p : level.players()) {
            if (peel) shudder(level, data, seed, now, p);
            gauges(level, data, seed, now, p);
            onMain(level, p);
            Stokers.tick(level, seed, p);
            Halls.reseal(level, seed, now, p);
            if (ServerConfig.plenumRetrofit() && budget > 0) budget -= retrofit(level, data, seed, p, budget);
        }
    }

    /** Turns the gauges of the Mains near {@code p} to their pressure (and keeps those Mains, step 2: they may blow). */
    private static void gauges(ServerLevel level, MainsData data, long seed, long now, ServerPlayer p) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Mains.Edge e : Mains.edgesNear(seed, p.getBlockX(), p.getBlockZ(), GAUGE_RADIUS)) {
            // Step 2: a Main a player has been near is kept from now on, its pressure climbing back (a Blowdown, untapped).
            data.track(seed, e.id(), now);
            Blowdowns.consider(level, data, seed, now, e, p);
            int band = Pressure.band(data.pressure(seed, e.id(), now));
            for (int[] g : Mains.gauges(seed, e)) {
                if (Math.abs(g[0] - p.getBlockX()) > GAUGE_RADIUS || Math.abs(g[2] - p.getBlockZ()) > GAUGE_RADIUS) continue;
                if (level.getChunkSource().getChunkNow(g[0] >> 4, g[2] >> 4) == null) continue;
                at.set(g[0], g[1], g[2]);
                // Step 3: stood at, it's a reading for a Gauges errand.
                if (p.blockPosition().distSqr(at) <= 16) com.jams.relicforge.blight.LedgerErrands.gaugeRead(p, e.id());
                BlockState s = level.getBlockState(at);
                if (s.getBlock() instanceof MainGaugeBlock && s.getValue(MainGaugeBlock.LEVEL) != band) {
                    level.setBlock(at, s.setValue(MainGaugeBlock.LEVEL, band), Block.UPDATE_ALL);
                }
            }
        }
    }

    /**
     * The Peel (the Archivist's Act 1): the Mains round {@code p} spike to full and their seams flare, a groan through
     * the steel now and then. Look only: the fight is untouched (Taps simply find them full).
     */
    private static void shudder(ServerLevel level, MainsData data, long seed, long now, ServerPlayer p) {
        net.minecraft.util.RandomSource rng = level.getRandom();
        for (Mains.Edge e : Mains.edgesNear(seed, p.getBlockX(), p.getBlockZ(), GAUGE_RADIUS)) {
            data.set(seed, e.id(), now, Pressure.FULL);
            for (int[] g : Mains.gauges(seed, e)) {
                if (rng.nextInt(3) != 0 || Math.abs(g[0] - p.getBlockX()) > 48 || Math.abs(g[2] - p.getBlockZ()) > 48) continue;
                SceneFx.play(level, SceneVerb.SPARKS, SceneLook.PIPE_HEAT, new Vec3(g[0] + 0.5, g[1] + 0.5, g[2] + 0.5), 0.9f, 2); // was LAVA
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(g[0] + 0.5, g[1] + 1, g[2] + 0.5), 0.45f, 1); // was CAMPFIRE_COSY_SMOKE
            }
        }
        if (rng.nextInt(3) == 0) {
            p.playNotifySound(com.jams.relicforge.secret.BuildingSounds.CLANK, net.minecraft.sounds.SoundSource.AMBIENT, 0.5f, 0.3f + rng.nextFloat() * 0.15f);
        }
    }

    /** A player standing on a Main has found the Plenum (the guide writes the Plenum Tap in). */
    private static void onMain(ServerLevel level, ServerPlayer p) {
        if (!p.onGround()) return;
        BlockState under = level.getBlockState(p.blockPosition().below());
        if (under.is(PlenumRegistry.PLATE.get()) || under.is(PlenumRegistry.BAND.get()) || under.is(PlenumRegistry.HATCH.get())) {
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "main/mains");
        }
    }

    /** Settles the unsettled loaded chunks round {@code p}, building at most {@code budget}; returns how many it built. */
    private static int retrofit(ServerLevel level, MainsData data, long seed, ServerPlayer p, int budget) {
        int built = 0;
        ChunkPos centre = p.chunkPosition();
        for (int dx = -RETROFIT_CHUNKS; dx <= RETROFIT_CHUNKS && built < budget; dx++) {
            for (int dz = -RETROFIT_CHUNKS; dz <= RETROFIT_CHUNKS && built < budget; dz++) {
                int cx = centre.x + dx, cz = centre.z + dz;
                long key = ChunkPos.asLong(cx, cz);
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                if (!data.settled(key)) {
                    data.settle(key);
                    if (settle(level, data, chunk, seed, cx, cz, p)) built++;
                }
                if (!data.capped(key)) sealAround(level, data, chunk, seed, cx, cz);
            }
        }
        return built;
    }

    /** Whether chunk (cx, cz) gets no Mains: a fortress or a bastion reaches in, or the retrofit left it out. */
    private static boolean shut(ServerLevel level, MainsData data, int cx, int cz) {
        if (data.leftOut(ChunkPos.asLong(cx, cz))) return true;
        LevelChunk n = level.getChunkSource().getChunkNow(cx, cz);
        return n != null && MainsBuild.guarded(level, n);
    }

    /**
     * Once a chunk and its four neighbours are loaded: if it has no Mains, the Mains in its neighbours that run into it
     * are sealed at the edge, so none stands cut open. Catches older worlds' cut ends too (before rf574 nothing sealed them).
     */
    private static void sealAround(ServerLevel level, MainsData data, LevelChunk chunk, long seed, int cx, int cz) {
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getChunkSource().getChunkNow(cx + side.getStepX(), cz + side.getStepZ()) == null) return;
        }
        data.cap(ChunkPos.asLong(cx, cz));
        if (!shut(level, data, cx, cz)) return;
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            int nx = cx + side.getStepX(), nz = cz + side.getStepZ();
            if (shut(level, data, nx, nz)) continue;
            MainsBuild.cap(seed, nx, nz, side.getOpposite(), level, (pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS));
        }
    }

    /** Builds chunk (cx, cz)'s slice of the Mains if it's missing and nothing is in the way; returns whether it built. */
    private static boolean settle(ServerLevel level, MainsData data, LevelChunk chunk, long seed, int cx, int cz, ServerPlayer p) {
        if (MainsBuild.guarded(level, chunk)) return false;
        List<BlockPos> shell = new ArrayList<>();
        Mains.slice(seed, cx, cz, (x, y, z, part, f) -> {
            if (part != Mains.Part.AIR) shell.add(new BlockPos(x, y, z));
        });
        com.jams.relicforge.core.plenum.ValveHalls.slice(seed, cx, cz, (x, y, z, part, f, extra) -> {
            if (part != com.jams.relicforge.core.plenum.ValveHalls.Part.AIR) shell.add(new BlockPos(x, y, z));
        });
        if (shell.isEmpty()) return false;
        boolean standing = false;
        for (BlockPos b : shell) {
            BlockState s = chunk.getBlockState(b);
            if (s.is(PlenumRegistry.PLATE.get()) || s.is(PlenumRegistry.BAND.get())) {
                standing = true;
                break;
            }
        }
        if (standing) return false;
        for (BlockPos b : shell) {
            BlockState s = chunk.getBlockState(b);
            if (!s.isAir() && (s.hasBlockEntity() || made(s))) {
                RelicForge.LOGGER.debug("Plenum: Main at chunk {} {} left out, something built is in the way", cx, cz);
                data.leaveOut(ChunkPos.asLong(cx, cz));
                return false;
            }
        }
        // Claims: the player near it must be able to build where it goes.
        BlockPos mid = shell.get(shell.size() / 2);
        if (!com.jams.relicforge.cast.Casters.mayEdit(level, p, mid, PlenumRegistry.PLATE.get().defaultBlockState())) {
            data.leaveOut(ChunkPos.asLong(cx, cz));
            return false;
        }
        MainsBuild.build(seed, cx, cz, level, (pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS), (nx, nz) -> shut(level, data, nx, nz));
        RelicForge.LOGGER.debug("Plenum: Main built into an older chunk at {} {}", cx, cz);
        return true;
    }

    private static boolean made(BlockState s) {
        if (RelicForge.MODID.equals(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace())) return true;
        for (TagKey<Block> t : MADE) if (s.is(t)) return true;
        return false;
    }
}
