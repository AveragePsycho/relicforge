package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.forge.BraceBlock;
import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.StationTier;
import com.jams.relicforge.block.WorkshopStationBlock;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.StationBody;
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
        CASTING_FORGE, ANVIL, SOUL_FONT, RESONANCE_ALTAR, GRINDSTONE_MILL, ARMOURERS_STAND, BALANCE_BEAM, LATHE, STITCHING_FRAME,
        JEWELLERS_BENCH, INLAY_BENCH, WIRE_BENCH, QUENCH_TROUGH, FITTERS_BENCH;

        @Nullable
        public static Kind of(BlockState state) {
            if (state.getBlock() instanceof RelicForgeBlock) return CASTING_FORGE;
            if (!(state.getBlock() instanceof WorkshopStationBlock b)) return null;
            return switch (b.station()) {
                case FORGE_ANVIL -> ANVIL;
                case SOUL_FONT -> SOUL_FONT;
                case RESONANCE_ALTAR -> RESONANCE_ALTAR;
                case GRINDSTONE_MILL -> GRINDSTONE_MILL;
                case ARMOURERS_STAND -> ARMOURERS_STAND;
                case BALANCE_BEAM -> BALANCE_BEAM;
                case LATHE -> LATHE;
                case STITCHING_FRAME -> STITCHING_FRAME;
                case JEWELLERS_BENCH -> JEWELLERS_BENCH;
                case INLAY_BENCH -> INLAY_BENCH;
                case WIRE_BENCH -> WIRE_BENCH;
                case QUENCH_TROUGH -> QUENCH_TROUGH;
                case FITTERS_BENCH -> FITTERS_BENCH;
                default -> null;
            };
        }
    }

    /** One level's fixture: what counts, and how many of it. */
    public record Fixture(String id, int count, Predicate<BlockState> counts) {}

    /** What a station stands at now. {@code fixtures} is per level 2..5 whether that level's fixture is there. */
    public record Reading(Kind kind, int grade, boolean[] fixtures, int level, int capacity, int bellows, @Nullable BlockPos chamber, Rig rig,
                          com.jams.relicforge.core.workshop.KilnStone.Mix stone, List<BlockPos> ice) {
        public Reading(Kind kind, int grade, boolean[] fixtures, int level, int capacity, int bellows, @Nullable BlockPos chamber, Rig rig) {
            this(kind, grade, fixtures, level, capacity, bellows, chamber, rig, com.jams.relicforge.core.workshop.KilnStone.Mix.NONE, List.of());
        }

        /** Kiln stones: the kiln's quirk (plain for any other station). */
        public com.jams.relicforge.core.workshop.KilnStone.Quirk quirk() {
            return stone.quirk();
        }

        /** The kiln's heat ceiling: its level, a tall chimney, and its stone (sandstone runs a step cooler). */
        public int ceiling() {
            return Math.max(1, Math.min(StationLevel.MAX, StationBody.ceiling(level, rig.count("chimney")) + stone.quirk().heat()));
        }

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
            // rf775 (W3 A): the kiln has no ladder; its walls and the parts touching them set its level.
            case CASTING_FORGE -> List.of();
            case ANVIL -> List.of(new Fixture("brazier", 1, s -> s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT)),
                    new Fixture("hammer_rack", 1, is(ModBlocks.HAMMER_RACK.get())), tempered, resonant);
            case SOUL_FONT -> List.of(new Fixture("candles", 2, s -> s.is(BlockTags.CANDLES)),
                    new Fixture("soul_lanterns", 2, is(Blocks.SOUL_LANTERN)), tempered, resonant);
            case RESONANCE_ALTAR -> List.of(new Fixture("amethyst", 1, is(Blocks.AMETHYST_CLUSTER)),
                    new Fixture("candles", 2, s -> s.is(BlockTags.CANDLES)), tempered, resonant);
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
            // Expandable stations: these two never had a ladder; they read their body and parts only.
            case QUENCH_TROUGH, FITTERS_BENCH -> List.of();
        };
    }

    /** A block's grade: 5, 3 or 1 by its tag, else 0. A slab or stair grades as its stone (workshop rooms, K1 A). */
    public static int grade(BlockState s) {
        int g = tagGrade(s);
        if (g > 0) return g;
        if (s.getBlock() instanceof net.minecraft.world.level.block.SlabBlock || s.getBlock() instanceof net.minecraft.world.level.block.StairBlock) {
            Block base = baseOf(s.getBlock());
            if (base != null) return tagGrade(base.defaultBlockState());
        }
        return 0;
    }

    private static int tagGrade(BlockState s) {
        if (s.is(GRADE_RESONANT)) return 5;
        if (s.is(GRADE_NETHER)) return 3;
        if (s.is(GRADE_STONE)) return 1;
        return 0;
    }

    private static final java.util.Map<Block, java.util.Optional<Block>> BASES = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The full block a slab or stair is cut from, by its id: "stone_brick_slab" is "stone_bricks", "cobblestone_stairs"
     * is "cobblestone", "quartz_slab" is "quartz_block"; null if none is found.
     */
    @Nullable
    static Block baseOf(Block cut) {
        return BASES.computeIfAbsent(cut, b -> {
            var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(b);
            if (key == null) return java.util.Optional.empty();
            String path = key.getPath();
            String stem = path.endsWith("_slab") ? path.substring(0, path.length() - 5)
                    : path.endsWith("_stairs") ? path.substring(0, path.length() - 7) : null;
            if (stem == null) return java.util.Optional.empty();
            for (String c : new String[] {stem, stem + "s", stem + "_block", stem.replace("_brick", "_bricks"), stem.replace("_tile", "_tiles")}) {
                Block found = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(
                        new net.minecraft.resources.ResourceLocation(key.getNamespace(), c));
                if (found != null && found != Blocks.AIR) return java.util.Optional.of(found);
            }
            return java.util.Optional.empty();
        }).orElse(null);
    }

    /** Whether the block is a part of any station (furniture, never a floor). */
    public static boolean anyPart(BlockState s) {
        if (s.isAir()) return false;
        for (String station : StationBody.SPECS.keySet()) if (part(station, s) != null) return true;
        return kilnPart(s) != null;
    }

    /** Reads the station whose core is at {@code core}, or null if there isn't one. Also sets the core's look from its level. */
    @Nullable
    public static Reading read(Level level, BlockPos core) {
        BlockState state = level.getBlockState(core);
        Kind kind = Kind.of(state);
        if (kind == null) return null;
        // Expandable stations: a station with a body reads its body and parts, not the fixture ladder.
        StationBody.Spec spec = state.getBlock() instanceof WorkshopStationBlock b ? StationBody.of(b.station().id()) : null;
        if (spec != null) {
            Rig rig = body(level, core, spec);
            Reading out = new Reading(kind, rig.grade(), new boolean[0], rig.level(), 0, 0, null, rig);
            show(level, core, state, out);
            return out;
        }
        if (kind == Kind.CASTING_FORGE) {
            // rf775 (W2-W4 A): the kiln reads as the other stations do: its walls are its body, the parts that touch them
            // count, and its level is the walls' grade plus its parts. No ladder; a bare kiln still melts and pours.
            Kiln k = kiln(level, core);
            int grade = k == null ? 0 : k.rig().grade();
            Rig rig = k == null ? Rig.NONE : k.rig();
            // Kiln stones: the walls' families stretch or shrink what the hollow holds.
            var mix = k == null ? com.jams.relicforge.core.workshop.KilnStone.Mix.NONE : k.mix();
            int capacity = k == null ? 0 : Math.max(1, (int) Math.round(k.hollow().size() * UNITS_PER_BLOCK * mix.quirk().room()));
            Reading out = new Reading(kind, grade, new boolean[0], k == null ? 0 : rig.level(), capacity, rig.count("bellows"),
                    k == null ? null : k.start(), rig, mix, k == null ? List.of() : k.ice());
            show(level, core, state, out);
            return out;
        }
        // Workshop rooms (K1 A): the room's floor, or the floor under and round the core in the open.
        int grade = Rooms.grade(level, Rooms.of(level, List.of(core.immutable()), Set.of(), false), List.of(core.immutable()));
        // The fixtures round the core, counted once each.
        List<Fixture> fx = fixtures(kind);
        int[] found = new int[fx.size()];
        int r = StationLevel.FIXTURE_REACH;
        for (BlockPos p : BlockPos.betweenClosed(core.offset(-r, -r, -r), core.offset(r, r, r))) {
            if (p.equals(core)) continue;
            BlockState s = level.getBlockState(p);
            if (s.isAir()) continue;
            for (int i = 0; i < fx.size(); i++) if (fx.get(i).counts().test(s)) found[i]++;
        }
        boolean[] have = new boolean[fx.size()];
        for (int i = 0; i < fx.size(); i++) have[i] = found[i] >= fx.get(i).count();
        int lvl = StationLevel.level(grade, have);
        Reading out = new Reading(kind, grade, have, lvl, 0, 0, null, Rig.NONE);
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

    /** Expandable stations: what the station at {@code pos} is built as, {@link Rig#NONE} for none or a ladder station. */
    public static Rig rig(Level level, BlockPos pos) {
        Reading r = read(level, pos);
        return r == null ? Rig.NONE : r.rig();
    }

    // --- expandable stations: the body and its parts ----------------------------------------------------

    /** The block a station's body is built of. */
    @Nullable
    public static Block bodyBlock(StationBody.Spec spec) {
        return net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(RelicForge.id(spec.body()));
    }

    /**
     * Reads a station's body: its body blocks joined side by side to the core (on the core's own layer, up to the
     * spec's size), the footing under all of them (its grade), and the parts touching any of them, nearest first.
     */
    static Rig body(Level level, BlockPos core, StationBody.Spec spec) {
        return layout(level, core, spec).rig();
    }

    /**
     * rf775: a station's body as built: its blocks, every spot touching it (nearest the core first), and what it reads as.
     * Workshop rooms: also its room ({@code room}), and every part found, bolted ones touching first and then room parts
     * in reach, each nearest first ({@code partAt}/{@code parts}), in the order {@link StationBody#assemble} counts them.
     */
    public record Layout(List<BlockPos> body, List<BlockPos> touching, com.jams.relicforge.core.workshop.WorkshopRoom.Room room,
                         List<BlockPos> partAt, List<String> parts, int bolted, Rig rig) {}

    public static Layout layout(Level level, BlockPos core, StationBody.Spec spec) {
        return layout(level, core, spec, false);
    }

    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** The body blocks that stand on the floor: those with no body block under them (a dais's lowest step, the core). */
    public static List<BlockPos> ground(List<BlockPos> body) {
        Set<BlockPos> set = new HashSet<>(body);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : body) if (!set.contains(p.below())) out.add(p);
        return out;
    }

    public static Layout layout(Level level, BlockPos core, StationBody.Spec spec, boolean fresh) {
        Block bodyBlock = bodyBlock(spec);
        List<BlockPos> body = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        body.add(core.immutable());
        seen.add(core.immutable());
        // Jams 2026-11-08: a station that stands on its body (the Soul Font on its dais, the Armourer's Stand on its
        // floor) reads the body from the block under it: across and down, never back up to the core's layer.
        BlockPos start = spec.under() ? core.below().immutable() : core.immutable();
        if (!spec.under()) queue.add(start);
        else if (bodyBlock != null && level.getBlockState(start).is(bodyBlock)) {
            seen.add(start);
            body.add(start);
            queue.add(start);
        }
        while (!queue.isEmpty() && body.size() < spec.maxSize()) {
            BlockPos p = queue.poll();
            for (Direction d : spec.under() ? Direction.values() : HORIZONTAL) {
                BlockPos n = p.relative(d).immutable();
                if (spec.under() && n.getY() >= core.getY()) continue;
                if (!seen.add(n) || body.size() >= spec.maxSize()) continue;
                if (bodyBlock != null && level.getBlockState(n).is(bodyBlock)) {
                    body.add(n);
                    queue.add(n);
                }
            }
        }
        // Workshop rooms (K1 A): the closed room's floor grades it, or in the open the floor under and round the body
        // (under the body's lowest blocks: a dais's upper steps stand on its lower ones, not on the floor).
        var room = Rooms.of(level, body, Set.of(), fresh);
        int grade = Rooms.grade(level, room, ground(body));
        // Every block touching the body (beside it or above it, never the footing), nearest the core first.
        Set<BlockPos> bodySet = new HashSet<>(body);
        List<BlockPos> touching = new ArrayList<>();
        Set<BlockPos> seenTouch = new HashSet<>();
        for (BlockPos p : body) {
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN) continue;
                BlockPos n = p.relative(d).immutable();
                if (bodySet.contains(n) || !seenTouch.add(n)) continue;
                touching.add(n);
                // A part may also stand on a part's spot one up (a rack on the wall above the bench).
                BlockPos up = n.above().immutable();
                if (d != Direction.UP && !bodySet.contains(up) && seenTouch.add(up)) touching.add(up);
            }
        }
        touching.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(core)));
        List<BlockPos> at = new ArrayList<>();
        List<String> found = new ArrayList<>();
        for (BlockPos p : touching) {
            String id = part(spec.station(), level.getBlockState(p));
            if (id != null) {
                at.add(p);
                found.add(id);
            }
        }
        int bolted = found.size();
        // K3 A: room parts anywhere in the room (or near, in the open); a bolted part out there doesn't count.
        Set<BlockPos> skip = new HashSet<>(bodySet);
        skip.addAll(touching);
        List<String> roomFound = new ArrayList<>();
        for (BlockPos p : Rooms.roomSpots(level, core, room, skip)) {
            String id = part(spec.station(), level.getBlockState(p));
            StationBody.Part sp = id == null ? null : spec.part(id);
            if (sp != null && sp.room()) {
                at.add(p);
                found.add(id);
                roomFound.add(id);
            }
        }
        Rig rig = StationBody.assemble(spec, body.size(), grade, found.subList(0, bolted), roomFound);
        return new Layout(body, touching, room, at, found, bolted, rig);
    }

    /** Which part of the station {@code station} the block is, or null. */
    @Nullable
    public static String part(String station, BlockState s) {
        if (s.isAir()) return null;
        if (s.getBlock() instanceof BraceBlock) return StationBody.BRACE.id();
        // rf765: a part's own block counts at any station that takes that part; the vanilla stand-ins below still count.
        if (s.getBlock() instanceof com.jams.relicforge.block.forge.StationPartBlock pb) {
            StationBody.Spec spec = StationBody.of(station);
            return spec != null && spec.part(pb.part()) != null ? pb.part() : null;
        }
        boolean flowing = !s.getFluidState().isEmpty() && s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && !s.getFluidState().isSource();
        return switch (station) {
            case "forge_anvil" -> s.is(Blocks.POINTED_DRIPSTONE) ? "horn" : s.is(Blocks.IRON_TRAPDOOR) ? "hardy"
                    : s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT) ? "brazier" : s.is(ModBlocks.HAMMER_RACK.get()) ? "hammer_rack"
                    : s.is(Blocks.WATER_CAULDRON) ? "slack_tub" : null;
            case "quench_trough" -> s.is(Blocks.BARREL) ? "oil_cask" : s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE) ? "ice_chest"
                    : s.is(Blocks.CHAIN) ? "hoist" : null;
            case "grindstone_mill" -> s.is(Blocks.GRINDSTONE) ? "wheel" : s.is(BlockTags.WOODEN_PRESSURE_PLATES) ? "treadle"
                    : s.is(Blocks.WATER_CAULDRON) ? "drip_cooler" : flowing ? "water_wheel" : null;
            // The stakes are the three anvils: a whole one is the flat stake, a chipped one the dome, a damaged one the edge.
            case "armourers_stand" -> s.is(Blocks.ANVIL) ? "stake_flat" : s.is(Blocks.CHIPPED_ANVIL) ? "stake_dome"
                    : s.is(Blocks.DAMAGED_ANVIL) ? "stake_edge" : s.is(Blocks.SMITHING_TABLE) ? "rivet_set" : null;
            case "balance_beam" -> s.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE) ? "counterweight"
                    : s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN) ? "lantern" : null;
            case "lathe" -> s.is(Blocks.BARREL) ? "tool_rest" : s.is(Blocks.STONECUTTER) ? "flywheel"
                    : s.is(BlockTags.WOODEN_PRESSURE_PLATES) ? "treadle" : flowing ? "water_wheel" : null;
            case "stitching_frame" -> s.is(BlockTags.WOOL) ? "spool_rack" : s.is(Blocks.LOOM) ? "loom" : null;
            case "fitters_bench" -> s.is(BlockTags.ANVIL) ? "vise" : null;
            case "soul_font" -> s.is(BlockTags.CANDLES) ? "candles" : s.is(Blocks.SOUL_LANTERN) ? "soul_lantern" : null;
            // The relic thread's benches (E8). The angle plate is a daylight detector's dial.
            case "jewellers_bench" -> s.is(Blocks.TINTED_GLASS) ? "loupe" : s.is(Blocks.STONECUTTER) ? "cleaving_block"
                    : s.is(Blocks.IRON_BLOCK) ? "iron_lap" : s.is(BlockTags.WOOL) ? "felt_buff" : s.is(Blocks.DAYLIGHT_DETECTOR) ? "angle_plate" : null;
            case "wire_bench" -> s.is(Blocks.LIGHTNING_ROD) ? "draw_plate" : s.is(Blocks.BLAST_FURNACE) ? "annealing_furnace"
                    : s.is(BlockTags.CAULDRONS) ? "tallow_pot" : s.is(Blocks.TRIPWIRE_HOOK) ? "ratchet" : null;
            case "inlay_bench" -> s.is(Blocks.BOOKSHELF) || s.is(Blocks.CHISELED_BOOKSHELF) ? "bookshelf"
                    : s.is(Blocks.LECTERN) && s.getValue(net.minecraft.world.level.block.LecternBlock.HAS_BOOK) ? "rune_book"
                    : copper(s) ? "copper_tray" : s.is(Blocks.AMETHYST_CLUSTER) ? "amethyst" : null;
            default -> null;
        };
    }

    /** Cut copper, any weathering, waxed or not: the Inlay Bench's copper tray. */
    private static boolean copper(BlockState s) {
        return s.is(Blocks.CUT_COPPER) || s.is(Blocks.EXPOSED_CUT_COPPER) || s.is(Blocks.WEATHERED_CUT_COPPER) || s.is(Blocks.OXIDIZED_CUT_COPPER)
                || s.is(Blocks.WAXED_CUT_COPPER) || s.is(Blocks.WAXED_EXPOSED_CUT_COPPER) || s.is(Blocks.WAXED_WEATHERED_CUT_COPPER)
                || s.is(Blocks.WAXED_OXIDIZED_CUT_COPPER);
    }

    /** The level of the station at {@code pos}, 0 if none or its structure doesn't hold. */
    public static int level(Level level, BlockPos pos) {
        Reading r = read(level, pos);
        return r == null ? 0 : r.level();
    }

    // --- the kiln's chamber ---------------------------------------------------------------------------

    private record Chamber(BlockPos start, int air, int grade, boolean glass, Set<BlockPos> cells, Set<BlockPos> walls,
                           com.jams.relicforge.core.workshop.KilnStone.Mix mix, List<BlockPos> ice) {}

    /**
     * The kiln's hollow: tried behind the Hearth first, then to its sides, above, in front and below (rf775, W5 A: any
     * side). A hollow that runs past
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
        order.add(facing);
        order.add(Direction.DOWN);
        for (Direction d : order) {
            BlockPos start = core.relative(d);
            if (!level.getBlockState(start).isAir()) continue;
            Chamber c = flood(level, core, start);
            if (c != null) return c;
        }
        return null;
    }

    /** Kiln stones: the writ family a wall block belongs to (a slab or stair as its stone). */
    public static com.jams.relicforge.core.rune.works.WritStone family(BlockState s) {
        Block b = s.getBlock();
        if (b instanceof net.minecraft.world.level.block.SlabBlock || b instanceof net.minecraft.world.level.block.StairBlock) {
            Block base = baseOf(b);
            if (base != null) b = base;
        }
        var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(b);
        return com.jams.relicforge.core.rune.works.WritStone.of(key == null ? null : key.toString());
    }

    /** rf775: whether a block in the kiln's wall is one of its fittings, which don't grade it. */
    public static boolean kilnFitting(BlockPos core, BlockPos at, BlockState s) {
        return at.equals(core) || kilnBellows(s) || s.is(ModBlocks.CHIMNEY.get()) || s.is(ModBlocks.KILN_DRAIN.get())
                || s.is(ModBlocks.KILN_TANK.get()) || s.is(ModBlocks.KILN_DUCT.get())
                || s.is(net.minecraftforge.common.Tags.Blocks.GLASS) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES);
    }

    /** rf775 (W7 A): the Kiln Bellows, the kiln's own part (the Bellows Furnace is the Reheating Forge, a station of its own). */
    public static boolean kilnBellows(BlockState s) {
        return s.getBlock() instanceof com.jams.relicforge.block.forge.StationPartBlock pb && pb.part().equals("bellows");
    }

    /** The kiln's part a block is (bellows, chimney, forge shelf, spy glass, brace), or null. */
    @Nullable
    static String kilnPart(BlockState s) {
        if (s.isAir()) return null;
        if (kilnBellows(s)) return "bellows";
        if (s.is(ModBlocks.CHIMNEY.get())) return "chimney";
        if (s.is(ModBlocks.SHELF.get())) return "forge_shelf";
        if (s.is(net.minecraftforge.common.Tags.Blocks.GLASS) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES)) return "spy_glass";
        if (s.getBlock() instanceof BraceBlock) return StationBody.BRACE.id();
        return null;
    }

    /**
     * rf775: a kiln as built: its hollow, its walls, every spot a part may take (in the wall or touching it from outside,
     * nearest the core first; a chimney's stack counts up from the block that touches), and what it reads as.
     */
    public record Kiln(BlockPos start, Set<BlockPos> hollow, Set<BlockPos> walls, List<BlockPos> touching, List<BlockPos> partAt,
                       List<String> parts, int bolted, Rig rig, com.jams.relicforge.core.workshop.KilnStone.Mix mix, List<BlockPos> ice) {}

    @Nullable
    public static Kiln kiln(Level level, BlockPos core) {
        return kiln(level, core, false);
    }

    @Nullable
    public static Kiln kiln(Level level, BlockPos core, boolean fresh) {
        Chamber c = chamber(level, core, level.getBlockState(core));
        if (c == null) return null;
        Set<BlockPos> seen = new HashSet<>(c.cells());
        List<BlockPos> touching = new ArrayList<>();
        for (BlockPos w : c.walls()) {
            if (!w.equals(core) && seen.add(w)) touching.add(w);
        }
        for (BlockPos w : c.walls()) {
            for (Direction d : Direction.values()) {
                BlockPos n = w.relative(d).immutable();
                if (seen.add(n)) touching.add(n);
            }
        }
        touching.sort(java.util.Comparator.<BlockPos>comparingDouble(p -> p.distSqr(core)).thenComparingLong(BlockPos::asLong));
        List<String> found = new ArrayList<>();
        List<BlockPos> at = new ArrayList<>();
        Set<BlockPos> counted = new HashSet<>();
        for (BlockPos p : touching) {
            BlockState s = level.getBlockState(p);
            String id = kilnPart(s);
            if (id == null || !counted.add(p)) continue;
            // Glass only counts set in the wall, where the smith can see in.
            if (id.equals("spy_glass") && !c.walls().contains(p)) continue;
            found.add(id);
            at.add(p);
            if (id.equals("chimney")) {
                BlockPos q = p.above().immutable();
                while (level.getBlockState(q).is(ModBlocks.CHIMNEY.get()) && counted.add(q)) {
                    found.add("chimney");
                    at.add(q);
                    q = q.above().immutable();
                }
            }
        }
        int bolted = found.size();
        // Workshop rooms (K3 A): the kiln's room parts (its Forge Shelves) anywhere in the room its Casting Forge faces.
        Set<BlockPos> blocked = new HashSet<>(c.cells());
        var room = Rooms.of(level, List.of(core.immutable()), blocked, fresh);
        Set<BlockPos> skip = new HashSet<>(seen);
        List<String> roomFound = new ArrayList<>();
        for (BlockPos p : Rooms.roomSpots(level, core, room, skip)) {
            if (!counted.add(p)) continue;
            String id = kilnPart(level.getBlockState(p));
            if ("forge_shelf".equals(id)) {
                found.add(id);
                at.add(p);
                roomFound.add(id);
            }
        }
        StationBody.Spec spec = StationBody.of("relic_forge");
        Rig rig = StationBody.assemble(spec, c.air(), c.grade(), found.subList(0, bolted), roomFound);
        return new Kiln(c.start(), c.cells(), c.walls(), touching, at, found, bolted, rig, c.mix(), c.ice());
    }

    /** rf766: the kiln's hollow, the air its melt fills (empty for no kiln at {@code core}). */
    public static List<BlockPos> hollow(Level level, BlockPos core) {
        Chamber c = chamber(level, core, level.getBlockState(core));
        return c == null ? List.of() : new ArrayList<>(c.cells());
    }

    /** rf772 (L4 A): how many kilns may be joined to one by Kiln Ducts. */
    public static final int MAX_ATTACHED = 3;
    /** How many Kiln Ducts one kiln's runs may hold in all. */
    public static final int MAX_RUN = 48;

    /**
     * rf772 (liquids step 4, L4 A): the hollows joined to the kiln at {@code core} by Kiln Ducts in its wall: for each duct,
     * the closed hollow on its far side (not the kiln's own), at most {@link #MAX_ATTACHED}. Since the look pass a duct in
     * the wall may lead a run of ducts away (round corners, through other walls) to a hollow further off.
     */
    public static List<Set<BlockPos>> attached(Level level, BlockPos core) {
        Chamber main = chamber(level, core, level.getBlockState(core));
        if (main == null) return List.of();
        List<BlockPos> ducts = new ArrayList<>();
        Set<BlockPos> seenDucts = new HashSet<>();
        for (BlockPos c : main.cells()) {
            for (Direction d : Direction.values()) {
                BlockPos n = c.relative(d);
                if (level.getBlockState(n).is(ModBlocks.KILN_DUCT.get()) && seenDucts.add(n.immutable())) ducts.add(n.immutable());
            }
        }
        // Workshop look pass: ducts join into runs (KilnDuctBlock); follow each run out from the wall to its far end.
        for (int i = 0; i < ducts.size() && ducts.size() < MAX_RUN; i++) {
            for (Direction d : Direction.values()) {
                BlockPos n = ducts.get(i).relative(d);
                if (level.getBlockState(n).is(ModBlocks.KILN_DUCT.get()) && seenDucts.add(n.immutable())) ducts.add(n.immutable());
            }
        }
        ducts.sort((a, b) -> Long.compare(a.asLong(), b.asLong()));
        List<Set<BlockPos>> out = new ArrayList<>();
        for (BlockPos duct : ducts) {
            for (Direction d : Direction.values()) {
                if (out.size() >= MAX_ATTACHED) return out;
                BlockPos n = duct.relative(d);
                if (!level.getBlockState(n).isAir() || main.cells().contains(n)) continue;
                boolean known = false;
                for (Set<BlockPos> o : out) known |= o.contains(n);
                if (known) continue;
                Chamber c = flood(level, duct, n);
                if (c != null && java.util.Collections.disjoint(c.cells(), main.cells())) out.add(c.cells());
            }
        }
        return out;
    }

    @Nullable
    private static Chamber flood(Level level, BlockPos core, BlockPos start) {
        Set<BlockPos> air = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        air.add(start);
        int walls = 0, graded1 = 0, graded3 = 0, graded5 = 0;
        boolean glass = false;
        // Kiln stones (K5 A): the walls' stone families; ice in the walls (K8 A) melts when the kiln fires.
        java.util.Map<com.jams.relicforge.core.rune.works.WritStone, Integer> families = new java.util.EnumMap<>(com.jams.relicforge.core.rune.works.WritStone.class);
        List<BlockPos> ice = new ArrayList<>();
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
                // The Hearth itself and the kiln's fittings (bellows, chimney, drains, tanks, ducts, a spy glass) don't grade it.
                if (kilnFitting(core, n, s)) {
                    glass |= s.is(net.minecraftforge.common.Tags.Blocks.GLASS) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES);
                    continue;
                }
                walls++;
                if (s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE)) ice.add(n.immutable());
                families.merge(family(s), 1, Integer::sum);
                int g = grade(s);
                if (g >= 1) graded1++;
                if (g >= 3) graded3++;
                if (g >= 5) graded5++;
            }
        }
        if (walls == 0) return null;
        int grade = graded5 * 4 >= walls * 3 ? 5 : graded3 * 4 >= walls * 3 ? 3 : graded1 * 4 >= walls * 3 ? 1 : 0;
        return new Chamber(start.immutable(), air.size(), grade, glass, air, seenWalls,
                com.jams.relicforge.core.workshop.KilnStone.mix(families, walls), ice);
    }
}
