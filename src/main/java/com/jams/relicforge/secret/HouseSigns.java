package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.GuestDoorBlock;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.secret.Signage;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Puts the Rosetta signage up through the Backrooms (rf667, {@link Signage}), a chunk at a time as chunks load: room
 * numbers beside Hotel guest doors, unit numbers over Mall shopfronts, up and down arrows and a DOOR stencil at the
 * lifts, storey markings on Parkade pillars, and here and there a level's directory sign, a wall clock, a compass
 * arrow and a safety placard. A chunk with a sign in it already is left alone; a shuffle takes signs down with the
 * walls they hung on, and the chunk is signed afresh.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HouseSigns {
    private HouseSigns() {}

    /** Per chunk: odds of a directory sign, a clock, a compass arrow and a placard. */
    static final double LEVEL = 0.18, CLOCK = 0.1, ARROW = 0.14, PLACARD = 0.16, CALL = 0.08;
    /**
     * Final review 2: odds of WALL stencilled on a bare wall (load-bearing, as a building marks it). Thin walls and
     * shadows name a wall and nothing else taught the word; drawn last so every other sign keeps its roll.
     */
    static final double WALL_WORD = 0.07;
    /** Most number plates one chunk takes (a corridor of doors). */
    static final int MOST_NUMBERS = 4;

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (BackroomsLevels.of(level) == null) return;
        ChunkPos cp = chunk.getPos();
        level.getServer().tell(new TickTask(level.getServer().getTickCount() + 1, () -> {
            if (level.hasChunk(cp.x, cp.z)) decorate(level, level.getChunk(cp.x, cp.z));
        }));
    }

    /** Signs one chunk, unless it has one already. */
    public static void decorate(ServerLevel level, LevelChunk chunk) {
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (def == null || plan == null) return;
        for (var be : chunk.getBlockEntities().values()) if (be instanceof HouseSignBlockEntity) return;
        String id = def.id();
        ChunkPos cp = chunk.getPos();
        Random rng = new Random(Seeds.mix(Seeds.combine(Seeds.combine(level.getSeed(), Seeds.ofString("house_sign:" + id)), cp.toLong())));
        int h = Math.min(plan.height(), level.getMaxBuildHeight() - 1);
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ(), numbers = 0;
        boolean pillarMarked = false, called = false;
        List<BlockPos> fronts = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = Math.max(level.getMinBuildHeight(), 1); y < h; y++)
            for (int dz = 0; dz < 16; dz++)
                for (int dx = 0; dx < 16; dx++) {
                    m.set(x0 + dx, y, z0 + dz);
                    BlockState s = chunk.getBlockState(m);
                    if (s.isAir()) continue;
                    BlockPos p = m.immutable();
                    if (s.getBlock() instanceof GuestDoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && numbers < MOST_NUMBERS) {
                        if (roomNumber(level, p, s.getValue(DoorBlock.FACING))) numbers++;
                    } else if (s.getBlock() instanceof StaffLiftBlock && s.getValue(StaffLiftBlock.HALF) == DoubleBlockHalf.LOWER) {
                        lift(level, p, s.getValue(StaffLiftBlock.FACING), !s.is(ModBlocks.SERVICE_LIFT.get()));
                    } else if (s.is(ModBlocks.ELEVATOR_DOOR.get()) && s.hasProperty(DoorBlock.HALF) && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                            && !called) {
                        called = callPlate(level, p, s.getValue(DoorBlock.FACING));
                    } else if (s.is(ModBlocks.LOUNGE_DOOR.get())) {
                        if (!is(level, p.below(), ModBlocks.LOUNGE_DOOR.get()) && s.hasProperty(StaffLiftBlock.FACING))
                            word(level, p.above(2), s.getValue(StaffLiftBlock.FACING), Word.DOOR);
                    } else if (s.is(ModBlocks.STOREFRONT.get())) {
                        if (numbers < MOST_NUMBERS && !is(level, p.west(), ModBlocks.STOREFRONT.get())
                                && !is(level, p.north(), ModBlocks.STOREFRONT.get()) && !is(level, p.above(), ModBlocks.STOREFRONT.get())
                                && unitNumber(level, p, rng)) numbers++;
                    } else if (!pillarMarked && s.is(ModBlocks.PARKADE_PILLAR.get()) && !is(level, p.below(), ModBlocks.PARKADE_PILLAR.get())) {
                        if (rng.nextDouble() < 0.5) pillarMarked = floorMark(level, p);
                    }
                }
        Word lv = Signage.level(id);
        if (lv != null && rng.nextDouble() < LEVEL) generic(level, chunk, rng, (at, f) -> put(level, at, f, Signage.Kind.LEVEL, new Word[] {lv}, Signage.levelName(id), 0, false));
        if (rng.nextDouble() < CLOCK) generic(level, chunk, rng, (at, f) -> put(level, at, f, Signage.Kind.CLOCK, Signage.DIAL, "", 0, false));
        if (rng.nextDouble() < ARROW) generic(level, chunk, rng, (at, f) -> {
            boolean right = rng.nextBoolean();
            Direction points = right ? f.getCounterClockWise() : f.getClockWise();   // the viewer's right, as boards count it
            return put(level, at, f, Signage.Kind.ARROW, new Word[] {compass(points)}, "", right ? 1 : 0, false);
        });
        // A call plate on a bare wall, for a lift that isn't there (audit Q6 A: every level can take a lift call).
        if (!called && rng.nextDouble() < CALL) generic(level, chunk, rng, (at, f) -> put(level, at, f, Signage.Kind.CALL, new Word[0], "", 0, false));
        if (rng.nextDouble() < PLACARD) {
            int[] pl = Signage.placard(id, rng.nextDouble());
            Word verb = Word.values()[pl[0]];
            boolean not = pl[1] == 1;
            generic(level, chunk, rng, (at, f) -> put(level, at, f, Signage.Kind.PLACARD, Signage.placardWords(verb, not), "", verb.ordinal(), not));
        }
        if (rng.nextDouble() < WALL_WORD) generic(level, chunk, rng, (at, f) -> put(level, at, f, Signage.Kind.WORD, new Word[] {Word.WALL}, "", 0, false));
    }

    interface Hang {
        boolean at(BlockPos at, Direction facing);
    }

    /** A compass way as the script writes it. */
    static Word compass(Direction d) {
        return switch (d) {
            case NORTH -> Word.NORTH;
            case EAST -> Word.EAST;
            case SOUTH -> Word.SOUTH;
            default -> Word.WEST;
        };
    }

    /** Somewhere on a wall at eye height in this chunk: open feet and head over a floor, full wall behind both. */
    static void generic(ServerLevel level, LevelChunk chunk, Random rng, Hang hang) {
        int h = Math.min(BackroomsLevels.plan(level).height(), level.getMaxBuildHeight() - 1);
        ChunkPos cp = chunk.getPos();
        for (int t = 0; t < 40; t++) {
            int x = cp.getMinBlockX() + rng.nextInt(16), z = cp.getMinBlockZ() + rng.nextInt(16), y = 1 + rng.nextInt(Math.max(1, h - 3));
            BlockPos feet = new BlockPos(x, y, z);
            if (!air(level, feet) || !air(level, feet.above()) || !solid(level, feet.below())) continue;
            BlockPos at = feet.above();
            List<Direction> ways = new ArrayList<>(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST));
            java.util.Collections.shuffle(ways, rng);
            for (Direction f : ways) {
                BlockPos wall = at.relative(f.getOpposite());
                if (solid(level, wall) && solid(level, feet.relative(f.getOpposite())) && air(level, at.relative(f)) && hang.at(at, f)) return;
            }
        }
    }

    /** A room number on the wall beside a Hotel guest door, on the corridor side. */
    static boolean roomNumber(ServerLevel level, BlockPos lower, Direction doorFacing) {
        Direction out = corridorSide(level, lower, doorFacing);
        if (out == null) return false;
        long hsh = Seeds.mix(Seeds.combine(Seeds.ofString("room_number"), lower.asLong()));
        int storey = 1 + Math.min(8, Math.max(0, (lower.getY() - 1) / 6));
        int room = storey * 100 + 1 + (int) Math.floorMod(hsh, 40L);
        for (Direction along : new Direction[] {doorFacing.getClockWise(), doorFacing.getCounterClockWise()}) {
            BlockPos wall = lower.above().relative(along), at = wall.relative(out);
            if (solid(level, wall) && air(level, at))
                return put(level, at, out, Signage.Kind.NUMBER, Signage.digits(room), Integer.toString(room), 0, false);
        }
        return false;
    }

    /** The side of a doorway the longer stretch of open floor runs along (the corridor, not the room). */
    @Nullable
    static Direction corridorSide(ServerLevel level, BlockPos door, Direction facing) {
        Direction best = null;
        int bestRun = -1;
        for (Direction out : new Direction[] {facing, facing.getOpposite()}) {
            BlockPos front = door.relative(out);
            if (!air(level, front)) continue;
            int run = 0;
            for (Direction along : new Direction[] {facing.getClockWise(), facing.getCounterClockWise()})
                for (int i = 1; i <= 8 && air(level, front.relative(along, i)); i++) run++;
            if (run > bestRun) {
                bestRun = run;
                best = out;
            }
        }
        return best;
    }

    /** A unit number on the header over a Mall shopfront, facing the concourse. */
    static boolean unitNumber(ServerLevel level, BlockPos front, Random rng) {
        BlockPos header = front.above();
        if (!solid(level, header)) return false;
        for (Direction out : Direction.Plane.HORIZONTAL) {
            if (!air(level, front.relative(out)) || !air(level, header.relative(out))) continue;
            Direction across = out.getClockWise();
            if (is(level, front.relative(across), ModBlocks.STOREFRONT.get()) || is(level, front.relative(across.getOpposite()), ModBlocks.STOREFRONT.get())) {
                int unit = 1 + (int) Math.floorMod(Seeds.mix(Seeds.combine(Seeds.ofString("unit_number"), front.asLong())), 98L);
                // Which side is the concourse: the one with more open floor along the shopfronts.
                Direction side = corridorSide(level, front, out);
                if (side == null) side = out;
                if (!air(level, header.relative(side))) continue;
                return put(level, header.relative(side), side, Signage.Kind.NUMBER, Signage.digits(unit), Integer.toString(unit), 0, false);
            }
        }
        return false;
    }

    /** A Staff Lift (up) or service lift (down): an arrow beside it, its call plate on the other side, DOOR over it. */
    static void lift(ServerLevel level, BlockPos lower, Direction facing, boolean up) {
        boolean arrow = false;
        for (Direction along : new Direction[] {facing.getClockWise(), facing.getCounterClockWise()}) {
            BlockPos wall = lower.above().relative(along), at = wall.relative(facing);
            if (!solid(level, wall) || !air(level, at)) continue;
            if (!arrow) arrow = put(level, at, facing, Signage.Kind.ARROW, new Word[] {up ? Word.UP : Word.DOWN}, "", up ? 2 : 3, false);
            else if (put(level, at, facing, Signage.Kind.CALL, new Word[0], "", 0, false)) break;
        }
        word(level, lower.above(2), facing, Word.DOOR);
    }

    /** A lift's call plate beside a lift door (audit Q6 A), at hand height. */
    static boolean callPlate(ServerLevel level, BlockPos lower, Direction facing) {
        for (Direction along : new Direction[] {facing.getClockWise(), facing.getCounterClockWise()}) {
            BlockPos wall = lower.above().relative(along).relative(facing.getOpposite()), at = wall.relative(facing);
            if (solid(level, wall) && air(level, at) && put(level, at, facing, Signage.Kind.CALL, new Word[0], "", 0, false)) return true;
            wall = lower.above().relative(along);
            at = wall.relative(facing);
            if (solid(level, wall) && air(level, at) && put(level, at, facing, Signage.Kind.CALL, new Word[0], "", 0, false)) return true;
        }
        return false;
    }

    /** A noun stencilled on the wall block {@code wall}, facing {@code facing}. */
    static boolean word(ServerLevel level, BlockPos wall, Direction facing, Word w) {
        BlockPos at = wall.relative(facing);
        return solid(level, wall) && air(level, at) && put(level, at, facing, Signage.Kind.WORD, new Word[] {w}, "", 0, false);
    }

    /** A Parkade pillar's storey marking: "P" and its number, FLOOR and the numeral, painted round at eye height. */
    static boolean floorMark(ServerLevel level, BlockPos pillarFoot) {
        BlockPos wall = pillarFoot.above();
        if (!is(level, wall, ModBlocks.PARKADE_PILLAR.get())) return false;
        int floor = 1 + Math.max(0, pillarFoot.getY() / ParkadeLevel.STOREY);
        for (Direction f : Direction.Plane.HORIZONTAL) {
            BlockPos at = wall.relative(f);
            if (air(level, at)) return put(level, at, f, Signage.Kind.FLOOR, new Word[] {Word.FLOOR, Word.digit(floor % 10)}, "P" + floor, 0, false);
        }
        return false;
    }

    static boolean put(ServerLevel level, BlockPos at, Direction facing, Signage.Kind kind, Word[] words, String text, int arg, boolean crossed) {
        if (!air(level, at) || PlacedBlocks.get(level).placed(at.relative(facing.getOpposite()))) return false;
        level.setBlock(at, ModBlocks.HOUSE_SIGN.get().defaultBlockState().setValue(HouseSignBlock.FACING, facing), Block.UPDATE_CLIENTS);
        if (!(level.getBlockEntity(at) instanceof HouseSignBlockEntity be)) return false;
        be.set(kind, words, text, arg, crossed);
        level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), Block.UPDATE_CLIENTS);
        return true;
    }

    /** The block at {@code p}, or null if its chunk isn't loaded (signing never loads a neighbour). */
    @Nullable
    static BlockState st(ServerLevel level, BlockPos p) {
        return level.isLoaded(p) ? level.getBlockState(p) : null;
    }

    static boolean is(ServerLevel level, BlockPos p, Block b) {
        BlockState s = st(level, p);
        return s != null && s.is(b);
    }

    static boolean air(ServerLevel level, BlockPos p) {
        BlockState s = st(level, p);
        return s != null && s.isAir();
    }

    static boolean solid(ServerLevel level, BlockPos p) {
        BlockState s = st(level, p);
        return s != null && s.isCollisionShapeFullBlock(level, p) && level.getBlockEntity(p) == null;
    }
}
