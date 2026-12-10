package com.jams.relicforge.plenum;

import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.Pressure;
import com.jams.relicforge.core.plenum.ValveHalls;
import com.jams.relicforge.core.plenum.ValvePuzzle;
import com.jams.relicforge.backrooms.BackroomsFixtureBlock;
import com.jams.relicforge.backrooms.BoilerBlock;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Turns the Mains' layout (core.plenum.Mains) into blocks, for MainsFeature (new chunks) and MainsTicker's retrofit
 * (older ones) alike. Never cuts bedrock or anything with a block entity; chunks a fortress or a bastion reaches into are
 * left out whole, so the Mains never run through one.
 */
public final class MainsBuild {
    private MainsBuild() {}

    /** Where the blocks go. */
    public interface Writer {
        void set(BlockPos pos, BlockState state);
    }

    /** Whether a fortress or a bastion (or a mod's take on one) reaches into this chunk. */
    public static boolean guarded(LevelReader level, ChunkAccess chunk) {
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (Structure s : chunk.getAllReferences().keySet()) {
            ResourceLocation id = structures.getKey(s);
            if (id == null) continue;
            String path = id.getPath();
            if (path.contains("fortress") || path.contains("bastion")) return true;
        }
        return false;
    }

    /** Draws chunk (cx, cz)'s slice of the Mains; {@code reader} sees the chunk as it is. Returns whether anything was set. */
    public static boolean build(long seed, int cx, int cz, BlockGetter reader, Writer w) {
        boolean[] any = {false};
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Mains.slice(seed, cx, cz, (x, y, z, part, facing) -> {
            at.set(x, y, z);
            BlockState here = reader.getBlockState(at);
            if (here.is(Blocks.BEDROCK) || here.hasBlockEntity()) return;
            BlockState s = state(seed, x, y, z, part, facing);
            if (s.isAir() && here.isAir()) return;
            w.set(at.immutable(), s);
            any[0] = true;
            // A pylon carries down through air and lava to the first thing solid.
            if (part == Mains.Part.PYLON) {
                BlockState pylon = Blocks.POLISHED_BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
                for (int dy = y - 1; dy > reader.getMinBuildHeight() + 1; dy--) {
                    at.set(x, dy, z);
                    BlockState below = reader.getBlockState(at);
                    if (!below.isAir() && below.getFluidState().isEmpty()) break;
                    w.set(at.immutable(), pylon);
                }
            }
        });
        // The Valve Halls hung under them (step 2), drawn over the Main's floor where their ladders come down.
        ValveHalls.slice(seed, cx, cz, (x, y, z, part, facing, extra) -> {
            at.set(x, y, z);
            BlockState here = reader.getBlockState(at);
            if (here.is(Blocks.BEDROCK) || here.hasBlockEntity()) return;
            BlockState s = hall(seed, x, y, z, part, facing, extra);
            if (s.isAir() && here.isAir()) return;
            w.set(at.immutable(), s);
            any[0] = true;
            if (part == ValveHalls.Part.PYLON) {
                for (int dy = y - 1; dy > reader.getMinBuildHeight() + 1; dy--) {
                    at.set(x, dy, z);
                    BlockState below = reader.getBlockState(at);
                    if (!below.isAir() && below.getFluidState().isEmpty()) break;
                    w.set(at.immutable(), s);
                }
            }
        });
        return any[0];
    }

    /** Whether chunk (cx, cz) will have no Mains drawn in it (a fortress or a bastion, or something in the way). */
    public interface Shut {
        boolean shut(int cx, int cz);
    }

