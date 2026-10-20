package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.BeyondContent;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraftforge.registries.RegistryObject;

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

    /**
     * The block a fill is: the Archivist's own ({@link InsideBlocks}, the sky's mesh colours), the Blight's chitin for
     * the heart of its crust, the Font, and a barrier. Null is air. The same (fill, tag) always gives the same state, so
     * a restamp only touches what changed.
     */
    public static BlockState state(Fill fill, int tag) {
        return switch (fill) {
            case TISSUE -> InsideBlocks.TISSUE.get().defaultBlockState().setValue(InsideBlocks.VARIANT, Math.min(2, Math.max(0, tag)));
            case TISSUE_DEEP -> InsideBlocks.TISSUE_DEEP.get().defaultBlockState();
            case CRUST -> tag == 1 ? InsideBlocks.CRUST_EDGE.get().defaultBlockState() : ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            case VEIN -> cleansed(InsideBlocks.VEIN, tag == 1);
            case PLATE -> InsideBlocks.PLATE.get().defaultBlockState();
            case PLATE_RIB -> InsideBlocks.PLATE_RIB.get().defaultBlockState();
            case PLATE_DARK -> InsideBlocks.PLATE_CAP.get().defaultBlockState();
            case LAMP -> InsideBlocks.LAMP.get().defaultBlockState();
            case BARRIER -> Blocks.BARRIER.defaultBlockState();
            // the door stands across the band (its face looks along x): the seam's lit face turns to match
            case DOOR_LID -> tag == 2 ? seam(Direction.Axis.X)
                    : InsideBlocks.IRIS_BLADE.get().defaultBlockState().setValue(InsideBlocks.BLADE, tag == 1 ? 1 : 0);
            case DOOR_RIM -> InsideBlocks.IRIS_RIM.get().defaultBlockState().setValue(InsideBlocks.OPEN, tag == 1);
            case SOCKET_RIM -> InsideBlocks.SOCKET_RIM.get().defaultBlockState();
            case SOCKET_SEAM -> seam(Direction.Axis.Y);
            case SOCKET_LID -> InsideBlocks.SOCKET_LID.get().defaultBlockState();
            case LENS -> InsideBlocks.LENS.get().defaultBlockState();
            case LENS_RIM -> InsideBlocks.LENS_RIM.get().defaultBlockState();
            case PUPIL -> InsideBlocks.EYE_PUPIL.get().defaultBlockState();
            case IRIS -> InsideBlocks.EYE_IRIS.get().defaultBlockState().setValue(InsideBlocks.GLINT, tag == 1);
            case BATTERY_SHELL -> charge(InsideBlocks.BATTERY_SHELL, tag);
            case BATTERY_CORE -> charge(InsideBlocks.BATTERY_CORE, tag);
            case MARROW -> cleansed(InsideBlocks.MARROW, tag == 1);
            case MARROW_CORE -> cleansed(InsideBlocks.MARROW_CORE, tag == 1);
            case WELL_RIM -> InsideBlocks.WELL_RIM.get().defaultBlockState();
            case WELL_BED -> InsideBlocks.WELL_BED.get().defaultBlockState();
            case FONT -> BeyondContent.FONT.get().defaultBlockState();
            case PAD -> InsideBlocks.PAD.get().defaultBlockState();
            case PAD_RING -> InsideBlocks.PAD_RING.get().defaultBlockState().setValue(InsideBlocks.LIT, tag == 1);
            case PAD_CORE -> InsideBlocks.PAD_CORE.get().defaultBlockState().setValue(InsideBlocks.LIT, tag == 1);
            case RIFT_LIP -> riftLip(tag);
            case BRIDGE -> bridge(tag);
            // ring two, the Stacks
            case VELLUM -> InsideBlocks.VELLUM.get().defaultBlockState();
            case INK -> InsideBlocks.INK.get().defaultBlockState();
            case SHELF -> InsideBlocks.SHELF.get().defaultBlockState();
            case BOOKS -> shuffle(InsideBlocks.BOOKS, tag);
            case SPECIMEN -> shuffle(InsideBlocks.SPECIMEN, tag);
            case RAIL -> cleansed(InsideBlocks.RAIL_BLOCK, tag == 1);
            case INDEX -> InsideBlocks.INDEX.get().defaultBlockState().setValue(InsideBlocks.LIT, tag == 1);
            case DESK -> InsideBlocks.DESK.get().defaultBlockState();
            // ring three, the Scriptorium (its pages hang on plain chain)
            case CHAIN -> Blocks.CHAIN.defaultBlockState();
            // a quill: tag 1 its steel nib; else its shaft, standing (0), or laid along x (2) or z (3)
            case QUILL -> tag == 1 ? InsideBlocks.NIB.get().defaultBlockState()
                    : InsideBlocks.QUILL.get().defaultBlockState().setValue(InsideBlocks.AXIS,
                    tag == 2 ? Direction.Axis.X : tag == 3 ? Direction.Axis.Z : Direction.Axis.Y);
            // a seal's wax: tag 1 poured, raised, its mark lit
            case WAX -> (tag == 1 ? InsideBlocks.WAX_LIT : InsideBlocks.WAX).get().defaultBlockState();
            case HOLLOW -> null;
            // ---- ring three's seeded ground (G3A): deep ink on its tide, a folding leaf's ramp (vanilla stairs) ----
            case INK_FLOOD -> InsideBlocks.INK_FLOOD.get().defaultBlockState();
            case FOLD_STAIR -> Blocks.SMOOTH_SANDSTONE_STAIRS.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.StairBlock.FACING, tag == 1 ? Direction.WEST : Direction.EAST);
            // ring two, the Stacks: its stairs and rolling ladders, plain dark oak and ladder
            case STAIR -> Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, facing(tag));
            case LADDER -> Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, facing(tag));
            // ring one's obstacles (FleshPlan)
            case CYST -> InsideBlocks.CYST.get().defaultBlockState().setValue(InsideBlocks.OPEN, tag == 1);
            case CANAL -> InsideBlocks.CANAL.get().defaultBlockState().setValue(InsideBlocks.BACK, tag == 1);
        };
    }

    /** Ring two's stair or ladder facing: tag 0 north, 1 east, 2 south, 3 west. */
    private static Direction facing(int tag) {
        return switch (Math.floorMod(tag, 4)) {
            case 1 -> Direction.EAST;
            case 2 -> Direction.SOUTH;
            case 3 -> Direction.WEST;
            default -> Direction.NORTH;
        };
    }

    /** A rift's lip: tag 0 the plate lip, 1 the Blight's lit seam along its top. */
    public static BlockState riftLip(int tag) {
        return InsideBlocks.RIFT_LIP.get().defaultBlockState().setValue(InsideBlocks.SEAM, tag == 1).setValue(InsideBlocks.CLEANSED, false);
    }

    /** A light bridge over a rift: tag 0 the deck, 1 the rails along its edges. */
    public static BlockState bridge(int tag) {
        return InsideBlocks.LIGHT_BRIDGE.get().defaultBlockState().setValue(InsideBlocks.RAIL, tag == 1);
    }

    private static BlockState seam(Direction.Axis axis) {
        return InsideBlocks.IRIS_SEAM.get().defaultBlockState().setValue(InsideBlocks.AXIS, axis).setValue(InsideBlocks.CLEANSED, false);
    }

    private static BlockState cleansed(RegistryObject<Block> block, boolean clean) {
        return block.get().defaultBlockState().setValue(InsideBlocks.CLEANSED, clean);
    }

    private static BlockState shuffle(RegistryObject<Block> block, int tag) {
        return block.get().defaultBlockState().setValue(InsideBlocks.SHUFFLE, Math.floorMod(tag, 4));
    }

    private static BlockState charge(RegistryObject<Block> block, int tag) {
        return block.get().defaultBlockState().setValue(InsideBlocks.CHARGE, Math.min(3, Math.max(0, tag)));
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
            out.add(riftLip(0).getBlock());
            out.add(bridge(0).getBlock());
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
