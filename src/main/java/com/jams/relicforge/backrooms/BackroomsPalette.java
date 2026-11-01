package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.concurrent.ConcurrentHashMap;

/** Turns the layout's {@link Tile} codes into block states (cached per code). */
public final class BackroomsPalette {
    private BackroomsPalette() {}

    private static final ConcurrentHashMap<Integer, BlockState> CACHE = new ConcurrentHashMap<>();

    public static BlockState state(int code) {
        BlockState s = CACHE.get(code);
        if (s == null) {
            s = Tile.isSunk(code) ? sunk(state(Tile.dry(code))) : build(code);
            CACHE.put(code, s);
        }
        return s;
    }

    /**
     * Abyss step 2: a block under water ({@link Tile#SUNK}): waterlogged if it can be; water instead if it can't and has
     * nothing to bump into (a lamp, a painting), so there's no dry pocket to swim into and breathe; as it is otherwise.
     */
    private static BlockState sunk(BlockState s) {
        if (s.isAir()) return Blocks.WATER.defaultBlockState();
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED))
            return s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
        if (s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).isEmpty())
            return Blocks.WATER.defaultBlockState();
        return s;
    }

    static Direction direction(int d) {
        return switch (d) {
            case Tile.N -> Direction.NORTH;
            case Tile.E -> Direction.EAST;
            case Tile.S -> Direction.SOUTH;
            case Tile.W -> Direction.WEST;
            case Tile.UP -> Direction.UP;
            default -> Direction.DOWN;
        };
    }

    private static BlockState variant(BlockState s, int v) {
        return s.setValue(BackroomsVariantBlock.VARIANT, Math.min(9, v));
    }

    /** A lamp in a {@link Tile#LAMP_ON lamp state}. */
    /** A furnishing: its facing and piece ({@link Tile#piece}). */
    /** A MALL_WALL tile's block variant: plain, stained, a mullion; a fascia is 4 + its colour; skirting 8, cladding 2, ceiling 9. */
    public static int mallWall(int v) {
        if (v >= Tile.MALL_SKIRTING) return v == Tile.MALL_SKIRTING ? 8 : v == Tile.MALL_CLADDING ? 2 : 9;
        return (v & 3) == 2 ? 4 + ((v >> 2) & 3) : v & 3;
    }

    private static BlockState piece(BlockState s, int v) {
        return s.setValue(BackroomsFurnitureBlock.FACING, direction(v & 3)).setValue(BackroomsFurnitureBlock.VARIANT, Math.min(9, (v >> 2) & 15));
    }

    private static BlockState lamp(BlockState s, Direction facing, int state) {
        return s.setValue(FluorescentPanelBlock.FACING, facing).setValue(FluorescentPanelBlock.LIT, state != Tile.LAMP_DEAD)
                .setValue(FluorescentPanelBlock.FLICKERS, state == Tile.LAMP_FLICKER);
    }

    /** A door: the office door, or the deeper levels' own (by its style); a way out, a way on, or locked. */
    private static BlockState door(int code, int v) {
        int style = Tile.doorStyle(code);
        BlockState s = switch (style) {
            case Tile.STYLE_STAIRWELL -> ModBlocks.STAIRWELL_DOOR.get().defaultBlockState();
            case Tile.STYLE_BOILER -> ModBlocks.BOILER_DOOR.get().defaultBlockState();
            case Tile.STYLE_POOL -> ModBlocks.POOL_DOOR.get().defaultBlockState();
            case Tile.STYLE_HOTEL -> ModBlocks.HOTEL_DOOR.get().defaultBlockState();
            case Tile.STYLE_ELEVATOR -> ModBlocks.ELEVATOR_DOOR.get().defaultBlockState();
            case Tile.STYLE_SCHOOL -> ModBlocks.SCHOOL_DOOR.get().defaultBlockState();
            case Tile.STYLE_LIBRARY -> ModBlocks.LIBRARY_DOOR.get().defaultBlockState();
            default -> ModBlocks.OFFICE_DOOR.get().defaultBlockState()
                    .setValue(OfficeDoorBlock.PATTERN, Math.min(2, (v >> 3) & 3))
                    .setValue(OfficeDoorBlock.FLIPPED, (v & 32) != 0);
        };
        return s.setValue(OfficeDoorBlock.HALF, Tile.kind(code) == Tile.DOOR_UPPER ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER)
                .setValue(OfficeDoorBlock.FACING, direction(v & 3))
                .setValue(OfficeDoorBlock.EXIT, (v & 4) != 0)
                .setValue(OfficeDoorBlock.PASSAGE, Tile.passage(code));
    }

    private static BlockState build(int code) {
        int v = Tile.variant(code);
        return switch (Tile.kind(code)) {
            case Tile.AIR -> Blocks.AIR.defaultBlockState();
            case Tile.CARPET -> ModBlocks.BACKROOMS_CARPET.get().defaultBlockState().setValue(BackroomsCarpetBlock.DAMP, Math.min(2, v));
            case Tile.CEILING -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState()
                    .setValue(CeilingTileBlock.TILE, CeilingTileBlock.Kind.values()[Math.min(3, v)]);
            case Tile.FILLER -> switch (v) {
                case 1 -> Blocks.BLACK_CONCRETE.defaultBlockState();
                case 2 -> Blocks.GRASS_BLOCK.defaultBlockState();
                case 3 -> Blocks.OAK_LOG.defaultBlockState();
                case 4 -> Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
                case 5 -> Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState();
                case 6 -> Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState();
                case 7 -> Blocks.WAXED_COPPER_BLOCK.defaultBlockState();
                case 8 -> Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
                default -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
            };
            case Tile.WATER -> Blocks.WATER.defaultBlockState();
            case Tile.PARTITION -> ModBlocks.CUBICLE_PARTITION.get().defaultBlockState()
                    .setValue(CubiclePartitionBlock.NORTH, (v & 1) != 0).setValue(CubiclePartitionBlock.EAST, (v & 2) != 0)
                    .setValue(CubiclePartitionBlock.SOUTH, (v & 4) != 0).setValue(CubiclePartitionBlock.WEST, (v & 8) != 0)
                    .setValue(CubiclePartitionBlock.WATERLOGGED, (v & Tile.PARTITION_WET) != 0);
            case Tile.DESK -> ModBlocks.OFFICE_DESK.get().defaultBlockState().setValue(OfficeFurnitureBlock.FACING, direction(v & 3))
                    .setValue(OfficeFurnitureBlock.WATERLOGGED, (v & Tile.WET) != 0)
                    .setValue(OfficeDeskBlock.SECTION, OfficeDeskBlock.Section.values()[Tile.deskSection(v)]);
            case Tile.CHAIR -> ModBlocks.OFFICE_CHAIR.get().defaultBlockState().setValue(OfficeFurnitureBlock.FACING, direction(v & 3))
                    .setValue(OfficeFurnitureBlock.WATERLOGGED, (v & Tile.WET) != 0);
            case Tile.MONITOR -> ModBlocks.OFFICE_MONITOR.get().defaultBlockState().setValue(OfficeFurnitureBlock.FACING, direction(v & 3))
                    .setValue(OfficeFurnitureBlock.LIT, (v & 4) != 0).setValue(OfficeFurnitureBlock.WATERLOGGED, (v & Tile.WET) != 0);
            case Tile.LEDGE -> ModBlocks.BACKROOMS_LEDGE.get().defaultBlockState();
            case Tile.WALL, Tile.BASEBOARD, Tile.CROWN -> ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState()
                    .setValue(WallpaperBlock.PATTERN, Math.min(2, Tile.pattern(code)))
                    .setValue(WallpaperBlock.TRIM, Tile.kind(code) == Tile.BASEBOARD ? WallpaperBlock.Trim.BASE
                            : Tile.kind(code) == Tile.CROWN ? WallpaperBlock.Trim.CROWN : WallpaperBlock.Trim.NONE)
                    .setValue(WallpaperBlock.DECOR, WallpaperBlock.Decor.values()[Tile.decor(code)])
                    .setValue(WallpaperBlock.TEAR, Tile.decor(code) >= Tile.PEEL ? Tile.tear(code) : 0)
                    .setValue(WallpaperBlock.AXIS, Tile.alongZ(code) ? Direction.Axis.Z : Direction.Axis.X);
            case Tile.STAIR, Tile.STAIR_TOP -> ModBlocks.BACKROOMS_STAIRS.get().defaultBlockState()
                    .setValue(StairBlock.FACING, direction(v))
                    .setValue(StairBlock.HALF, Tile.kind(code) == Tile.STAIR_TOP ? Half.TOP : Half.BOTTOM);
            case Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD -> ModBlocks.FLUORESCENT_PANEL.get().defaultBlockState()
                    .setValue(FluorescentPanelBlock.FACING, direction(v & 7))
                    .setValue(FluorescentPanelBlock.PATTERN, Math.min(2, (v >> 3) & 3))
                    .setValue(FluorescentPanelBlock.LIT, Tile.kind(code) != Tile.LIGHT_DEAD)
                    .setValue(FluorescentPanelBlock.FLICKERS, Tile.kind(code) == Tile.LIGHT_FLICKER);
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER -> door(code, v);
            // ---- rf150: the deeper levels ----
            case Tile.CONCRETE -> variant(ModBlocks.BACKROOMS_CONCRETE.get().defaultBlockState(), v);
            case Tile.PARKADE_FLOOR -> variant(ModBlocks.PARKADE_FLOOR.get().defaultBlockState(), v);
            case Tile.PILLAR -> variant(ModBlocks.PARKADE_PILLAR.get().defaultBlockState(), v);
            case Tile.CONCRETE_SLAB -> ModBlocks.CONCRETE_SLAB.get().defaultBlockState()
                    .setValue(SlabBlock.TYPE, v == 1 ? SlabType.TOP : SlabType.BOTTOM);
            case Tile.SODIUM_LAMP -> lamp(ModBlocks.SODIUM_LAMP.get().defaultBlockState(), Direction.DOWN, v);
            case Tile.POOL_LIGHT -> lamp(ModBlocks.POOL_LIGHT.get().defaultBlockState(), Direction.DOWN, v);
            case Tile.CAGED_LAMP -> lamp(ModBlocks.CAGED_LAMP.get().defaultBlockState(), direction(v & 3), (v >> 2) & 3);
            case Tile.CAR -> ModBlocks.PARKED_CAR.get().defaultBlockState().setValue(ParkedCarBlock.FACING, direction(v & 3))
                    .setValue(ParkedCarBlock.PART, (v >> 2) & 31).setValue(ParkedCarBlock.COLOUR, (v >> 7) & 3);
            case Tile.BRICK -> variant(ModBlocks.BOILER_BRICK.get().defaultBlockState(), v);
            case Tile.BOILER_FLOOR -> variant(ModBlocks.BOILER_FLOOR.get().defaultBlockState(), v);
            case Tile.PIPES -> ModBlocks.WALL_PIPES.get().defaultBlockState().setValue(BackroomsFixtureBlock.FACING, direction(v & 3));
            case Tile.VALVE -> ModBlocks.VALVE_WHEEL.get().defaultBlockState().setValue(BackroomsFixtureBlock.FACING, direction(v & 3));
            case Tile.RAILING -> ModBlocks.RAILING.get().defaultBlockState().setValue(BackroomsFixtureBlock.FACING, direction(v & 3));
            case Tile.GRATE -> ModBlocks.CATWALK_GRATE.get().defaultBlockState();
            case Tile.BOILER -> ModBlocks.BOILER.get().defaultBlockState().setValue(BoilerBlock.PART, v & 3)
                    .setValue(BoilerBlock.FACING, direction((v >> 3) & 3));
            case Tile.STEAM_VENT -> ModBlocks.STEAM_VENT.get().defaultBlockState();
            case Tile.POOL_TILE -> variant(ModBlocks.POOL_TILE.get().defaultBlockState(), v);
            case Tile.POOL_STAIR -> ModBlocks.POOL_TILE_STAIRS.get().defaultBlockState().setValue(StairBlock.FACING, direction(v & 3))
                    .setValue(StairBlock.HALF, (v & 4) != 0 ? Half.TOP : Half.BOTTOM);
            case Tile.STEEL_STAIR -> (v & Tile.ESCALATOR) != 0
                    ? ModBlocks.MALL_ESCALATOR.get().defaultBlockState().setValue(StairBlock.FACING, direction(v & 3))
                            .setValue(EscalatorBlock.FAR, (v & Tile.ESCALATOR_FAR) != 0)
                    : ModBlocks.STEEL_STAIRS.get().defaultBlockState().setValue(StairBlock.FACING, direction(v & 3));
            case Tile.POOL_LADDER -> Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, direction(v & 3))
                    .setValue(LadderBlock.WATERLOGGED, (v & Tile.WET) != 0);
            // ---- rf158: the Mall, the Hotel, the School, the Library ----
            case Tile.MALL_TILE -> variant(ModBlocks.MALL_TILE.get().defaultBlockState(), v);
            // Plain, stained, a mullion; a dead sign is 4 + its colour.
            // Skirting, cladding and ceiling (the Mall's polish) are block variants 8, 2 and 9.
            case Tile.MALL_WALL -> variant(ModBlocks.MALL_WALL.get().defaultBlockState(), mallWall(v));
            case Tile.STOREFRONT -> variant(ModBlocks.STOREFRONT.get().defaultBlockState(), v);
            case Tile.SHUTTER -> variant(ModBlocks.SHUTTER.get().defaultBlockState(), v);
            case Tile.MALL_LIGHT -> lamp(ModBlocks.MALL_LIGHT.get().defaultBlockState(), Direction.DOWN, v);
            case Tile.PLANTER -> ModBlocks.PLANTER.get().defaultBlockState();
            case Tile.DEAD_PLANT -> Blocks.DEAD_BUSH.defaultBlockState();
            case Tile.GLASS_RAIL -> ModBlocks.GLASS_RAILING.get().defaultBlockState().setValue(BackroomsFixtureBlock.FACING, direction(v & 3));
            case Tile.HOTEL_CARPET -> variant(ModBlocks.HOTEL_CARPET.get().defaultBlockState(), v);
            case Tile.HOTEL_WALL -> variant(ModBlocks.HOTEL_WALL.get().defaultBlockState(), v);
            case Tile.HOTEL_CEILING -> variant(ModBlocks.HOTEL_CEILING.get().defaultBlockState(), v);
            case Tile.SCONCE -> lamp(ModBlocks.SCONCE.get().defaultBlockState(), direction(v & 3), (v >> 2) & 3);
            case Tile.CHANDELIER -> (v & Tile.HUNG) != 0 ? lamp(ModBlocks.HUNG_CHANDELIER.get().defaultBlockState(), Direction.DOWN, v & 3)
                    : lamp(ModBlocks.CHANDELIER.get().defaultBlockState(), Direction.DOWN, v);
            case Tile.HOTEL_STAIR -> ModBlocks.HOTEL_STAIRS.get().defaultBlockState().setValue(StairBlock.FACING, direction(v & 3));
            case Tile.LINOLEUM -> variant(ModBlocks.LINOLEUM.get().defaultBlockState(), v);
            case Tile.SCHOOL_WALL -> variant(ModBlocks.SCHOOL_WALL.get().defaultBlockState(), v);
            case Tile.LOCKER -> ModBlocks.LOCKER.get().defaultBlockState().setValue(BackroomsFacingBlock.FACING, direction(v & 3))
                    .setValue(BackroomsFacingBlock.VARIANT, (v >> 2) & 3);
            case Tile.CHALKBOARD -> ModBlocks.CHALKBOARD.get().defaultBlockState().setValue(BackroomsFacingBlock.FACING, direction(v & 3))
                    .setValue(BackroomsFacingBlock.VARIANT, (v >> 2) & 15);
            case Tile.GYM_FLOOR -> variant(ModBlocks.GYM_FLOOR.get().defaultBlockState(), v);
            case Tile.SCHOOL_STAIR -> ModBlocks.SCHOOL_STAIRS.get().defaultBlockState().setValue(StairBlock.FACING, direction(v & 3));
            case Tile.BOOKSHELF -> variant(ModBlocks.LIBRARY_BOOKSHELF.get().defaultBlockState(), v);
            case Tile.LIBRARY_FLOOR -> variant(ModBlocks.LIBRARY_FLOOR.get().defaultBlockState(), v);
            case Tile.LIBRARY_WALL -> variant(ModBlocks.LIBRARY_WALL.get().defaultBlockState(), v);
            case Tile.READING_LAMP -> lamp(ModBlocks.READING_LAMP.get().defaultBlockState(), Direction.UP, v);
            case Tile.PENDANT -> lamp(ModBlocks.PENDANT_LAMP.get().defaultBlockState(), Direction.DOWN, v);
            case Tile.WOOD_RAIL -> ModBlocks.WOOD_RAILING.get().defaultBlockState().setValue(BackroomsFixtureBlock.FACING, direction(v & 3));
            case Tile.LIBRARY_STAIR -> ModBlocks.LIBRARY_STAIRS.get().defaultBlockState().setValue(StairBlock.FACING, direction(v & 3));
            // rf161
            case Tile.HOTEL_FURNITURE -> piece(ModBlocks.HOTEL_FURNITURE.get().defaultBlockState(), v);
            case Tile.HOTEL_PAINTING -> piece(ModBlocks.HOTEL_PAINTING.get().defaultBlockState(), v);
            case Tile.HOTEL_LAMP -> lamp(ModBlocks.HOTEL_LAMP.get().defaultBlockState(), Direction.UP, v);
            case Tile.MACHINE -> piece(ModBlocks.MACHINE.get().defaultBlockState(), v);
            case Tile.MALL_FIXTURE -> piece(ModBlocks.MALL_FIXTURE.get().defaultBlockState(), v);
            case Tile.CHAIN -> Blocks.CHAIN.defaultBlockState();
            // rf164
            case Tile.PROCESS -> piece(ModBlocks.PROCESS_LINE.get().defaultBlockState(), v);
            case Tile.PRODUCT -> ModBlocks.LINE_GOODS.get().defaultBlockState().setValue(ProductBlock.VARIANT, Math.min(9, v));
            case Tile.HOTEL_FIXTURE -> piece(ModBlocks.HOTEL_FIXTURE.get().defaultBlockState(), v); // rf172
            case Tile.POOL_FIXTURE -> piece(ModBlocks.POOL_FIXTURE.get().defaultBlockState(), v); // rf176
            case Tile.LOUNGER -> piece(ModBlocks.POOL_LOUNGER.get().defaultBlockState(), v); // rf180
            case Tile.MALL_DECOR -> piece(ModBlocks.MALL_DECOR.get().defaultBlockState(), v);
            // the polish pass: the School's, the Library's and the Parkade's own furniture
            case Tile.SCHOOL_FIXTURE -> piece(ModBlocks.SCHOOL_FIXTURE.get().defaultBlockState(), v);
            case Tile.LIBRARY_FIXTURE -> piece(ModBlocks.LIBRARY_FIXTURE.get().defaultBlockState(), v);
            case Tile.PARKADE_FIXTURE -> piece(ModBlocks.PARKADE_FIXTURE.get().defaultBlockState(), v);
            case Tile.OFFICE_FIXTURE -> piece(ModBlocks.OFFICE_FIXTURE.get().defaultBlockState(), v); // generation step 1
            case Tile.LOBBY_FURNITURE -> piece(ModBlocks.LOBBY_FURNITURE.get().defaultBlockState(), v); // generation step 2
            case Tile.MALL_SIGN -> piece((Tile.signLit(code) ? ModBlocks.MALL_SIGN_LIT : ModBlocks.MALL_SIGN).get().defaultBlockState(), v & 63);
            // rf165
            case Tile.ROOM_DOOR -> ModBlocks.HOTEL_ROOM_DOOR.get().defaultBlockState()
                    .setValue(DoorBlock.FACING, direction(v & 3))
                    .setValue(DoorBlock.HALF, (v & 4) != 0 ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER)
                    .setValue(DoorBlock.OPEN, (v & 8) != 0)
                    .setValue(DoorBlock.HINGE, (v & 16) != 0 ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT)
                    .setValue(GuestDoorBlock.TAG, (v & 32) != 0)
                    .setValue(GuestDoorBlock.NUMBER, (v >> 6) & 3);
            // the Abyss (Abyss step 1)
            case Tile.AIR_BLADDER -> ModBlocks.AIR_BLADDER.get().defaultBlockState().setValue(AirBladderBlock.FULL, v == 0);
            case Tile.DRAIN -> ModBlocks.DEEP_END_DRAIN.get().defaultBlockState();
            // A whole-block prop holds no water (a waterlogged one would leak into the air beside it).
            case Tile.ABYSS_PROP -> ModBlocks.ABYSS_PROP.get().defaultBlockState().setValue(AbyssPropBlock.VARIANT, Math.min(AbyssPropBlock.MAX, v & 15))
                    .setValue(AbyssPropBlock.WATERLOGGED, !Tile.propSolid(v & 15) && (v & Tile.PROP_DRY) == 0);
            // Abyss step 4: a whale fall's bones, silt (mud), a Lost Property container lost in a filter screen.
            case Tile.BONE -> Blocks.BONE_BLOCK.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
                    v == 1 ? Direction.Axis.X : v == 2 ? Direction.Axis.Z : Direction.Axis.Y);
            case Tile.SILT -> Blocks.MUD.defaultBlockState();
            case Tile.LOST -> ModBlocks.LOST_PROPERTY.get().defaultBlockState().setValue(LostPropertyBlock.FLOOR, Math.min(7, (v >> 2) & 7))
                    .setValue(LostPropertyBlock.FACING, direction(v & 3));
            default -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
        };
    }
}