    /** {@link #build}, then the ends it cuts sealed where a Main runs on into a chunk that is {@code shut}. */
    public static boolean build(long seed, int cx, int cz, BlockGetter reader, Writer w, Shut shut) {
        boolean any = build(seed, cx, cz, reader, w);
        if (!any) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (shut.shut(cx + side.getStepX(), cz + side.getStepZ())) cap(seed, cx, cz, side, reader, w);
        }
        return true;
    }

    /**
     * Seals chunk (cx, cz)'s Mains where they meet its {@code side} edge: the hollow's last column there turned to plate,
     * so a Main that stops at a chunk left out ends in a bulkhead rather than a cut open to the lava. Only sets plate where
     * it's still open (air or fluid), so nothing anyone has put there since is touched. Returns whether it set any.
     */
    public static boolean cap(long seed, int cx, int cz, Direction side, BlockGetter reader, Writer w) {
        int x0 = cx << 4, z0 = cz << 4;
        int edgeX = side == Direction.WEST ? x0 : side == Direction.EAST ? x0 + 15 : Integer.MIN_VALUE;
        int edgeZ = side == Direction.NORTH ? z0 : side == Direction.SOUTH ? z0 + 15 : Integer.MIN_VALUE;
        BlockState plate = PlenumRegistry.PLATE.get().defaultBlockState();
        boolean[] any = {false};
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Mains.slice(seed, cx, cz, (x, y, z, part, facing) -> {
            if (part != Mains.Part.AIR || (x != edgeX && z != edgeZ)) return;
            if (seal(reader, at.set(x, y, z))) {
                w.set(at.immutable(), plate);
                any[0] = true;
            }
        });
        ValveHalls.slice(seed, cx, cz, (x, y, z, part, facing, extra) -> {
            if (part != ValveHalls.Part.AIR || (x != edgeX && z != edgeZ)) return;
            if (seal(reader, at.set(x, y, z))) {
                w.set(at.immutable(), plate);
                any[0] = true;
            }
        });
        return any[0];
    }

    private static boolean seal(BlockGetter reader, BlockPos at) {
        BlockState s = reader.getBlockState(at);
        return s.isAir() || s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
    }

    /** The block for a part of a Valve Hall. */
    static BlockState hall(long seed, int x, int y, int z, ValveHalls.Part part, Mains.Facing facing, int extra) {
        Direction d = dir(facing);
        return switch (part) {
            case PLATE -> PlenumRegistry.PLATE.get().defaultBlockState();
            case BAND -> PlenumRegistry.BAND.get().defaultBlockState();
            case CASING -> PlenumRegistry.CASING.get().defaultBlockState();
            case AIR -> Blocks.AIR.defaultBlockState();
            case GRATE -> ModBlocks.CATWALK_GRATE.get().defaultBlockState();
            case LADDER -> Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, d);
            case BOILER -> ModBlocks.BOILER.get().defaultBlockState().setValue(BoilerBlock.FACING, d).setValue(BoilerBlock.PART, Math.max(0, Math.min(3, extra)));
            case VENT -> ModBlocks.STEAM_VENT.get().defaultBlockState();
            case PIPES -> ModBlocks.WALL_PIPES.get().defaultBlockState().setValue(BackroomsFixtureBlock.FACING, d);
            case VALVE -> ModBlocks.VALVE_WHEEL.get().defaultBlockState().setValue(BackroomsFixtureBlock.FACING, d);
            case GAUGE -> {
                int level;
                if (extra >= ValveHalls.FLUE) {
                    // An Incinerator flue's gauge: a fed one reads the Main, a dead one nothing.
                    ValveHalls.Hall h = ValveHalls.at(seed, x, y, z);
                    level = h == null || (h.hotFlues(seed) & 1 << (extra - ValveHalls.FLUE)) == 0 ? 0
                            : Math.max(2, Pressure.band(Pressure.initial(seed, h.id())));
                } else if (extra == ValveHalls.MASTER) {
                    ValveHalls.Hall h = ValveHalls.at(seed, x, y, z);
                    level = h == null ? 2 : Pressure.band(Pressure.initial(seed, h.id()));
                } else {
                    ValveHalls.Hall h = ValveHalls.at(seed, x, y, z);
                    level = h == null ? 0 : Math.max(0, Math.min(ValvePuzzle.MAX, h.puzzle(seed).level(0, extra)));
                }
                yield PlenumRegistry.HALL_GAUGE.get().defaultBlockState().setValue(MainGaugeBlock.FACING, d).setValue(MainGaugeBlock.LEVEL, level);
            }
            case LAMP -> ModBlocks.CAGED_LAMP.get().defaultBlockState().setValue(FluorescentPanelBlock.FACING, d);
            case SEAL -> PlenumRegistry.PRESSURE_SEAL.get().defaultBlockState();
            case CACHE -> PlenumRegistry.PLANT_CACHE.get().defaultBlockState().setValue(PlantCacheBlock.FACING, d);
            case CONSOLE -> PlenumRegistry.DEAD_CONSOLE.get().defaultBlockState().setValue(DeadConsoleBlock.FACING, d);
            case PYLON -> Blocks.POLISHED_BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
            case FIREBED -> Blocks.MAGMA_BLOCK.defaultBlockState();
            case SOCKET -> Blocks.SOUL_SAND.defaultBlockState();
        };
    }

    /** How far from a Plenum Stitch's point a Main is looked for. */
    static final int ARRIVAL_REACH = 400;

    /**
     * Where a Plenum Stitch lets out near {@code near} (the Interstice's hook): on the nearest Main's roof if it's open
     * to the air, else on the floor of its hollow; null when there's none near or it isn't standing there.
     */
    @org.jetbrains.annotations.Nullable
    static BlockPos arrival(net.minecraft.server.level.ServerLevel nether, BlockPos near) {
        if (!com.jams.relicforge.config.ServerConfig.plenumMains()) return null;
        int[] roof = Mains.nearestRoof(nether.getSeed(), near.getX(), near.getZ(), ARRIVAL_REACH);
        if (roof == null) return null;
        BlockPos top = new BlockPos(roof[0], roof[1], roof[2]);
        BlockState shell = nether.getBlockState(top.below());
        if (!shell.is(PlenumRegistry.PLATE.get()) && !shell.is(PlenumRegistry.BAND.get()) && !shell.is(PlenumRegistry.HATCH.get())) return null;
        if (nether.getBlockState(top).isAir() && nether.getBlockState(top.above()).isAir()) return top;
        // Buried in the rock: down through the roof to the hollow's floor.
        for (BlockPos at = top.below(2); at.getY() > top.getY() - 20; at = at.below()) {
            if (nether.getBlockState(at).isAir() && nether.getBlockState(at.above()).isAir() && !nether.getBlockState(at.below()).isAir()) return at;
        }
        return null;
    }

    /** The block for a part of a Main. */
    public static BlockState state(long seed, int x, int y, int z, Mains.Part part, Mains.Facing facing) {
        return switch (part) {
            case AIR -> Blocks.AIR.defaultBlockState();
            case PLATE -> PlenumRegistry.PLATE.get().defaultBlockState();
            case BAND -> PlenumRegistry.BAND.get().defaultBlockState();
            case SEAM -> PlenumRegistry.SEAM.get().defaultBlockState();
            case HATCH -> PlenumRegistry.HATCH.get().defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP);
            case GAUGE -> {
                Mains.Edge e = Mains.edgeAt(seed, x, y, z);
                int band = e == null ? 2 : Pressure.band(Pressure.initial(seed, e.id()));
                yield PlenumRegistry.GAUGE.get().defaultBlockState().setValue(MainGaugeBlock.FACING, dir(facing)).setValue(MainGaugeBlock.LEVEL, band);
            }
            case FLANGE -> Blocks.POLISHED_BLACKSTONE.defaultBlockState();
            case PYLON -> Blocks.POLISHED_BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
            case RAIL -> {
                boolean east = facing == Mains.Facing.EAST;
                yield Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState().setValue(WallBlock.UP, false)
                        .setValue(WallBlock.EAST_WALL, east ? WallSide.LOW : WallSide.NONE).setValue(WallBlock.WEST_WALL, east ? WallSide.LOW : WallSide.NONE)
                        .setValue(WallBlock.NORTH_WALL, east ? WallSide.NONE : WallSide.LOW).setValue(WallBlock.SOUTH_WALL, east ? WallSide.NONE : WallSide.LOW);
            }
            case LADDER -> Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, dir(facing));
        };
    }

    static Direction dir(Mains.Facing f) {
        return switch (f == null ? Mains.Facing.NORTH : f) {
            case NORTH -> Direction.NORTH;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
            case EAST -> Direction.EAST;
            case UP -> Direction.UP;
        };
    }
}
