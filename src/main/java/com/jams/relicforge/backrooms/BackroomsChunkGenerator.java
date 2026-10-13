package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Tile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Every level's generator: each chunk is drawn straight from the level's {@link LevelPlan}, a pure
 * function of the world seed and its regions' shuffle epochs, so chunks generate in any order on any
 * thread and still meet. No noise, no carvers, no surface rules, no structures, no features. The
 * dimension JSON names the level ({@code "level": "parkade"}); without one it's the Lobby.
 */
public class BackroomsChunkGenerator extends ChunkGenerator {
    public static final Codec<BackroomsChunkGenerator> CODEC = RecordCodecBuilder.create(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource),
            Codec.STRING.optionalFieldOf("level", "lobby").forGetter(g -> g.level)
    ).apply(i, i.stable(BackroomsChunkGenerator::new)));

    private final String level;

    public BackroomsChunkGenerator(BiomeSource biomes, String level) {
        super(biomes);
        this.level = level;
    }

    public String level() {
        return level;
    }

    @Nullable
    private LevelPlan plan() {
        return BackroomsLevels.plan(level);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
                                                        StructureManager structures, ChunkAccess chunk) {
        LevelPlan layout = plan();
        if (layout == null) return CompletableFuture.completedFuture(chunk);
        ChunkPos cp = chunk.getPos();
        // Drawn at the epochs of this moment, and noted so a later shuffle knows the chunk is behind.
        Epochs epochs = BackroomsShuffle.stamp(level, layout, cp);
        Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        int min = chunk.getMinBuildHeight(), max = chunk.getMaxBuildHeight();
        layout.fill(cp.getMinBlockX(), cp.getMinBlockZ(), 16, 16, epochs, (x, y, z, tile) -> {
            if (y < min || y >= max) return;
            BlockState s = BackroomsPalette.state(tile);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            int lx = x & 15, ly = y & 15, lz = z & 15;
            if (s.isAir() && section.getBlockState(lx, ly, lz).isAir()) return;
            section.setBlockState(lx, ly, lz, s, false);
            // A plant's goods, chutes and presses run from the moment the chunk loads (rf181), not from a random tick.
            if (runs(s)) chunk.getBlockTicks().schedule(new ScheduledTick<>(s.getBlock(), new BlockPos(x, y, z), 0, 0));
            ocean.update(lx, y, lz, s);
            surface.update(lx, y, lz, s);
        });
        // rf318: a level shorter than its dimension is sealed above its top, so a chorus fruit or a blink can't leave
        // anyone on open air over the ceiling with no way down.
        if (layout.height() < max) {
            BlockState seal = BackroomsPalette.state(Tile.FILLER);
            for (int y = Math.max(min, layout.height()); y < max; y++) {
                LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        section.setBlockState(lx, y & 15, lz, seal, false);
                        ocean.update(lx, y, lz, seal);
                        surface.update(lx, y, lz, seal);
                    }
                }
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    /** Whether a block keeps itself going on scheduled ticks once started: goods on their belts, chutes, press rams. */
    private static boolean runs(BlockState s) {
        if (s.getBlock() instanceof ProductBlock) return true;
        if (s.getBlock() instanceof ProcessingBlock) return ProcessingBlock.piece(s) == Tile.LINE_CHUTE;
        return s.getBlock() instanceof MachineBlock && MachineBlock.piece(s) == Tile.MACH_PRESS_RAM;
    }

    private BlockState[] column(int x, int z, LevelHeightAccessor height) {
        BlockState[] states = new BlockState[height.getHeight()];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        LevelPlan layout = plan();
        if (layout == null) return states;
        int min = height.getMinBuildHeight();
        layout.fill(x, z, 1, 1, BackroomsLevels.epochs(level), (bx, by, bz, tile) -> {
            if (by >= min && by - min < states.length) states[by - min] = BackroomsPalette.state(tile);
        });
        if (layout.height() - min < states.length) java.util.Arrays.fill(states, Math.max(0, layout.height() - min), states.length, BackroomsPalette.state(Tile.FILLER));
        return states;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState random) {
        return new NoiseColumn(height.getMinBuildHeight(), column(x, z, height));
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height, RandomState random) {
        BlockState[] states = column(x, z, height);
        for (int i = states.length - 1; i >= 0; i--) {
            if (type.isOpaque().test(states[i])) return height.getMinBuildHeight() + i + 1;
        }
        return height.getMinBuildHeight();
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes, StructureManager structures,
                             ChunkAccess chunk, GenerationStep.Carving step) {}

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {}

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {}

    /** rf318: no structures, whatever a modpack's tags add to these biomes (forge:any and the like). */
    @Override
    public void createStructures(net.minecraft.core.RegistryAccess registries,
                                 net.minecraft.world.level.chunk.ChunkGeneratorStructureState structures, StructureManager manager,
                                 ChunkAccess chunk, net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates) {}

    /** rf318: no features either: ores, trees or a modpack's biome modifiers have no business in here. */
    @Override
    public void applyBiomeDecoration(net.minecraft.world.level.WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {}

    @Override
    public int getGenDepth() {
        LevelPlan l = plan();
        return l == null ? 64 : l.height();
    }

    @Override
    public int getSeaLevel() {
        return 0;
    }

    @Override
    public int getMinY() {
        return 0;
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        LevelPlan layout = plan();
        if (layout == null) return;
        info.add("Backrooms " + layout.describe(pos.getX(), pos.getY(), pos.getZ(), BackroomsLevels.epochs(level)));
    }
}
