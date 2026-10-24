package com.jams.relicforge.transcend;

import com.jams.relicforge.archivist.ArchivistPageItem;
import com.jams.relicforge.core.archivist.Journal;
import com.jams.relicforge.core.rank.EmpyreanArray.House;
import com.jams.relicforge.core.rank.FallenLadders;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.DomeWallFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraftforge.registries.RegistryObject;

/**
 * Fallen Ladders as worldgen (Transcendent lore; layout core.rank.FallenLadders): placed once per overworld chunk (the
 * biome modifier {@code relicforge:fallen_ladder}); a chunk builds the piece whose middle it holds, if any. A Ladder: a
 * burnt-out crucible's broken walls, the stump of an old Ladder, and at its top two identical figures locked in a fight;
 * a chest at its foot keeps a page or two of what the Archivist remembers of the Climb. A Witness: a broken 3 by 3
 * column, and a mural of its house's trophy on a wall facing it.
 */
public class FallenLadderFeature extends Feature<NoneFeatureConfiguration> {
    public static final RegistryObject<FallenLadderFeature> FALLEN_LADDER = DomeWallFeature.FEATURES.register("fallen_ladder", FallenLadderFeature::new);

    public FallenLadderFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        if (level.getLevel().dimension() != Level.OVERWORLD) return false;
        int reach = reach();
        if (reach < 0) return false;
        ChunkPos cp = new ChunkPos(ctx.origin());
        FallenLadders.Piece p = FallenLadders.pieceIn(level.getSeed(), cp.x, cp.z, reach);
        if (p == null) return false;
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.x(), p.z());
        if (y <= level.getMinBuildHeight() + 4) return false;
        build(level, p, y);
        return true;
    }

    /** Whether the Fallen Ladders may stand in this world (the config), and how far out (the dome's wall, if up). */
    public static int reach() {
        if (!com.jams.relicforge.config.ServerConfig.witnessSpires()) return -1;
        return Dome.wall() ? Dome.radius() - 160 : 30_000_000;
    }

    /** Builds {@code p} with its floor at {@code y}; the same blocks whether worldgen or FallenLadderRetrofit builds it. */
    public static void build(WorldGenLevel level, FallenLadders.Piece p, int y) {
        RandomSource rng = RandomSource.create(level.getSeed() ^ ChunkPos.asLong(p.x() >> 4, p.z() >> 4) * 31L);
        if (p.kind() == FallenLadders.Kind.LADDER) ladder(level, new BlockPos(p.x(), y, p.z()), rng);
        else witness(level, new BlockPos(p.x(), y, p.z()), p.house(), p.quarter(), rng);
    }

    private static void set(WorldGenLevel level, BlockPos at, BlockState s) {
        level.setBlock(at, s, Block.UPDATE_CLIENTS);
    }

    private static BlockState worn(RandomSource rng, BlockState a, BlockState b) {
        return rng.nextFloat() < 0.35f ? b : a;
    }

    /** The old Ladder over its burnt-out crucible, its stump, the two figures at the top, and the chest at its foot. */
    private static void ladder(WorldGenLevel level, BlockPos at, RandomSource rng) {
        BlockState wall = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), cracked = Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                set(level, at.offset(dx, -1, dz), rng.nextFloat() < 0.6f ? Blocks.BASALT.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState());
                for (int y = 0; y < 4; y++) set(level, at.offset(dx, y, dz), Blocks.AIR.defaultBlockState());
                if (Math.max(Math.abs(dx), Math.abs(dz)) == 6) {
                    int h = rng.nextInt(7);
                    for (int y = 0; y < h; y++) set(level, at.offset(dx, y, dz), worn(rng, wall, cracked));
                }
            }
        }
        // The stump: a 5 across ring, gapped, standing a good way up.
        int top = 18 + rng.nextInt(14);
        for (int y = 0; y < top; y++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) continue;
                    if (y > 3 && rng.nextFloat() < 0.15f) continue;
                    set(level, at.offset(dx, y, dz), worn(rng, wall, cracked));
                }
            }
        }
        // Its top, and the two figures locked together on it: the only hint of what waits up there.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) set(level, at.offset(dx, top, dz), wall);
        BlockState body = Blocks.CALCITE.defaultBlockState(), head = Blocks.SMOOTH_QUARTZ.defaultBlockState();
        for (int side = -1; side <= 1; side += 2) {
            BlockPos f = at.offset(side * 2, top + 1, 0);
            set(level, f, body);
            set(level, f.above(), body);
            set(level, f.above(2), head);
            set(level, at.offset(side, top + 2, 0), body); // arms, reaching
        }
        set(level, at.offset(0, top + 2, 0), body); // where they grip
        // The chest at its foot: a page or two of the Climb.
        BlockPos chest = at.offset(-5, 0, -5);
        set(level, chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, net.minecraft.core.Direction.SOUTH));
        if (level.getBlockEntity(chest) instanceof ChestBlockEntity c) {
            int pages = 1 + rng.nextInt(2);
            for (int i = 0; i < pages; i++) {
                c.setItem(rng.nextInt(27), ArchivistPageItem.of(Journal.CLIMB_FIRST + rng.nextInt(Journal.LAST - Journal.CLIMB_FIRST + 1)));
            }
            c.setItem(rng.nextInt(27), new ItemStack(Items.GOLD_NUGGET, 3 + rng.nextInt(9)));
            c.setItem(rng.nextInt(27), new ItemStack(Items.AMETHYST_SHARD, 2 + rng.nextInt(5)));
        }
    }

    /** An old Witness: a broken 3 by 3 column, and its house's trophy as a mural on a wall facing it. */
    private static void witness(WorldGenLevel level, BlockPos at, House house, int quarter, RandomSource rng) {
        BlockState stone = Blocks.STONE_BRICKS.defaultBlockState(), cracked = Blocks.CRACKED_STONE_BRICKS.defaultBlockState(),
                mossy = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        int h = 9 + rng.nextInt(12);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                set(level, at.offset(dx, -1, dz), stone);
                int top = h - rng.nextInt(4);
                for (int y = 0; y < top; y++) set(level, at.offset(dx, y, dz), rng.nextFloat() < 0.2f ? mossy : worn(rng, stone, cracked));
            }
        }
        // The mural stands on the side towards its Ladder, looking at the column.
        int[][] toLadder = {{0, 1}, {-1, 0}, {0, -1}, {1, 0}};
        int ox = toLadder[quarter][0], oz = toLadder[quarter][1];
        BlockPos wallMid = at.offset(ox * 4, 0, oz * 4);
        int ax = oz != 0 ? 1 : 0, az = ox != 0 ? 1 : 0; // along the wall
        String[] pic = FallenLadders.mural(house);
        for (int u = -2; u <= 2; u++) {
            for (int v = -1; v <= 3; v++) {
                BlockPos b = wallMid.offset(ax * u, v, az * u);
                boolean frame = v == -1 || v == 3 || Math.abs(u) == 2;
                if (frame) {
                    set(level, b, Blocks.SMOOTH_STONE.defaultBlockState());
                    continue;
                }
                char ch = pic[2 - v].charAt(u + 1);
                set(level, b, switch (ch) {
                    case 'Y' -> Blocks.YELLOW_TERRACOTTA.defaultBlockState();
                    case 'K' -> Blocks.BLACK_CONCRETE.defaultBlockState();
                    case 'T' -> Blocks.WHITE_CONCRETE.defaultBlockState();
                    case 'B' -> Blocks.BLUE_CONCRETE.defaultBlockState();
                    case 'P' -> Blocks.PURPLE_TERRACOTTA.defaultBlockState();
                    case 'C' -> Blocks.CRIMSON_HYPHAE.defaultBlockState();
                    case 'R' -> Blocks.RED_CONCRETE.defaultBlockState();
                    case 'G' -> Blocks.GOLD_BLOCK.defaultBlockState();
                    default -> Blocks.SMOOTH_STONE.defaultBlockState();
                });
            }
        }
    }
}
