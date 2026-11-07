package com.jams.relicforge.withheld.rigging.loft;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Flown platforms in the Fly Loft (Vault dungeons step 5): a deck (its fly_deck blocks and the hand lines on them)
 * hauled a block every {@link #STEP} ticks along its axis, carrying whoever stands on it, until the next block is in
 * the way or it has gone {@link #MOST} blocks. Then the hand lines on it turn to face back the way it came.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FlownDecks {
    private FlownDecks() {}

    /** Ticks a block; the furthest a haul goes; how many blocks one deck may be; how far a ledge's line calls from. */
    static final int STEP = 4, MOST = 32, BIGGEST = 64, CALL = 16;

    /** A deck in flight. */
    static final class Flight {
        final ServerLevel level;
        Set<BlockPos> blocks;
        final Direction way;
        int left = MOST, wait;

        Flight(ServerLevel level, Set<BlockPos> blocks, Direction way) {
            this.level = level;
            this.blocks = blocks;
            this.way = way;
        }
    }

    private static final List<Flight> FLYING = new ArrayList<>();

    /** A pull on the hand line (or handle) at {@code pos}: false if nothing moves. */
    public static boolean haul(ServerLevel level, BlockPos pos, BlockState line, DeckBlock.Haul haul) {
        BlockPos onto = haul.onto(line, pos);
        Set<BlockPos> deck;
        Direction way;
        if (level.getBlockState(onto).getBlock() instanceof DeckBlock) {
            deck = deck(level, onto);
            way = haul.way(line);
        } else {
            // A ledge's line calls the nearest flown deck over toward itself, along the deck's way.
            BlockPos near = nearest(level, pos);
            if (near == null) return false;
            deck = deck(level, near);
            Direction.Axis axis = level.getBlockState(near).getValue(FlyDeckBlock.AXIS);
            double mid = 0;
            int n = 0;
            for (BlockPos b : deck) {
                if (!(level.getBlockState(b).getBlock() instanceof DeckBlock)) continue;
                mid += axis == Direction.Axis.X ? b.getX() : b.getZ();
                n++;
            }
            mid /= Math.max(1, n);
            double to = (axis == Direction.Axis.X ? pos.getX() : pos.getZ()) - mid;
            if (Math.abs(to) < 1) return false;
            way = Direction.fromAxisAndDirection(axis, to > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
        }
        if (deck.isEmpty() || deck.size() > BIGGEST || flying(deck) || !free(level, deck, way)) return false;
        int most = FlownDecks.MOST;
        for (BlockPos b : deck) if (level.getBlockState(b).getBlock() instanceof DeckBlock d) most = Math.min(most, d.most());
        Flight f = new Flight(level, deck, way);
        f.left = most;
        FLYING.add(f);
        level.playSound(null, pos, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 1f, 0.6f);
        level.playSound(null, pos, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.6f, 0.5f);
        return true;
    }

    private static boolean flying(Set<BlockPos> deck) {
        for (Flight f : FLYING) for (BlockPos b : deck) if (f.blocks.contains(b)) return true;
        return false;
    }

    /** The nearest deck block within {@link #CALL} of a ledge's line. */
    @Nullable
    static BlockPos nearest(ServerLevel level, BlockPos from) {
        BlockPos best = null;
        double near = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-CALL, -4, -CALL), from.offset(CALL, 4, CALL))) {
            if (!(level.getBlockState(p).getBlock() instanceof FlyDeckBlock)) continue;
            double d = p.distSqr(from);
            if (d < near) {
                near = d;
                best = p.immutable();
            }
        }
        return best;
    }

    /** A whole deck: its blocks joined side by side (one kind), and the lines or handles fixed to them. */
    static Set<BlockPos> deck(ServerLevel level, BlockPos start) {
        Set<BlockPos> out = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>(List.of(start));
        Set<BlockPos> seen = new HashSet<>(List.of(start));
        while (!open.isEmpty() && out.size() <= BIGGEST) {
            BlockPos p = open.poll();
            BlockState here = level.getBlockState(p);
            if (!(here.getBlock() instanceof DeckBlock) || here.getBlock() != level.getBlockState(start).getBlock()) continue;
            out.add(p);
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                BlockState ns = level.getBlockState(n);
                if (ns.getBlock() instanceof DeckBlock.Haul h && h.onto(ns, n).equals(p)) out.add(n.immutable());
                else if (d.getAxis() != Direction.Axis.Y && seen.add(n)) open.add(n);
            }
        }
        return out;
    }

    /** Whether every block the deck would move into is clear (or the deck's own). */
    static boolean free(ServerLevel level, Set<BlockPos> deck, Direction way) {
        for (BlockPos b : deck) {
            BlockPos to = b.relative(way);
            if (deck.contains(to)) continue;
            if (!level.getBlockState(to).isAir()) return false;
        }
        return true;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FLYING.isEmpty()) return;
        for (Iterator<Flight> it = FLYING.iterator(); it.hasNext(); ) {
            Flight f = it.next();
            if (++f.wait < STEP) continue;
            f.wait = 0;
            if (f.left-- <= 0 || !step(f)) {
                land(f);
                it.remove();
            }
        }
    }

    /** Moves the deck a block, riders with it; false when it can't. */
    static boolean step(Flight f) {
        ServerLevel level = f.level;
        for (BlockPos b : f.blocks) if (!level.isLoaded(b)) return false;
        if (!free(level, f.blocks, f.way)) return false;
        Map<BlockPos, BlockState> was = new HashMap<>();
        for (BlockPos b : f.blocks) was.put(b, level.getBlockState(b));
        // Who rides: anything standing on it.
        AABB on = null;
        for (BlockPos b : f.blocks) {
            AABB a = new AABB(b.above()).expandTowards(0, 1.5, 0);
            on = on == null ? a : on.minmax(a);
        }
        List<Entity> riders = on == null ? List.of() : level.getEntities((Entity) null, on, e -> !e.isSpectator() && !e.isPassenger());
        for (BlockPos b : f.blocks) level.setBlock(b, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        Set<BlockPos> moved = new HashSet<>();
        for (Map.Entry<BlockPos, BlockState> e : was.entrySet()) {
            BlockPos to = e.getKey().relative(f.way);
            level.setBlock(to, e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            moved.add(to);
        }
        f.blocks = moved;
        for (Entity e : riders) e.teleportTo(e.getX() + f.way.getStepX(), e.getY(), e.getZ() + f.way.getStepZ());
        BlockPos any = moved.iterator().next();
        level.playSound(null, any, SoundEvents.LADDER_STEP, SoundSource.BLOCKS, 0.5f, 0.6f + level.random.nextFloat() * 0.2f);
        return true;
    }

    /** The deck comes to rest: a thump, and its lines turn to haul it back. */
    static void land(Flight f) {
        BlockPos any = null;
        for (BlockPos b : f.blocks) {
            BlockState s = f.level.getBlockState(b);
            if (s.getBlock() instanceof DeckBlock.Haul h) f.level.setBlock(b, h.turned(s), Block.UPDATE_ALL);
            any = b;
        }
        if (any != null) f.level.playSound(null, any, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1f, 0.5f);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        FLYING.clear();
    }
}
