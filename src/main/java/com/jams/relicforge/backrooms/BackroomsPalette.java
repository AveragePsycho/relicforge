package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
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
            s = build(code);
            CACHE.put(code, s);
        }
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
            case Tile.FILLER -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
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
                    .setValue(WallpaperBlock.DECOR, WallpaperBlock.Decor.values()[Math.min(5, Tile.decor(code))])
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
            // ---- rf147: the deeper levels ----
            case Tile.CONCRETE -> variant(ModBlocks.BACKROOMS_CONCRETE.get().defaultBlockState(), v);
            case Tile.PARKADE_FLOOR -> variant(ModBlocks.PARKADE_FLOOR.get().defaultBlockState(), v);
            case Tile.PILLAR -> variant(ModBlocks.PARKADE_PILLAR.get().defaultBlockState(), v);
            case Tile.CONCRETE_SLAB -> ModBlocks.CONCRETE_SLAB.get().defaultBlockState()
                    .setValue(SlabBlock.TYPE, v == 1 ? SlabType.TOP : SlabType.BOTTOM);
            case Tile.SODIUM_LAMP -> lamp(ModBlocks.SODIUM_LAMP.get().defaultBlockState(), Direction.DOWN, v);
            case Tile.POOL_LIGHT -> lamp(ModBlocks.POOL_LIGHT.get().defaultBlockState(), Direction.DOWN, v);
            case Tile.CAGED_LAMP -> lamp(ModBlocks.CAGED_LAMP.get().defaultBlockState(), direction(v & 3), (v >> 2) & 3);
            case Tile.CAR -> ModBlocks.PARKED_CAR.get().defaultBlockState().setValue(ParkedCarBlock.FACING, direction(v & 3))
                    .setValue(ParkedCarBlock.PART, (v >> 2) & 7).setValue(ParkedCarBlock.COLOUR, (v >> 5) & 3);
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
            case Tile.STEEL_STAIR -> ModBlocks.STEEL_STAIRS.get().defaultBlockState().setValue(StairBlock.FACING, direction(v & 3));
            case Tile.POOL_LADDER -> Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, direction(v & 3))
                    .setValue(LadderBlock.WATERLOGGED, (v & Tile.WET) != 0);
            default -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
        };
    }
}
