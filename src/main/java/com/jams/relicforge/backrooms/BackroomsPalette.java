package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;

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
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER -> ModBlocks.OFFICE_DOOR.get().defaultBlockState()
                    .setValue(OfficeDoorBlock.HALF, Tile.kind(code) == Tile.DOOR_UPPER ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER)
                    .setValue(OfficeDoorBlock.FACING, direction(v & 3))
                    .setValue(OfficeDoorBlock.EXIT, (v & 4) != 0)
                    .setValue(OfficeDoorBlock.PATTERN, Math.min(2, (v >> 3) & 3))
                    .setValue(OfficeDoorBlock.FLIPPED, (v & 32) != 0);
            default -> ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
        };
    }
}
