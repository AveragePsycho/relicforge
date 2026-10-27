package com.jams.relicforge.blight.annex;

import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.blight.block.BlightPipeBlock;
import com.jams.relicforge.blight.block.BlightSealBlock;
import com.jams.relicforge.blight.block.BlightSpecimenBlockEntity;
import com.jams.relicforge.blight.block.BlightStrutBlock;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * The Annex's generator (part 5, step 1): every chunk is drawn straight from the {@link AnnexPlan} of the region whose
 * cell it lies in ({@link Breaches#plan}), so chunks generate in any order on any thread and still meet. A chunk of a
 * cell with no open region is left empty. No noise, carvers, surface rules, structures or features.
 */
public class AnnexChunkGenerator extends ChunkGenerator {
    public static final Codec<AnnexChunkGenerator> CODEC = RecordCodecBuilder.create(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource)
    ).apply(i, i.stable(AnnexChunkGenerator::new)));

    public AnnexChunkGenerator(BiomeSource biomes) {
        super(biomes);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** The block a cell of the plan is, in the Annex's light. */
    static BlockState state(AnnexPlan.Cell c) {
        return state(c.part(), c.fill());
    }

    static BlockState state(Part part, AnnexPlan.Fill fill) {
        int aspect = Aspect.ANNEX.ordinal();
        return switch (fill) {
            case BEDROCK -> Blocks.BEDROCK.defaultBlockState();
            case BARRIER -> Blocks.BARRIER.defaultBlockState();
            case EXIT -> ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                    .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.EXIT).setValue(BlightSealBlock.OPEN, true);
            case PART -> HiveWorks.block(part, aspect);
            case ICHOR -> ModBlocks.BLIGHT_RESIN.get().defaultBlockState();
            case LATTICE -> ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case VEIN -> ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case KNOT -> ModBlocks.BLIGHT_KNOT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case DOWN -> ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                    .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.DOWN).setValue(BlightSealBlock.OPEN, true);
        };
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
                                                        StructureManager structures, ChunkAccess chunk) {
        ChunkPos cp = chunk.getPos();
        int cell = AnnexRegions.cell(cp.getMinBlockX(), cp.getMinBlockZ());
        Breaches.Plan region = cell < 0 ? null : Breaches.plan(cell);
        if (region == null) return CompletableFuture.completedFuture(chunk);
        AnnexPlan plan = region.plan();
        int[] c = AnnexRegions.centre(cell);
        Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        int min = chunk.getMinBuildHeight(), max = chunk.getMaxBuildHeight();
        List<BlockPos> joins = new ArrayList<>();
        plan.fill(cp.getMinBlockX() - c[0], cp.getMinBlockZ() - c[1], 16, 16, (lx0, y, lz0, part, fill) -> {
            if (y < min || y >= max) return;
            int x = lx0 + c[0], z = lz0 + c[1];
            BlockState s = state(part, fill);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            int lx = x & 15, ly = y & 15, lz = z & 15;
            if (s.isAir() && section.getBlockState(lx, ly, lz).isAir()) return;
            section.setBlockState(lx, ly, lz, s, false);
            ocean.update(lx, y, lz, s);
            surface.update(lx, y, lz, s);
            if (s.getBlock() instanceof BlightPipeBlock || s.getBlock() instanceof BlightStrutBlock || s.getBlock() instanceof BlightConduitBlock)
                joins.add(new BlockPos(x, y, z));
        });
        // Pipes and struts join their neighbours, and conduits run on to theirs (rf590): read across the chunk's edge
        // from the plan itself.
        BlockGetter view = new View(chunk, plan, c);
        for (BlockPos p : joins) {
            BlockState s = chunk.getBlockState(p);
            BlockState j = s.getBlock() instanceof BlightPipeBlock pipe ? pipe.joined(view, p, s)
                    : s.getBlock() instanceof BlightStrutBlock strut ? strut.joined(view, p, s)
                    : s.getBlock() instanceof BlightConduitBlock conduit ? conduit.shaped(view, p, s) : s;
            if (j != s) chunk.getSection(chunk.getSectionIndex(p.getY())).setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, j, false);
        }
        // Blocks that keep things (bodies in the walls, rotors): their block entities, set up as the Works would.
        plan.fill(cp.getMinBlockX() - c[0], cp.getMinBlockZ() - c[1], 16, 16, (lx0, y, lz0, part, fill) -> {
            if (y < min || y >= max || fill != AnnexPlan.Fill.PART || part == null) return;
            BlockPos p = new BlockPos(lx0 + c[0], y, lz0 + c[1]);
            BlockState s = chunk.getBlockState(p);
            if (!s.hasBlockEntity() || !(s.getBlock() instanceof EntityBlock eb)) return;
            BlockEntity be = eb.newBlockEntity(p, s);
            if (be == null) return;
            if (be instanceof BlightSpecimenBlockEntity body && part == Part.BODY) {
                List<String> kinds = region.kinds();
                String kind = kinds.get(Math.floorMod((int) (p.asLong() ^ plan.seed()), kinds.size()));
                body.body(kind, Aspect.ANNEX.colour, outward(lx0, lz0, plan), Breaches.hive(cell));
            } else if (be instanceof BlightSpecimenBlockEntity kept && part == Part.SPECIMEN) {
                // Step 4: the Index's cases and the cloister walls keep one of what the world has printed.
                List<String> kinds = region.kinds();
                kept.hold(kinds.get(Math.floorMod((int) (p.asLong() * 31 ^ plan.seed()), kinds.size())), Aspect.ANNEX.colour);
            }
            chunk.setBlockEntity(be);
        });
        return CompletableFuture.completedFuture(chunk);
    }

    /** The way a body in a Foundry's wall faces: out from the nearest yard's middle. */
    private static Direction outward(int x, int z, AnnexPlan plan) {
        AnnexPlan.Yard best = null;
        long bd = Long.MAX_VALUE;
        for (AnnexPlan.Yard y : plan.yards()) {
            long d = (long) (x - y.x()) * (x - y.x()) + (long) (z - y.z()) * (z - y.z());
            if (d < bd) {
                bd = d;
                best = y;
            }
        }
        if (best == null) return Direction.NORTH;
        int dx = x - best.x(), dz = z - best.z();
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /** The chunk being drawn, and past its edges the plan's own blocks. */
    private record View(ChunkAccess chunk, AnnexPlan plan, int[] c) implements BlockGetter {
        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            ChunkPos cp = chunk.getPos();
            if (pos.getX() >> 4 == cp.x && pos.getZ() >> 4 == cp.z) return chunk.getBlockState(pos);
            AnnexPlan.Cell cell = plan.at(pos.getX() - c[0], pos.getY(), pos.getZ() - c[1]);
            return cell == null ? Blocks.AIR.defaultBlockState() : state(cell);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return Fluids.EMPTY.defaultFluidState();
        }

        @Override
        public int getHeight() {
            return chunk.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return chunk.getMinBuildHeight();
        }
    }

    private BlockState[] column(int x, int z, LevelHeightAccessor height) {
        BlockState[] states = new BlockState[height.getHeight()];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        int cell = AnnexRegions.cell(x, z);
        Breaches.Plan region = cell < 0 ? null : Breaches.plan(cell);
        if (region == null) return states;
        int[] c = AnnexRegions.centre(cell);
        int min = height.getMinBuildHeight();
        region.plan().fill(x - c[0], z - c[1], 1, 1, (bx, by, bz, part, fill) -> {
            if (by >= min && by - min < states.length) states[by - min] = state(part, fill);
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
    public void spawnOriginalMobs(WorldGenRegion region) {}

    /** No structures and no biome features: every block of a region is its plan's (and nothing is searched for them). */
    @Override
    public void createStructures(net.minecraft.core.RegistryAccess access, net.minecraft.world.level.chunk.ChunkGeneratorStructureState state,
                                 StructureManager structures, ChunkAccess chunk, net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates) {}

    @Override
    public void createReferences(net.minecraft.world.level.WorldGenLevel level, StructureManager structures, ChunkAccess chunk) {}

    @Override
    public void applyBiomeDecoration(net.minecraft.world.level.WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {}

    @Override
    public int getGenDepth() {
        return 256;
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
        int cell = AnnexRegions.cell(pos.getX(), pos.getZ());
        Breaches.Plan region = cell < 0 ? null : Breaches.plan(cell);
        info.add(region == null ? "Annex: no open region" : "Annex region " + cell + ", tier " + region.plan().tier() + ", strain " + region.plan().strain());
    }
}
