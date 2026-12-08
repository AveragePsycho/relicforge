package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * The Archivist's own blocks, ring one's body inside it (blight/archivist-inside-design.md), in the look the sky paints
 * it ({@code WitnessMesh}): pale tissue, gold plate, the Blight's lit blue on what it holds and the body's warm gold once
 * cleansed; and ring two's, the Stacks (vellum, walnut, books, specimens, gallery rails, the index stone, the copying
 * desk); and ring three's, the Scriptorium (quill shafts, steel nibs, sealing wax). They're a boss arena: unbreakable (bedrock's hardness, no explosion moves them), drop nothing, can't be
 * pushed, and have no items (as the dark between's blocks). Textures, models and blockstates come from
 * tools/gen_inside_blocks.py. {@link InsideChunkGenerator#state} says which block each fill is.
 */
public final class InsideBlocks {
    private InsideBlocks() {}

    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, 2);
    /** Ring two's books and specimens: which of four. */
    public static final IntegerProperty SHUFFLE = IntegerProperty.create("variant", 0, 3);
    /** Ring two's books and boards on a falling stack: books working loose, a board cracked and sagging (toward FACING). */
    public static final BooleanProperty LOOSE = BooleanProperty.create("loose");
    /** ... and torn out once it has fallen (Looks.torn): 0 not; books 1 a bare hollow; a board 1 gone to a lip, 2 / 3 its
     *  broken end on the left / right, 4 a gap's lintel stub. */
    public static final IntegerProperty TORN = IntegerProperty.create("torn", 0, 4);
    /** Gold-lit (the body's) rather than the Blight's blue. */
    public static final BooleanProperty CLEANSED = BooleanProperty.create("cleansed");
    public static final IntegerProperty BLADE = IntegerProperty.create("blade", 0, 1);
    public static final BooleanProperty GLINT = BooleanProperty.create("glint");
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, 3);
    public static final BooleanProperty SEAM = BooleanProperty.create("seam");
    public static final BooleanProperty RAIL = BooleanProperty.create("rail");
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    // ---- the blocks redo (Region 6, B2-B7): see core.archivist.inside.Looks for how the generator picks these ----
    /** A plate's place in its 3x3 armour panel (row * 3 + column), picked from where it stands. */
    public static final IntegerProperty PANEL = IntegerProperty.create("panel", 0, 8);
    /** The Blight's hold on a vein or the crust: 0 held, 1 sinking, 2 won back. */
    public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 2);
    /** A rib: 0 a plain fluted column, 1 a pilaster's shaft standing proud toward {@link #FACING}, 2 its capital, 3 its
     *  plinth; the index stone: 0 a plain block, 1 the lectern's pedestal, 2 its head. */
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 3);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** A tendon band's clamp at a panel seam. */
    public static final BooleanProperty CLAMP = BooleanProperty.create("clamp");
    /** A battery crystal's (or an inkwell's) top layer. */
    public static final BooleanProperty TIP = BooleanProperty.create("tip");
    /** Which ring's dress a shared feature wears: 1 the body's, 2 the Stacks', 3 the Scriptorium's. */
    public static final IntegerProperty RING = IntegerProperty.create("ring", 1, 3);
    /** Vellum as ring three's page (rather than ring two's ruled vellum). */
    public static final BooleanProperty PAGE = BooleanProperty.create("page");
    /** Ink as writing (0), a faded margin rule on vellum (1) or on a page (2), or a gutter's stitched seam (3). */
    public static final IntegerProperty LOOK = IntegerProperty.create("look", 0, 3);
    /** A wax seal's piece round its middle, 1..9; 0 plain wax. */
    public static final IntegerProperty PIECE = IntegerProperty.create("piece", 0, 9);
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH, EAST = BlockStateProperties.EAST,
            SOUTH = BlockStateProperties.SOUTH, WEST = BlockStateProperties.WEST;

    private static BlockBehaviour.Properties body(MapColor colour, SoundType sound, ToIntFunction<BlockState> light) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(-1f, 3_600_000f).sound(sound).lightLevel(light)
                .pushReaction(PushReaction.BLOCK).noLootTable().isValidSpawn((s, l, p, e) -> false);
    }

    private static BlockBehaviour.Properties body(MapColor colour, SoundType sound) {
        return body(colour, sound, s -> 0);
    }

    /** See-through (a lens, a battery's crystal, hard light): lets light and sight through, never suffocates. */
    private static BlockBehaviour.Properties clear(BlockBehaviour.Properties p) {
        return p.noOcclusion().isViewBlocking((s, l, pos) -> false).isSuffocating((s, l, pos) -> false)
                .isRedstoneConductor((s, l, pos) -> false);
    }

    private static <B extends Block> RegistryObject<B> reg(String name, Supplier<B> block) {
        return ModBlocks.BLOCKS.register(name, block);
    }

    private static RegistryObject<Block> plain(String name, BlockBehaviour.Properties p) {
        return reg(name, () -> new Block(p));
    }

    // ---- tissue, veins, crust ---------------------------------------------------------------------------------------
    public static final RegistryObject<Block> TISSUE = reg("archivist_tissue",
            () -> new Stated(body(MapColor.SAND, SoundType.MUD), VARIANT));
    public static final RegistryObject<Block> TISSUE_DEEP = plain("archivist_tissue_deep", body(MapColor.DIRT, SoundType.PACKED_MUD));
    /** Tissue the Blight's crust is creeping over (the crust's edge). */
    public static final RegistryObject<Block> CRUST_EDGE = reg("archivist_crust_edge",
            () -> new Stated(body(MapColor.COLOR_BLACK, SoundType.MUD, s -> s.getValue(STAGE) == 2 ? 0 : 3), STAGE));
    /** The Blight's crust on what it holds: chitin plates with lit cracks; cracking open, then gone to a scar once won. */
    public static final RegistryObject<Block> CRUST = reg("archivist_crust",
            () -> new Stated(body(MapColor.COLOR_BLACK, SoundType.BASALT, s -> new int[] {3, 4, 0}[s.getValue(STAGE)]), STAGE));
    /** A band in a wall: the tendon between the armour panels' courses, the Blight's threads lit in it (gold once won). */
    public static final RegistryObject<Block> VEIN = reg("archivist_vein",
            () -> new Stated(body(MapColor.COLOR_LIGHT_BLUE, SoundType.FROGLIGHT, s -> s.getValue(CLEANSED) ? 5 : 4), CLEANSED, CLAMP, NORTH, EAST, SOUTH, WEST));
    /** How a floor vein's tube meets the vein beside it on a side, as redstone dust does (Looks.veinLink). */
    public enum VeinSide implements net.minecraft.util.StringRepresentable {
        /** Not at all. */
        NONE("none"),
        /** Flat, at the same height. */
        SIDE("side"),
        /** That vein lies higher: this one climbs its block's face to meet it. */
        UP("up"),
        /** That vein lies lower: this one's tube wraps over the edge onto the climb coming up. */
        DOWN("down");

        private final String name;

        VeinSide(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final EnumProperty<VeinSide> TUBE_NORTH = EnumProperty.create("north", VeinSide.class),
            TUBE_EAST = EnumProperty.create("east", VeinSide.class), TUBE_SOUTH = EnumProperty.create("south", VeinSide.class),
            TUBE_WEST = EnumProperty.create("west", VeinSide.class);
    /** The tube's sides in Looks' order: north, east, south, west. */
    public static final java.util.List<EnumProperty<VeinSide>> TUBE_SIDES = java.util.List.of(TUBE_NORTH, TUBE_EAST, TUBE_SOUTH, TUBE_WEST);

    /** A vein on the floor: a raised tube joined to the veins beside it (up and down steps), sinking flush and gold once won back. */
    public static final RegistryObject<Block> VEIN_TUBE = reg("archivist_vein_tube",
            () -> new Stated(body(MapColor.COLOR_LIGHT_BLUE, SoundType.FROGLIGHT, s -> s.getValue(STAGE) == 2 ? 5 : 4), STAGE, TUBE_NORTH, TUBE_EAST, TUBE_SOUTH, TUBE_WEST));
    /** A floor vein running up a step's face (two or more high) in the air over the lower vein: on the faces NORTH..WEST. */
    public static final RegistryObject<Block> VEIN_WALL = reg("archivist_vein_wall",
            () -> new VeinWall(body(MapColor.COLOR_LIGHT_BLUE, SoundType.FROGLIGHT, s -> s.getValue(STAGE) == 2 ? 5 : 4)
                    .noCollission().noOcclusion(), STAGE, NORTH, EAST, SOUTH, WEST));

    // ---- plate -------------------------------------------------------------------------------------------------------
    public static final RegistryObject<Block> PLATE = reg("archivist_plate", () -> new Stated(body(MapColor.GOLD, SoundType.METAL), PANEL));
    public static final RegistryObject<Block> PLATE_RIB = reg("archivist_plate_rib", () -> new Stated(body(MapColor.GOLD, SoundType.METAL), FACING, PART));
    public static final RegistryObject<Block> PLATE_CAP = plain("archivist_plate_cap", body(MapColor.COLOR_BROWN, SoundType.METAL));
    public static final RegistryObject<Block> LAMP = plain("archivist_lamp", body(MapColor.GOLD, SoundType.FROGLIGHT, s -> 15));

    // ---- iris doors --------------------------------------------------------------------------------------------------
    public static final RegistryObject<Block> IRIS_BLADE = reg("archivist_iris_blade",
            () -> new Stated(body(MapColor.GOLD, SoundType.METAL), BLADE));
    /** The Blight's seam: a column, its lit face at the ends of its axis (x in a door, y in a socket's floor). */
    public static final RegistryObject<Block> IRIS_SEAM = reg("archivist_iris_seam",
            () -> new Stated(body(MapColor.COLOR_BLACK, SoundType.SCULK, s -> s.getValue(CLEANSED) ? 12 : 9), AXIS, CLEANSED));
    public static final RegistryObject<Block> IRIS_RIM = reg("archivist_iris_rim",
            () -> new Stated(body(MapColor.GOLD, SoundType.METAL, s -> s.getValue(OPEN) ? 13 : 7), OPEN));

    // ---- great eyes --------------------------------------------------------------------------------------------------
    public static final RegistryObject<Block> SOCKET_RIM = plain("archivist_socket_rim", body(MapColor.GOLD, SoundType.METAL));
    public static final RegistryObject<Block> SOCKET_LID = plain("archivist_socket_lid", body(MapColor.COLOR_BLACK, SoundType.SCULK));
    public static final RegistryObject<Block> LENS = reg("archivist_lens",
            () -> new Clear(clear(body(MapColor.SNOW, SoundType.GLASS))));
    public static final RegistryObject<Block> LENS_RIM = plain("archivist_lens_rim", body(MapColor.GOLD, SoundType.FROGLIGHT, s -> 12));
    public static final RegistryObject<Block> EYE_IRIS = reg("archivist_eye_iris",
            () -> new Stated(body(MapColor.COLOR_ORANGE, SoundType.SLIME_BLOCK, s -> s.getValue(GLINT) ? 10 : 2), GLINT));
    public static final RegistryObject<Block> EYE_PUPIL = plain("archivist_eye_pupil", body(MapColor.COLOR_BLACK, SoundType.SLIME_BLOCK));

    // ---- batteries ---------------------------------------------------------------------------------------------------
    public static final RegistryObject<Block> BATTERY_SHELL = reg("archivist_battery_shell",
            () -> new ClearStated(clear(body(MapColor.COLOR_YELLOW, SoundType.AMETHYST, s -> new int[] {0, 3, 7, 13}[s.getValue(CHARGE)])), CHARGE, RING, TIP));
    public static final RegistryObject<Block> BATTERY_CORE = reg("archivist_battery_core",
            () -> new Stated(body(MapColor.COLOR_YELLOW, SoundType.AMETHYST, s -> new int[] {0, 6, 11, 15}[s.getValue(CHARGE)]), CHARGE));

    // ---- spawners (marrow) -------------------------------------------------------------------------------------------
    public static final RegistryObject<Block> MARROW = reg("archivist_marrow",
            () -> new Stated(clear(body(MapColor.COLOR_BLACK, SoundType.BONE_BLOCK, s -> 6)), CLEANSED, RING));
    public static final RegistryObject<Block> MARROW_CORE = reg("archivist_marrow_core",
            () -> new Stated(clear(body(MapColor.COLOR_LIGHT_BLUE, SoundType.SCULK_CATALYST, s -> 13)), CLEANSED, RING));

    // ---- Font wells, put-back pads -----------------------------------------------------------------------------------
    public static final RegistryObject<Block> WELL_RIM = plain("archivist_well_rim", body(MapColor.QUARTZ, SoundType.BONE_BLOCK));
    public static final RegistryObject<Block> WELL_BED = plain("archivist_well_bed", body(MapColor.SNOW, SoundType.CALCITE));
    public static final RegistryObject<Block> PAD = plain("archivist_pad", body(MapColor.COLOR_BROWN, SoundType.METAL));
    public static final RegistryObject<Block> PAD_RING = reg("archivist_pad_ring",
            () -> new Stated(body(MapColor.GOLD, SoundType.METAL, s -> s.getValue(LIT) ? 12 : 0), LIT));
    public static final RegistryObject<Block> PAD_CORE = reg("archivist_pad_core",
            () -> new Stated(body(MapColor.GOLD, SoundType.METAL, s -> s.getValue(LIT) ? 15 : 0), LIT));

    // ---- rifts and their light bridges -------------------------------------------------------------------------------
    /** A rift's plate lip; with {@link #SEAM} the Blight's lit seam along its top (gold-lit once cleansed). */
    public static final RegistryObject<Block> RIFT_LIP = reg("archivist_rift_lip",
            () -> new Stated(body(MapColor.GOLD, SoundType.METAL, s -> s.getValue(SEAM) ? (s.getValue(CLEANSED) ? 12 : 9) : 0), SEAM, CLEANSED));
    /** Hard light over a rift while its battery is lit: walkable, see-through, full-bright; rails along its edges. */
    public static final RegistryObject<Block> LIGHT_BRIDGE = reg("archivist_light_bridge",
            () -> new ClearStated(clear(body(MapColor.COLOR_YELLOW, SoundType.AMETHYST, s -> s.getValue(RAIL) ? 15 : 13))
                    .emissiveRendering((s, l, p) -> true), RAIL));

    // ---- ring two, the Stacks ----------------------------------------------------------------------------------------
    /** The floor's ruled vellum, and the ink of its writing. */
    public static final RegistryObject<Block> VELLUM = reg("archivist_vellum", () -> new Stated(body(MapColor.SAND, SoundType.WOOL), PAGE));
    public static final RegistryObject<Block> INK = reg("archivist_ink", () -> new Stated(body(MapColor.COLOR_BLACK, SoundType.WOOL), LOOK));
    /** Walnut shelf boards; the books on them (four shuffles of spines) and specimens in their jars (four kinds). A falling
     *  stack's boards and books can be LOOSE (cracked and sagging, working loose toward FACING, the way). */
    public static final RegistryObject<Block> SHELF = reg("archivist_shelf",
            () -> new Shelved(body(MapColor.COLOR_BROWN, SoundType.WOOD), LOOSE, FACING, TORN));
    public static final RegistryObject<Block> BOOKS = reg("archivist_books",
            () -> new Shelved(body(MapColor.COLOR_RED, SoundType.CHISELED_BOOKSHELF), SHUFFLE, LOOSE, FACING, TORN));
    public static final RegistryObject<Block> SPECIMEN = reg("archivist_specimen",
            () -> new Stated(body(MapColor.COLOR_CYAN, SoundType.GLASS, s -> 3), SHUFFLE));
    /** A gallery rail along the hall: gilt-capped walnut, its gilt bright once cleansed; nobody steps or jumps over it. */
    public static final RegistryObject<Block> RAIL_BLOCK = reg("archivist_rail",
            () -> new Rail(clear(body(MapColor.COLOR_BROWN, SoundType.WOOD, s -> s.getValue(CLEANSED) ? 4 : 0)), CLEANSED));
    /** The index stone hidden in an aisle: its glyph lit magenta once found. */
    public static final RegistryObject<Block> INDEX = reg("archivist_index",
            () -> new Stated(body(MapColor.QUARTZ, SoundType.STONE, s -> s.getValue(LIT) ? 10 : 0), LIT, PART));
    /** A copying desk's top: a sheet of vellum on walnut, written on. */
    public static final RegistryObject<Block> DESK = plain("archivist_desk", body(MapColor.COLOR_BROWN, SoundType.WOOD));

    // ---- ring three, the Scriptorium ---------------------------------------------------------------------------------
    /** A quill's shaft, its hollow calamus at the ends of its axis: the gaps' bridges and the racks' standing quills. */
    public static final RegistryObject<Block> QUILL = reg("archivist_quill",
            () -> new Stated(body(MapColor.SAND, SoundType.BONE_BLOCK), AXIS));
    /** A quill's steel nib on its inkwell, its slit lit with the Font it writes. */
    public static final RegistryObject<Block> NIB = plain("archivist_nib", body(MapColor.COLOR_GRAY, SoundType.METAL, s -> 6).noOcclusion());   // nib-shaped
    /** Red sealing wax pressed with the Archivist's mark; poured, the seal stands raised and its mark lights gold. */
    public static final RegistryObject<Block> WAX = reg("archivist_wax", () -> new Stated(body(MapColor.COLOR_RED, SoundType.CANDLE), PIECE));
    public static final RegistryObject<Block> WAX_LIT = reg("archivist_wax_lit", () -> new Stated(body(MapColor.COLOR_RED, SoundType.CANDLE, s -> 11), PIECE));
    /** The pages' hanging chain: quill shafts in brass ferrules, thread loops between. */
    public static final RegistryObject<Block> PAGE_CHAIN = reg("archivist_page_chain",
            () -> new Thin(clear(body(MapColor.SAND, SoundType.CHAIN)), Block.box(6.5, 0, 6.5, 9.5, 16, 9.5)));
    /** A folding leaf half up as a ramp: a page laid at 45 degrees with a folded edge, walked like stairs. */
    public static final RegistryObject<Block> LEAF_RAMP = reg("archivist_leaf_ramp",
            () -> new Step(() -> VELLUM.get().defaultBlockState(), clear(body(MapColor.SAND, SoundType.WOOL))));

    // ---- ring three's seeded ground (G3A) -----------------------------------------------------------------------------
    /** Ink risen deep in a page's gutter on its tide: nothing to stand on; the server slows and bites whoever wades in. */
    public static final RegistryObject<Block> INK_FLOOD = reg("archivist_ink_flood",
            () -> new InkFlood(clear(body(MapColor.COLOR_BLACK, SoundType.HONEY_BLOCK)).noCollission()));
    // ---- ring one's obstacles (the flesh ring, seeded G3A; canal: tools/gen_flesh_blocks.py, cyst: gen_inside_blocks_v2.py) ----
    /** A vein canal's bed running against the ring (holds you back), rather than with it. */
    public static final BooleanProperty BACK = BooleanProperty.create("back");
    /** A cyst's look (core.archivist.inside.Looks.cystBlister): 0 plain skin under its patch's top, 1 a dome with a lit
     *  yolk eye, 2 a low dark blister at the patch's edge. */
    public static final IntegerProperty BLISTER = IntegerProperty.create("blister", 0, 2);
    /** A cyst on the floor, its yolk glowing on the beat; {@link #OPEN}: burst, its husk. */
    public static final RegistryObject<Block> CYST = reg("archivist_cyst",
            () -> new Cyst(body(MapColor.COLOR_YELLOW, SoundType.SLIME_BLOCK, s -> s.getValue(OPEN) ? 0 : 5), OPEN, BLISTER));
    /** A vein canal's bed, the Blight's light streaming along it the way its current runs (blue with the ring, violet against). */
    public static final RegistryObject<Block> CANAL = reg("archivist_canal",
            () -> new Stated(body(MapColor.COLOR_LIGHT_BLUE, SoundType.FROGLIGHT, s -> 8), BACK));

    // ---- ring two's ways between floors (they replace dark oak stairs and plain ladders) ------------------------------
    /** A walnut step of a spiral stair, brass-nosed and open-risered, walked as a stair (the tall half toward FACING). */
    public static final RegistryObject<Block> SPIRAL_STEP = reg("archivist_spiral_step",
            () -> new Step(() -> SHELF.get().defaultBlockState(), clear(body(MapColor.COLOR_BROWN, SoundType.WOOD))));
    /** A brass rolling ladder with walnut rungs on a shelf's face: climbed as a ladder. */
    public static final RegistryObject<Block> ROLLING_LADDER = reg("archivist_rolling_ladder",
            () -> new RollingLadder(clear(body(MapColor.GOLD, SoundType.LADDER))));

    /** Loads this class so the shared block register hears of everything above. */
    static void init() {}

    // ---- the block types ---------------------------------------------------------------------------------------------

    /**
     * A body block with the given state properties (booleans default false, an axis y, numbers their least). The properties travel in a
     * thread-local because {@link Block}'s constructor builds the state definition before a subclass's fields are set.
     */
    public static class Stated extends Block {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
        private static final ThreadLocal<net.minecraft.world.level.block.state.properties.Property<?>[]> PENDING = new ThreadLocal<>();

        public Stated(BlockBehaviour.Properties p, net.minecraft.world.level.block.state.properties.Property<?>... props) {
            super(pending(p, props));
            PENDING.remove();
            BlockState s = stateDefinition.any();
            for (var prop : props) if (prop instanceof BooleanProperty bool) s = s.setValue(bool, false);
            if (s.hasProperty(AXIS)) s = s.setValue(AXIS, Direction.Axis.Y);
            registerDefaultState(s);
        }

        private static BlockBehaviour.Properties pending(BlockBehaviour.Properties p, net.minecraft.world.level.block.state.properties.Property<?>[] props) {
            PENDING.set(props);
            return p;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            net.minecraft.world.level.block.state.properties.Property<?>[] props = PENDING.get();
            if (props != null && props.length > 0) b.add(props);
        }
    }

    /** A vein up a step's face: nothing to bump into, its outline the thin tubes on the faces it lies on. */
    public static class VeinWall extends Stated {
        private static final VoxelShape[] FACE = {Block.box(5, 0, 0, 11, 16, 4), Block.box(12, 0, 5, 16, 16, 11),
                Block.box(5, 0, 12, 11, 16, 16), Block.box(0, 0, 5, 4, 16, 11)};
        private static final BooleanProperty[] SIDES = {NORTH, EAST, SOUTH, WEST};

        public VeinWall(BlockBehaviour.Properties p, net.minecraft.world.level.block.state.properties.Property<?>... props) {
            super(p, props);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            VoxelShape s = net.minecraft.world.phys.shapes.Shapes.empty();
            for (int i = 0; i < 4; i++) if (state.getValue(SIDES[i])) s = net.minecraft.world.phys.shapes.Shapes.or(s, FACE[i]);
            return s.isEmpty() ? FACE[0] : s;
        }
    }

    /**
     * A cyst: it stops you as a full block whatever it shows (a dome, a low blister or its husk), but its outline (and
     * so what it hides of the blocks round it) follows the blister, so the skin round a dome's foot still draws. Its
     * edge blisters now and then let a spore mote drift off (client only, InsideVfx).
     */
    public static class Cyst extends Stated {
        private static final VoxelShape DOME = Block.box(1, 0, 1, 15, 15, 15);
        private static final VoxelShape LOW = Block.box(1, 0, 1, 15, 5, 15);

        public Cyst(BlockBehaviour.Properties p, net.minecraft.world.level.block.state.properties.Property<?>... props) {
            super(p, props);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            if (state.getValue(OPEN)) return net.minecraft.world.phys.shapes.Shapes.block();
            return switch (state.getValue(BLISTER)) {
                case 1 -> DOME;
                case 2 -> LOW;
                default -> net.minecraft.world.phys.shapes.Shapes.block();
            };
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return net.minecraft.world.phys.shapes.Shapes.block();
        }

        @Override
        public void animateTick(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
            if (state.getValue(OPEN) || state.getValue(BLISTER) != 2 || random.nextInt(5) != 0) return;
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.jams.relicforge.client.archivist.inside.InsideVfx.cystSpore(level, pos, random));
        }
    }

    /**
     * Ring two's boards and books: a full block always (to stand against and to break), but torn out (TORN, a fallen
     * stack's shelf) it hides nothing of the blocks round it, so its hollow opens onto the shelf either side, the floor
     * under it and the boards over it.
     */
    public static class Shelved extends Stated {
        public Shelved(BlockBehaviour.Properties p, net.minecraft.world.level.block.state.properties.Property<?>... props) {
            super(p, props);
        }

        @Override
        public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
            return state.getValue(TORN) != 0 ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getOcclusionShape(state, level, pos);
        }
    }

    /** See-through, sharing light and hiding its own inner faces, like glass. */
    public static class Clear extends Block {
        public Clear(BlockBehaviour.Properties p) {
            super(p);
        }

        @Override
        public boolean skipRendering(BlockState state, BlockState next, Direction side) {
            return next.is(this) || super.skipRendering(state, next, side);
        }

        @Override
        public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
            return true;
        }

        @Override
        public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
            return 1f;
        }
    }

    /**
     * A gallery rail, always laid along the hall (x): drawn as a balustrade down the block's middle, but it stops you
     * as a fence does, a block and a half high, so nobody walks or jumps off a gallery over it.
     */
    public static class Rail extends Stated {
        private static final VoxelShape OUTLINE = Block.box(0, 0, 5, 16, 16, 11);
        private static final VoxelShape COLLISION = Block.box(0, 0, 4, 16, 24, 12);

        public Rail(BlockBehaviour.Properties p, net.minecraft.world.level.block.state.properties.Property<?>... props) {
            super(p, props);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return OUTLINE;
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return COLLISION;
        }

        @Override
        public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
            return true;
        }
    }

    /**
     * Deep ink: no collision, you wade down into it (the server slows and bites whoever stands in it; it never holds
     * you as a web does, so you can always jump back out of the gutter).
     */
    public static class InkFlood extends Clear {
        public InkFlood(BlockBehaviour.Properties p) {
            super(p);
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return net.minecraft.world.phys.shapes.Shapes.empty();
        }
    }

    /** {@link Clear} with state properties. */
    public static class ClearStated extends Stated {
        public ClearStated(BlockBehaviour.Properties p, net.minecraft.world.level.block.state.properties.Property<?>... props) {
            super(p, props);
        }

        @Override
        public boolean skipRendering(BlockState state, BlockState next, Direction side) {
            return next.is(this) || super.skipRendering(state, next, side);
        }

        @Override
        public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
            return true;
        }

        @Override
        public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
            return 1f;
        }
    }

    /**
     * A step (a spiral stair's, a folding leaf's ramp): collides and is walked as a vanilla stair facing {@code FACING}
     * (the tall half toward it), but keeps the straight shape the generator gave it, never turning to an inner or outer
     * corner against the steps round it.
     */
    public static class Step extends net.minecraft.world.level.block.StairBlock {
        public Step(Supplier<BlockState> base, BlockBehaviour.Properties p) {
            super(base, p);
        }

        @Override
        public BlockState updateShape(BlockState state, Direction dir, BlockState next, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos nextPos) {
            return state;
        }
    }

    /** A ladder that's always climbable and never falls off what it leans on. */
    public static class RollingLadder extends net.minecraft.world.level.block.LadderBlock {
        public RollingLadder(BlockBehaviour.Properties p) {
            super(p);
        }

        @Override
        public boolean canSurvive(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos) {
            return true;
        }

        @Override
        public BlockState updateShape(BlockState state, Direction dir, BlockState next, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos nextPos) {
            return state;
        }

        @Override
        public boolean isLadder(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos, net.minecraft.world.entity.LivingEntity entity) {
            return true;
        }
    }

    /** A thin see-through block (the page chain): its own small outline and collision. */
    public static class Thin extends Block {
        private final VoxelShape shape;

        public Thin(BlockBehaviour.Properties p, VoxelShape shape) {
            super(p);
            this.shape = shape;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return shape;
        }

        @Override
        public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
            return true;
        }
    }
}
