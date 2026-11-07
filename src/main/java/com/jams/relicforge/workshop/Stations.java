package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.forge.BraceBlock;
import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.StationTier;
import com.jams.relicforge.block.WorkshopStationBlock;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * rf750 (forging rework): what a workshop station is built from and what stands round it, and so its level
 * ({@link StationLevel}). Structures are rules, not blueprints (Jams: "customizable and visibly upgradable"):
 *
 * <ul>
 *   <li><b>Grade</b> comes from block tags ({@code relicforge:workshop/grade_stone}, {@code grade_nether},
 *       {@code grade_resonant}), so any tagged block counts and a datapack can add its own.</li>
 *   <li>The <b>Casting Forge</b> (the Hearth) needs a closed kiln chamber: a hollow of air behind or beside it, at most
 *       {@link #CHAMBER_MAX} blocks, walled all round. Three in four of its wall blocks set the grade, so a window or a
 *       bit of trim in the wall doesn't break it. The hollow's size is the kiln's capacity.</li>
 *   <li>Every other station stands on a <b>footing</b>: the block under it sets its grade.</li>
 *   <li><b>Fixtures</b> count anywhere within {@link StationLevel#FIXTURE_REACH} blocks of the core; one fixture may
 *       serve two stations. Decor that isn't part of a rule never breaks anything.</li>
 * </ul>
 *
 * Each scan also sets the core's tier property (its model) from its level, so a station visibly grows: levels 1-2 show
 * Crude, 3-4 Tempered, 5 Resonant. That is also how stations placed before rf750 come back as Crude cores (Jams,
 * answer 20): their old tier is read from their structure now, which nobody has built yet.
 */
public final class Stations {
    private Stations() {}

    public static final TagKey<Block> GRADE_STONE = tag("workshop/grade_stone");
    public static final TagKey<Block> GRADE_NETHER = tag("workshop/grade_nether");
    public static final TagKey<Block> GRADE_RESONANT = tag("workshop/grade_resonant");
    /** A kiln's hollow holds at most this many blocks of air. */
    public static final int CHAMBER_MAX = 27;
    /** Units of metal a block of kiln hollow holds. */
    public static final int UNITS_PER_BLOCK = 2;

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, RelicForge.id(path));
    }

    /** The stations that have levels of their own. The Bellows and the Quench Trough are fixtures of their stations. */
    public enum Kind {
        CASTING_FORGE, ANVIL, SOUL_FONT, RESONANCE_ALTAR, INSCRIPTION_TABLE, GRINDSTONE_MILL, ARMOURERS_STAND, BALANCE_BEAM, LATHE, STITCHING_FRAME,
        JEWELLERS_BENCH, INLAY_BENCH, WIRE_BENCH;

        @Nullable
        public static Kind of(BlockState state) {
            if (state.getBlock() instanceof RelicForgeBlock) return CASTING_FORGE;
            if (!(state.getBlock() instanceof WorkshopStationBlock b)) return null;
            return switch (b.station()) {
                case FORGE_ANVIL -> ANVIL;
                case SOUL_FONT -> SOUL_FONT;
                case RESONANCE_ALTAR -> RESONANCE_ALTAR;
                case INSCRIPTION_TABLE -> INSCRIPTION_TABLE;
                case GRINDSTONE_MILL -> GRINDSTONE_MILL;
                case ARMOURERS_STAND -> ARMOURERS_STAND;
                case BALANCE_BEAM -> BALANCE_BEAM;
                case LATHE -> LATHE;
                case STITCHING_FRAME -> STITCHING_FRAME;
                case JEWELLERS_BENCH -> JEWELLERS_BENCH;
                case INLAY_BENCH -> INLAY_BENCH;
                case WIRE_BENCH -> WIRE_BENCH;
                default -> null;
            };
        }
    }

    /** One level's fixture: what counts, and how many of it. */
    public record Fixture(String id, int count, Predicate<BlockState> counts) {}

    /** What a station stands at now. {@code fixtures} is per level 2..5 whether that level's fixture is there. */
    public record Reading(Kind kind, int grade, boolean[] fixtures, int level, int capacity, int bellows, @Nullable BlockPos chamber) {
        public WorkshopTier tier() {
            return StationLevel.tier(Math.max(1, level));
        }

        /** The level the old relic path reads: a Hearth with no kiln built still forges relics, at level 1. */
        public int relicLevel() {
            return Math.max(1, level);
        }
    }

    private static Predicate<BlockState> is(Block b) {
        return s -> s.is(b);
    }

    private static boolean brace(BlockState s, StationTier atLeast) {
        return s.getBlock() instanceof BraceBlock && s.getValue(StationTier.PROPERTY).ordinal() >= atLeast.ordinal();
    }

    /** The fixtures of levels 2, 3, 4 and 5 for each station. */
    public static List<Fixture> fixtures(Kind kind) {
        Fixture tempered = new Fixture("tempered_brace", 1, s -> brace(s, StationTier.TEMPERED));
        Fixture resonant = new Fixture("resonant_brace", 1, s -> brace(s, StationTier.RESONANT));
        return switch (kind) {
            case CASTING_FORGE -> List.of(new Fixture("chimney", 1, is(ModBlocks.CHIMNEY.get())),
                    new Fixture("second_bellows", 2, is(ModBlocks.BELLOWS_FURNACE.get())), tempered, resonant);
            case ANVIL -> List.of(new Fixture("brazier", 1, s -> s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT)),
                    new Fixture("hammer_rack", 1, is(ModBlocks.HAMMER_RACK.get())), tempered, resonant);
            case SOUL_FONT -> List.of(new Fixture("candles", 2, s -> s.is(BlockTags.CANDLES)),
                    new Fixture("soul_lanterns", 2, is(Blocks.SOUL_LANTERN)), tempered, resonant);
            case RESONANCE_ALTAR -> List.of(new Fixture("amethyst", 1, is(Blocks.AMETHYST_CLUSTER)),
                    new Fixture("candles", 2, s -> s.is(BlockTags.CANDLES)), tempered, resonant);
            case INSCRIPTION_TABLE -> List.of(new Fixture("bookshelves", 2, s -> s.is(Blocks.BOOKSHELF) || s.is(Blocks.CHISELED_BOOKSHELF)),
                    new Fixture("lectern", 1, is(Blocks.LECTERN)), tempered, resonant);
            // rf750 step 2: the treadle (a grindstone to pedal) and the drip cooler (a water cauldron); from level 4 powered.
            case GRINDSTONE_MILL -> List.of(new Fixture("treadle", 1, is(Blocks.GRINDSTONE)),
                    new Fixture("drip_cooler", 1, is(Blocks.WATER_CAULDRON)), tempered, resonant);
            case ARMOURERS_STAND -> List.of(new Fixture("anvil", 1, s -> s.is(BlockTags.ANVIL)),
                    new Fixture("smithing_table", 1, is(Blocks.SMITHING_TABLE)), tempered, resonant);
            case BALANCE_BEAM -> List.of(new Fixture("chains", 2, is(Blocks.CHAIN)),
                    new Fixture("lantern", 1, s -> s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN)), tempered, resonant);
            // rf753 step 3: a chisel chest (a barrel) and a flywheel (a stonecutter's wheel); from level 4 powered.
            case LATHE -> List.of(new Fixture("chisel_chest", 1, is(Blocks.BARREL)),
                    new Fixture("flywheel", 1, is(Blocks.STONECUTTER)), tempered, resonant);
            // A loom, then a spool rack (two blocks of wool: waxed thread forgives the pull).
            case STITCHING_FRAME -> List.of(new Fixture("loom", 1, is(Blocks.LOOM)),
                    new Fixture("spool_rack", 2, s -> s.is(BlockTags.WOOL)), tempered, resonant);
            // Forging rework step 4: a loupe (tinted glass) shows the grain clearer and opens the recut; a stonecutter's wheel.
            case JEWELLERS_BENCH -> List.of(new Fixture("loupe", 1, is(Blocks.TINTED_GLASS)),
                    new Fixture("cutting_wheel", 1, is(Blocks.STONECUTTER)), tempered, resonant);
            case INLAY_BENCH -> List.of(new Fixture("bookshelves", 2, s -> s.is(Blocks.BOOKSHELF) || s.is(Blocks.CHISELED_BOOKSHELF)),
                    new Fixture("lectern", 1, is(Blocks.LECTERN)), tempered, resonant);
            // The Wire Bench: a draw plate's extra die (a lightning rod's copper), then an annealing furnace.
            case WIRE_BENCH -> List.of(new Fixture("draw_plate", 1, is(Blocks.LIGHTNING_ROD)),
                    new Fixture("annealing_furnace", 1, is(Blocks.BLAST_FURNACE)), tempered, resonant);
        };
    }

    /** A block's grade: 5, 3 or 1 by its tag, else 0. */
    public static int grade(BlockState s) {
        if (s.is(GRADE_RESONANT)) return 5;
        if (s.is(GRADE_NETHER)) return 3;
        if (s.is(GRADE_STONE)) return 1;
        return 0;
    }

    /** Reads the station whose core is at {@code core}, or null if there isn't one. Also sets the core's look from its level. */
    @Nullable
    public static Reading read(Level level, BlockPos core) {
        BlockState state = level.getBlockState(core);
        Kind kind = Kind.of(state);
        if (kind == null) return null;
        int grade, capacity = 0;
        BlockPos chamber = null;
        if (kind == Kind.CASTING_FORGE) {
            Chamber c = chamber(level, core, state);
            grade = c == null ? 0 : c.grade;
            capacity = c == null ? 0 : c.air * UNITS_PER_BLOCK;
            chamber = c == null ? null : c.start;
        } else {
            grade = grade(level.getBlockState(core.below()));
        }
        // The fixtures round the core, counted once each.
        List<Fixture> fx = fixtures(kind);
        int[] found = new int[fx.size()];
        int bellows = 0, shelves = 0, tables = 0;
        int r = StationLevel.FIXTURE_REACH;
        for (BlockPos p : BlockPos.betweenClosed(core.offset(-r, -r, -r), core.offset(r, r, r))) {
            if (p.equals(core)) continue;
            BlockState s = level.getBlockState(p);
            if (s.isAir()) continue;
            for (int i = 0; i < fx.size(); i++) if (fx.get(i).counts().test(s)) found[i]++;
            if (s.is(ModBlocks.BELLOWS_FURNACE.get())) bellows++;
            if (s.is(ModBlocks.SHELF.get())) shelves++;
            if (s.is(ModBlocks.CASTING_TABLE.get())) tables++;
        }
        boolean[] have = new boolean[fx.size()];
        for (int i = 0; i < fx.size(); i++) have[i] = found[i] >= fx.get(i).count();
        // The kiln's own parts: without a bellows, a shelf and a casting table it can't cast at all.
        if (kind == Kind.CASTING_FORGE && (bellows == 0 || shelves == 0 || tables == 0)) grade = Math.min(grade, 0);
        int lvl = StationLevel.level(grade, have);
        Reading out = new Reading(kind, grade, have, lvl, capacity, bellows, chamber);
        show(level, core, state, out);
        return out;
    }

    /** The core's look follows its level: Crude to 2, Tempered to 4, Resonant at 5. */
    private static void show(Level level, BlockPos core, BlockState state, Reading r) {
        if (level.isClientSide() || !state.hasProperty(StationTier.PROPERTY)) return;
        StationTier want = StationTier.of(r.tier());
        if (state.getValue(StationTier.PROPERTY) != want) level.setBlock(core, state.setValue(StationTier.PROPERTY, want), 3);
    }

    /** Relic forging rework (R6 A): what counts as a standing stone round the Attunement Circle (walls, amethyst...). */
    public static final TagKey<Block> RING_STONE = tag("workshop/ring_stone");
    /** How far out the circle's stones stand: a ring 2 to 5 blocks from the altar, a block below it to two above. */
    public static final int STONE_NEAR = 2, STONE_FAR = 5;

    /**
     * Relic forging rework (R6 A): the standing stones round a Resonance Altar (the Attunement Circle's core), counted one
     * per column, so a stone two blocks tall is still one stone. Each steadies one of the altar's rings.
     */
    public static int stones(Level level, BlockPos core) {
        Set<Long> columns = new HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(core.offset(-STONE_FAR, -1, -STONE_FAR), core.offset(STONE_FAR, 2, STONE_FAR))) {
            int dx = Math.abs(p.getX() - core.getX()), dz = Math.abs(p.getZ() - core.getZ());
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < STONE_NEAR || d > STONE_FAR + 0.5) continue;
            if (level.getBlockState(p).is(RING_STONE)) columns.add(BlockPos.asLong(p.getX(), 0, p.getZ()));
        }
        return columns.size();
    }

    /** The level of the station at {@code pos}, 0 if none or its structure doesn't hold. */
    public static int level(Level level, BlockPos pos) {
        Reading r = read(level, pos);
        return r == null ? 0 : r.level();
    }

    // --- the kiln's chamber ---------------------------------------------------------------------------

    private record Chamber(BlockPos start, int air, int grade) {}

    /**
     * The kiln's hollow: tried behind the Hearth first, then to its sides and above. A hollow that runs past
     * {@link #CHAMBER_MAX} blocks is open to the world and isn't a kiln.
     */
    @Nullable
    private static Chamber chamber(Level level, BlockPos core, BlockState state) {
        List<Direction> order = new ArrayList<>();
        Direction facing = state.hasProperty(RelicForgeBlock.FACING) ? state.getValue(RelicForgeBlock.FACING) : Direction.NORTH;
        order.add(facing.getOpposite());
        order.add(facing.getClockWise());
        order.add(facing.getCounterClockWise());
        order.add(Direction.UP);
        for (Direction d : order) {
            BlockPos start = core.relative(d);
            if (!level.getBlockState(start).isAir()) continue;
            Chamber c = flood(level, core, start);
            if (c != null) return c;
        }
        return null;
    }

    @Nullable
    private static Chamber flood(Level level, BlockPos core, BlockPos start) {
        Set<BlockPos> air = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        air.add(start);
        int walls = 0, graded1 = 0, graded3 = 0, graded5 = 0;
        Set<BlockPos> seenWalls = new HashSet<>();
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (air.contains(n) || seenWalls.contains(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.isAir()) {
                    if (air.size() >= CHAMBER_MAX) return null; // open to the world
                    air.add(n.immutable());
                    queue.add(n.immutable());
                    continue;
                }
                seenWalls.add(n.immutable());
                // The Hearth itself and the kiln's fixtures may stand in the wall; they don't grade it.
                if (n.equals(core) || s.is(ModBlocks.BELLOWS_FURNACE.get()) || s.is(ModBlocks.CHIMNEY.get())) continue;
                walls++;
                int g = grade(s);
                if (g >= 1) graded1++;
                if (g >= 3) graded3++;
                if (g >= 5) graded5++;
            }
        }
        if (walls == 0) return null;
        int grade = graded5 * 4 >= walls * 3 ? 5 : graded3 * 4 >= walls * 3 ? 3 : graded1 * 4 >= walls * 3 ? 1 : 0;
        return new Chamber(start.immutable(), air.size(), grade);
    }
}
