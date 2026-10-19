package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.BeyondContent;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.registry.ModBlocks;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Ring one's generator (blight/archivist-inside-design.md I2A): every chunk drawn straight from {@link InsidePlan} as
 * the fight stands ({@link InsideState#shown}), so chunks generate in any order on any thread and meet, and repeat
 * every {@link RingPlan#LEN} blocks along x so the seam can't be seen. Nothing else: no noise, carvers, surface,
 * structures, features or creatures (its cells come from its spawners).
 */
public class InsideChunkGenerator extends ChunkGenerator {
    public static final Codec<InsideChunkGenerator> CODEC = RecordCodecBuilder.create(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource)
    ).apply(i, i.stable(InsideChunkGenerator::new)));

    public InsideChunkGenerator(BiomeSource biomes) {
        super(biomes);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** The block a fill is (the sky's mesh colours, from vanilla blocks and the Blight's own). Null is air. */
    public static BlockState state(Fill fill, int tag) {
        int annex = Aspect.ANNEX.ordinal();
        return switch (fill) {
            case TISSUE -> (tag == 1 ? Blocks.MUSHROOM_STEM : tag == 2 ? Blocks.STRIPPED_BIRCH_WOOD : Blocks.WHITE_TERRACOTTA).defaultBlockState();
            case TISSUE_DEEP -> Blocks.PACKED_MUD.defaultBlockState();
            case CRUST -> tag == 1 ? Blocks.POLISHED_BLACKSTONE.defaultBlockState() : ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            case VEIN -> tag == 1 ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : conduit(annex);
            case PLATE -> Blocks.CUT_SANDSTONE.defaultBlockState();
            case PLATE_RIB -> Blocks.SMOOTH_SANDSTONE.defaultBlockState();
            case PLATE_DARK -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case LAMP -> Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState();
            case BARRIER -> Blocks.BARRIER.defaultBlockState();
            case DOOR_LID -> tag == 2 ? conduit(annex) : (tag == 1 ? Blocks.SMOOTH_SANDSTONE : Blocks.CUT_SANDSTONE).defaultBlockState();
            case DOOR_RIM -> tag == 1 ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : conduit(annex);
            case SOCKET_RIM -> Blocks.CUT_SANDSTONE.defaultBlockState();
            case SOCKET_SEAM -> conduit(annex);
            case SOCKET_LID -> ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            case LENS -> Blocks.BLACK_STAINED_GLASS.defaultBlockState();
            case LENS_RIM -> Blocks.OCHRE_FROGLIGHT.defaultBlockState();
            case PUPIL -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case IRIS -> (tag == 1 ? Blocks.SHROOMLIGHT : Blocks.ORANGE_CONCRETE).defaultBlockState();
            case BATTERY_SHELL -> (switch (tag) {
                case 1 -> Blocks.PURPLE_STAINED_GLASS;
                case 2 -> Blocks.LIGHT_BLUE_STAINED_GLASS;
                case 3 -> Blocks.WHITE_STAINED_GLASS;
                default -> Blocks.TINTED_GLASS;
            }).defaultBlockState();
            case BATTERY_CORE -> (tag >= 2 ? Blocks.SEA_LANTERN : tag == 1 ? Blocks.AMETHYST_BLOCK : Blocks.OBSIDIAN).defaultBlockState();
            case MARROW -> tag == 1 ? Blocks.HONEYCOMB_BLOCK.defaultBlockState()
                    : ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
            case MARROW_CORE -> tag == 1 ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : conduit(annex);
            case WELL_RIM -> Blocks.QUARTZ_BRICKS.defaultBlockState();
            case WELL_BED -> Blocks.CALCITE.defaultBlockState();
            case FONT -> BeyondContent.FONT.get().defaultBlockState();
            case PAD -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case PAD_RING -> (tag == 1 ? Blocks.SEA_LANTERN : Blocks.CUT_SANDSTONE).defaultBlockState();
            case PAD_CORE -> (tag == 1 ? Blocks.SEA_LANTERN : Blocks.SMOOTH_SANDSTONE).defaultBlockState();
            case RIFT_LIP -> (tag == 1 ? Blocks.SEA_LANTERN : Blocks.POLISHED_DEEPSLATE).defaultBlockState();
            case BRIDGE -> (tag == 1 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.WHITE_STAINED_GLASS).defaultBlockState();
            case HOLLOW -> null;
        };
    }

    private static BlockState conduit(int aspect) {
        return ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect).setValue(BlightConduitBlock.LIT, true);
    }

    private static Set<Block> palette;

    /** Every block the plan uses: a restamp clears only these (never what players built). */
    static Set<Block> palette() {
        if (palette == null) {
            Set<Block> out = new HashSet<>();
            for (Fill f : Fill.values()) for (int t = 0; t <= 3; t++) {
                BlockState s = state(f, t);
                if (s != null) out.add(s.getBlock());
            }
            palette = out;
        }
        return palette;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
                                                        StructureManager structures, ChunkAccess chunk) {
        ChunkPos cp = chunk.getPos();
        Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        int min = chunk.getMinBuildHeight(), max = chunk.getMaxBuildHeight();
        InsidePlan.fill(cp.getMinBlockX(), cp.getMinBlockZ(), 16, 16, min, max, InsideState.shown(), (x, y, z, fill, tag) -> {
            BlockState s = state(fill, tag);
            if (s == null) s = Blocks.AIR.defaultBlockState();
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            int lx = x & 15, ly = y & 15, lz = z & 15;
            section.setBlockState(lx, ly, lz, s, false);
            ocean.update(lx, y, lz, s);
            surface.update(lx, y, lz, s);
        });
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {}

    private BlockState[] column(int x, int z, LevelHeightAccessor height) {
        BlockState[] states = new BlockState[height.getHeight()];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        int min = height.getMinBuildHeight();
        InsidePlan.fill(x, z, 1, 1, min, height.getMaxBuildHeight(), InsideState.shown(), (bx, by, bz, fill, tag) -> {
            BlockState s = state(fill, tag);
            states[by - min] = s == null ? Blocks.AIR.defaultBlockState() : s;
        });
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
    public void createStructures(net.minecraft.core.RegistryAccess access, net.minecraft.world.level.chunk.ChunkGeneratorStructureState state,
                                 StructureManager structures, ChunkAccess chunk, net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates) {}

    @Override
    public void createReferences(net.minecraft.world.level.WorldGenLevel level, StructureManager structures, ChunkAccess chunk) {}

    @Override
    public void applyBiomeDecoration(net.minecraft.world.level.WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {}

    @Override
    public int getGenDepth() {
        return 320;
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
        int r = RingPlan.wrap(pos.getX());
        info.add("Inside the Archivist: ring one, district " + (RingPlan.district(r) + 1) + ", " + RingPlan.local(r) + " in");
    }
}
