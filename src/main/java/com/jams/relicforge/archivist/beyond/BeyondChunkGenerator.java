package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan.Fill;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan.Layer;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * The dark between's generator (Act 2): every chunk is drawn straight from {@link BeyondPlan}, which is fixed, so chunks
 * generate in any order on any thread and meet. Nothing else: no noise, carvers, surface, structures or features. A
 * cut anchor's threads come out dark. Debris gets a few creatures: grazing ones on torn-out hills, things that fell
 * out of the dish on the rest.
 */
public class BeyondChunkGenerator extends ChunkGenerator {
    public static final Codec<BeyondChunkGenerator> CODEC = RecordCodecBuilder.create(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource)
    ).apply(i, i.stable(BeyondChunkGenerator::new)));

    public BeyondChunkGenerator(BiomeSource biomes) {
        super(biomes);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** The block a cell of the plan is. */
    static BlockState state(Fill fill, int tag, int x, int y, int z) {
        int annex = Aspect.ANNEX.ordinal();
        return switch (fill) {
            case WALL -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case WALL_RIB -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case WALL_BAND, GALLERY_BEAM -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case LAMP -> Blocks.SEA_LANTERN.defaultBlockState();
            case GALLERY -> Blocks.SMOOTH_STONE.defaultBlockState();
            case GALLERY_LIP -> Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
            case ISLAND -> island(tag, x, y, z);
            case FONT_RIM -> Blocks.QUARTZ_BRICKS.defaultBlockState();
            case FONT_STONE -> Blocks.CALCITE.defaultBlockState();
            case FONT -> BeyondContent.FONT.get().defaultBlockState();
            case ANCHOR_SHELL -> ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
            case ANCHOR_CORE -> ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
            case VEIN -> ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex)
                    .setValue(BlightConduitBlock.LIT, !BeyondState.cutNow(tag));
            case KNOT -> BeyondContent.KNOT.get().defaultBlockState().setValue(KnotBlock.ANCHOR, tag / 8).setValue(KnotBlock.KNOT, tag % 8);
            case THREAD -> BeyondContent.THREAD.get().defaultBlockState().setValue(ThreadBlock.ANCHOR, tag)
                    .setValue(ThreadBlock.LIT, !BeyondState.cutNow(tag));
            case FONT_THREAD -> BeyondContent.THREAD.get().defaultBlockState().setValue(ThreadBlock.ANCHOR, ThreadBlock.OWN);
        };
    }

    /** What a piece of debris is made of, by what it was. */
    static BlockState island(int tag, int x, int y, int z) {
        Layer l = BeyondPlan.layer(tag);
        int annex = Aspect.ANNEX.ordinal();
        boolean odd = ((x ^ z ^ y) & 1) != 0;
        return switch (BeyondPlan.kind(tag)) {
            case HILL -> switch (l) {
                case TOP -> Blocks.GRASS_BLOCK.defaultBlockState();
                case SUB -> Blocks.DIRT.defaultBlockState();
                case ORE -> odd ? Blocks.IRON_ORE.defaultBlockState() : Blocks.COAL_ORE.defaultBlockState();
                case TRUNK -> Blocks.OAK_LOG.defaultBlockState();
                case LEAVES -> Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                default -> Blocks.STONE.defaultBlockState();
            };
            case QUARRY -> switch (l) {
                case TOP, SUB -> Blocks.STONE.defaultBlockState();
                case ACCENT -> Blocks.COBBLESTONE.defaultBlockState();
                case ORE -> ((x * 31 + y * 17 + z) & 7) == 0 ? Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState()
                        : odd ? Blocks.DEEPSLATE_GOLD_ORE.defaultBlockState() : Blocks.DEEPSLATE_IRON_ORE.defaultBlockState();
                default -> Blocks.DEEPSLATE.defaultBlockState();
            };
            case SCREEN -> switch (l) {
                case TOP -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
                case ACCENT -> odd ? Blocks.TINTED_GLASS.defaultBlockState() : Blocks.BLACK_STAINED_GLASS.defaultBlockState();
                case PROP -> Blocks.BLACK_CONCRETE.defaultBlockState();
                default -> Blocks.GRAY_CONCRETE.defaultBlockState();
            };
            case ANNEX -> switch (l) {
                case TOP -> ModBlocks.BLIGHT_PLATING.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
                case ACCENT -> ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
                case PROP -> ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
                default -> ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            };
            case BACKROOMS -> switch (l) {
                case TOP -> ModBlocks.BACKROOMS_CARPET.get().defaultBlockState();
                case PROP -> ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState();
                case SUB -> ModBlocks.BACKROOMS_LEDGE.get().defaultBlockState();
                default -> Blocks.STONE.defaultBlockState();
            };
        };
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
                                                        StructureManager structures, ChunkAccess chunk) {
        ChunkPos cp = chunk.getPos();
        Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        int min = chunk.getMinBuildHeight(), max = chunk.getMaxBuildHeight();
        BeyondPlan.fill(cp.getMinBlockX(), cp.getMinBlockZ(), 16, 16, min, max, (x, y, z, fill, tag) -> {
            BlockState s = state(fill, tag, x, y, z);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            int lx = x & 15, ly = y & 15, lz = z & 15;
            section.setBlockState(lx, ly, lz, s, false);
            ocean.update(lx, y, lz, s);
            surface.update(lx, y, lz, s);
        });
        return CompletableFuture.completedFuture(chunk);
    }

    /**
     * Creatures on the debris whose middle is in this chunk. The region at this step holds only this one chunk (asking it
     * for a block, the difficulty or an entity anywhere else stops the server), so every creature stands inside it.
     */
    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
        ChunkPos cp = region.getCenter();
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
        for (BeyondMap.Island is : BeyondMap.islands()) {
            if (is.x() >> 4 != cp.x || is.z() >> 4 != cp.z) continue;
            long h = com.jams.relicforge.core.random.Seeds.mix(is.seed() ^ 0x5EA5L);
            int n = (int) Math.floorMod(h, 3);
            for (int k = 0; k < n; k++) {
                EntityType<? extends Mob> type = creature(is.kind(), (int) Math.floorMod(h >>> (8 * k + 4), 16));
                if (type == null) continue;
                int dx = (int) Math.floorMod(h >>> (8 * k + 12), 5) - 2, dz = (int) Math.floorMod(h >>> (8 * k + 20), 5) - 2;
                BlockPos at = new BlockPos(Math.max(x0, Math.min(x0 + 15, is.x() + dx)), is.top() + 4, Math.max(z0, Math.min(z0 + 15, is.z() + dz)));
                while (at.getY() > is.top() - 2 && region.getBlockState(at.below()).isAir()) at = at.below();
                if (region.getBlockState(at.below()).isAir() || at.getY() < region.getMinBuildHeight() + 1 || at.getY() >= region.getMaxBuildHeight()) continue;
                Mob mob = type.create(region.getLevel());
                if (mob == null) continue;
                mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, (float) Math.floorMod(h, 360), 0);
                mob.finalizeSpawn(region, region.getCurrentDifficultyAt(at), MobSpawnType.CHUNK_GENERATION, null, null);
                mob.setPersistenceRequired();
                region.addFreshEntity(mob);
            }
        }
    }

    /** What lives on a piece of debris: grazers on hills, the dish's things that fell out with the rest. */
    static EntityType<? extends Mob> creature(BeyondMap.Debris kind, int roll) {
        return switch (kind) {
            case HILL -> roll < 6 ? EntityType.SHEEP : roll < 11 ? EntityType.COW : roll < 14 ? EntityType.ZOMBIE : EntityType.SKELETON;
            case QUARRY -> roll < 8 ? EntityType.SPIDER : EntityType.SKELETON;
            case SCREEN -> roll < 10 ? EntityType.ENDERMAN : null;
            case ANNEX -> roll < 10 ? EntityType.HUSK : EntityType.SPIDER;
            case BACKROOMS -> roll < 10 ? EntityType.ZOMBIE : null;
        };
    }

    private BlockState[] column(int x, int z, LevelHeightAccessor height) {
        BlockState[] states = new BlockState[height.getHeight()];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        int min = height.getMinBuildHeight();
        BeyondPlan.fill(x, z, 1, 1, min, height.getMaxBuildHeight(), (bx, by, bz, fill, tag) -> states[by - min] = state(fill, tag, bx, by, bz));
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
        double r = Math.sqrt((double) pos.getX() * pos.getX() + (double) pos.getZ() * pos.getZ());
        info.add("Dark between: " + (int) (r - BeyondMap.DOME) + " out from the dome");
    }
}
