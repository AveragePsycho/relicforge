package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan.Fill;
import com.jams.relicforge.core.archivist.beyond.BeyondDebris;
import com.jams.relicforge.core.archivist.beyond.BeyondDebris.Mat;
import com.jams.relicforge.backrooms.BackroomsCarpetBlock;
import com.jams.relicforge.backrooms.BackroomsFurnitureBlock;
import com.jams.relicforge.backrooms.CeilingTileBlock;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.backrooms.OfficeFurnitureBlock;
import com.jams.relicforge.backrooms.WallpaperBlock;
import com.jams.relicforge.block.PremisesWallBlock;
import com.jams.relicforge.dome.WallFace;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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

    /** A block of debris ({@link BeyondDebris}): what it is, which way it looks, its variant. */
    static BlockState island(int tag, int x, int y, int z) {
        Mat m = BeyondDebris.mat(tag);
        int f = BeyondDebris.facing(tag), v = BeyondDebris.variant(tag);
        Direction way = Direction.from2DDataValue(f);
        int annex = Aspect.ANNEX.ordinal();
        boolean odd = ((x ^ z ^ y) & 1) != 0;
        return switch (m) {
            case GRASS -> Blocks.GRASS_BLOCK.defaultBlockState();
            case DIRT -> Blocks.DIRT.defaultBlockState();
            case PODZOL -> Blocks.PODZOL.defaultBlockState();
            case SAND -> Blocks.SAND.defaultBlockState();
            case SANDSTONE -> Blocks.SANDSTONE.defaultBlockState();
            case SNOW_BLOCK -> Blocks.SNOW_BLOCK.defaultBlockState();
            case SNOW -> Blocks.SNOW.defaultBlockState();
            case STONE -> Blocks.STONE.defaultBlockState();
            case ANDESITE -> Blocks.ANDESITE.defaultBlockState();
            case ORE -> (switch (v) {
                case 0 -> Blocks.IRON_ORE;
                case 1 -> Blocks.COPPER_ORE;
                case 2 -> Blocks.GOLD_ORE;
                default -> Blocks.COAL_ORE;
            }).defaultBlockState();
            case DEEPSLATE -> Blocks.DEEPSLATE.defaultBlockState();
            case DEEP_ORE -> (switch (v % 4) {
                case 0 -> Blocks.DEEPSLATE_DIAMOND_ORE;
                case 1 -> Blocks.DEEPSLATE_REDSTONE_ORE;
                case 2 -> Blocks.DEEPSLATE_GOLD_ORE;
                default -> Blocks.DEEPSLATE_IRON_ORE;
            }).defaultBlockState();
            case BEDROCK -> Blocks.BEDROCK.defaultBlockState();
            case ROOTS -> Blocks.HANGING_ROOTS.defaultBlockState();
            case SHORT_GRASS -> Blocks.GRASS.defaultBlockState();
            case FLOWER -> (switch (v % 6) {
                case 0 -> Blocks.POPPY;
                case 1 -> Blocks.DANDELION;
                case 2 -> Blocks.CORNFLOWER;
                case 3 -> Blocks.OXEYE_DAISY;
                case 4 -> Blocks.AZURE_BLUET;
                default -> Blocks.ALLIUM;
            }).defaultBlockState();
            case FERN -> Blocks.FERN.defaultBlockState();
            case DEAD_BUSH -> Blocks.DEAD_BUSH.defaultBlockState();
            case CACTUS -> Blocks.CACTUS.defaultBlockState();
            case LOG -> (v == 1 ? Blocks.BIRCH_LOG : v == 2 ? Blocks.SPRUCE_LOG : Blocks.OAK_LOG).defaultBlockState();
            case LEAVES -> (v == 1 ? Blocks.BIRCH_LEAVES : v == 2 ? Blocks.SPRUCE_LEAVES : Blocks.OAK_LEAVES).defaultBlockState()
                    .setValue(LeavesBlock.PERSISTENT, true);
            case CONCRETE -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case CONCRETE_LIGHT -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case SMOOTH -> Blocks.SMOOTH_STONE.defaultBlockState();
            case REBAR -> bars(Blocks.IRON_BARS.defaultBlockState(), v == 1 ? -1 : f);
            case CABLE -> Blocks.CHAIN.defaultBlockState();
            case PAINT -> (v == 1 ? Blocks.WHITE_CONCRETE : v == 2 ? Blocks.BLACK_CONCRETE : Blocks.YELLOW_CONCRETE).defaultBlockState();
            case BEAM -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case CARPET -> ModBlocks.BACKROOMS_CARPET.get().defaultBlockState().setValue(BackroomsCarpetBlock.DAMP, Math.min(2, v));
            case WALLPAPER -> ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState().setValue(WallpaperBlock.PATTERN, Math.min(2, v))
                    .setValue(WallpaperBlock.AXIS, f == 0 ? Direction.Axis.X : Direction.Axis.Z);
            case CEILING -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState().setValue(CeilingTileBlock.TILE, CeilingTileBlock.Kind.values()[Math.min(3, v)]);
            case PANEL -> ModBlocks.FLUORESCENT_PANEL.get().defaultBlockState().setValue(FluorescentPanelBlock.LIT, v == 0);
            case SODIUM -> ModBlocks.SODIUM_LAMP.get().defaultBlockState();
            case CAGED -> ModBlocks.CAGED_LAMP.get().defaultBlockState();
            case SCONCE -> ModBlocks.SCONCE.get().defaultBlockState().setValue(FluorescentPanelBlock.FACING, way);
            case PARTITION -> bars(ModBlocks.CUBICLE_PARTITION.get().defaultBlockState(), f);
            case DESK -> ModBlocks.OFFICE_DESK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, way);
            case CHAIR -> ModBlocks.OFFICE_CHAIR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, way);
            case MONITOR -> ModBlocks.OFFICE_MONITOR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, way)
                    .setValue(OfficeFurnitureBlock.LIT, v == 1);
            case PARKADE -> ModBlocks.PARKADE_FIXTURE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, way)
                    .setValue(BackroomsFurnitureBlock.VARIANT, Math.min(9, v));
            case WET_TILE -> ModBlocks.WET_TILE.get().defaultBlockState();
            case POOL_LIGHT -> ModBlocks.POOL_LIGHT.get().defaultBlockState().setValue(FluorescentPanelBlock.FACING, way);
            case WATER -> Blocks.WATER.defaultBlockState();
            case GLASS -> Blocks.GLASS.defaultBlockState();
            case QUARTZ -> Blocks.SMOOTH_QUARTZ.defaultBlockState();
            case PLANKS -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
            case RUNNER -> Blocks.RED_CARPET.defaultBlockState();
            case DOOR -> Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, way)
                    .setValue(DoorBlock.HALF, v == 1 ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER);
            case BED -> Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, way)
                    .setValue(BedBlock.PART, v == 1 ? BedPart.HEAD : BedPart.FOOT);
            case GRATE -> ModBlocks.CATWALK_GRATE.get().defaultBlockState();
            case PIPE -> (v == 1 ? Blocks.OXIDIZED_CUT_COPPER : v == 2 ? Blocks.EXPOSED_CUT_COPPER : Blocks.WEATHERED_CUT_COPPER).defaultBlockState();
            case SKY -> Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState();
            case CLOUD -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case SKY_DEAD -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case SKY_GLASS -> Blocks.TINTED_GLASS.defaultBlockState();
            // another hour on a screen that slipped: dusk, night, a grey vault
            case SKY_OTHER -> (v == 0 ? Blocks.ORANGE_CONCRETE : v == 1 ? Blocks.BLUE_CONCRETE : Blocks.GRAY_CONCRETE_POWDER).defaultBlockState();
            case WALL_FACE -> ModBlocks.PREMISES_WALL.get().defaultBlockState()
                    .setValue(PremisesWallBlock.PART, WallFace.Part.values()[Math.min(WallFace.Part.values().length - 1, v)]);
            case LATTICE -> ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
            case COMB -> ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
            case CONDUIT -> ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex)
                    .setValue(BlightConduitBlock.LIT, v == 1);
            case CHITIN -> ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            case PLATING -> ModBlocks.BLIGHT_PLATING.get().defaultBlockState().setValue(BlightBlocks.ASPECT, annex);
        };
    }

    /** Bars, a partition: joined along an axis (0 x, 1 z), or standing alone (-1). */
    private static BlockState bars(BlockState s, int axis) {
        return s.setValue(CrossCollisionBlock.EAST, axis == 0).setValue(CrossCollisionBlock.WEST, axis == 0)
                .setValue(CrossCollisionBlock.NORTH, axis == 1).setValue(CrossCollisionBlock.SOUTH, axis == 1);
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

    /** What lives on a piece of debris: grazers on the grounds, the building's own things in its rooms, nothing on a wall. */
    static EntityType<? extends Mob> creature(BeyondMap.Debris kind, int roll) {
        return switch (kind) {
            case GROUNDS -> roll < 6 ? EntityType.SHEEP : roll < 11 ? EntityType.COW : roll < 14 ? EntityType.ZOMBIE : EntityType.SKELETON;
            case UNDERFLOOR, BOILER -> roll < 8 ? EntityType.SPIDER : roll < 12 ? EntityType.SKELETON : null;
            case SKY_PANEL -> roll < 8 ? EntityType.ENDERMAN : null;
            case WALL -> null;
            case OFFICE, HOTEL, PARKADE -> roll < 9 ? EntityType.ZOMBIE : null;
            case POOL -> roll < 10 ? EntityType.DROWNED : null;
            case ANNEX -> roll < 10 ? EntityType.HUSK : EntityType.SPIDER;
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
