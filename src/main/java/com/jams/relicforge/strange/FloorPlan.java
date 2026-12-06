package com.jams.relicforge.strange;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strange side SB5, the Floor Plan: a Head drawn in chalk that moves by redrawing its floor. It draws a square room
 * round one of its players and steps into it; the chalk lines rise into walls a second later. Walk a line before it
 * rises and it scuffs out; stand still on it and it rises under you and throws you in. It can only be hurt from inside
 * a room it has closed (every wall up), so somebody is trapped in with it; crouch against a standing wall and you rub
 * its column out, which opens the room (and spoils the hits). Walls are quiet lent blocks (effect.LentBlocks), so they
 * go back by themselves whatever happens; nothing else is saved.
 */
public final class FloorPlan {
    private static final BlockState WALL = Blocks.CALCITE.defaultBlockState(), CHALK = Blocks.WHITE_CONCRETE.defaultBlockState();

    private enum State { WAITING, DRAWN, RISEN, ERASED }

    private static final class Cell {
        final int x, z;
        int base = Integer.MIN_VALUE;
        State state = State.WAITING;
        int drawnAt;
        @Nullable Entity line;
        final List<BlockPos> lent = new ArrayList<>();

        Cell(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private final DepartmentHead head;
    @Nullable private int[] room;
    private final List<Cell> cells = new ArrayList<>();
    private int drawn, gapIn = 40, standUntil, rooms;
    private final Map<UUID, Vec3> last = new HashMap<>();
    private final Map<UUID, Integer> rubbing = new HashMap<>();

    public FloorPlan(DepartmentHead head) {
        this.head = head;
    }

    public void tick(ServerLevel sl) {
        int[] a = head.arena();
        if (a == null) return;
        List<ServerPlayer> in = players(sl);
        if (room == null) {
            if (--gapIn <= 0 && !in.isEmpty()) draw(sl, a, in);
            remember(in);
            return;
        }
        int now = head.tickCount;
        // Drawing: a few cells a tick, round from the corner.
        for (int i = 0; i < StrangeBosses.DRAW_SPEED && drawn < cells.size(); i++, drawn++) {
            Cell c = cells.get(drawn);
            c.base = floor(sl, a, c.x, c.z);
            c.drawnAt = now;
            if (c.base == Integer.MIN_VALUE) {
                c.state = State.RISEN;   // nowhere to stand: something solid is already there
                continue;
            }
            c.state = State.DRAWN;
            c.line = Props.box(sl, new Vec3(c.x + 0.5, c.base + 0.01, c.z + 0.5), CHALK, 0.92f, 0.03f, 0.92f, 0);
            if (drawn % 4 == 0) sl.playSound(null, c.x + 0.5, c.base, c.z + 0.5, SoundEvents.BRUSH_GENERIC, SoundSource.HOSTILE, 0.9f, 1.3f);
        }
        boolean waiting = drawn < cells.size();
        for (Cell c : cells) {
            if (c.state == State.DRAWN) {
                if (scuffed(sl, c, in)) continue;
                if (now - c.drawnAt >= StrangeBosses.RISE_TICKS) rise(sl, c, in);
                else waiting = true;
            } else if (c.state == State.RISEN && !c.lent.isEmpty()) {
                rub(sl, c, in);
            }
        }
        if (!waiting && standUntil == 0) standUntil = now + StrangeBosses.WALL_TICKS;
        if (standUntil != 0 && now >= standUntil) fall(sl);
        remember(in);
    }

    /** Whether it can be hurt by {@code by} now: its room closed round it, and the blow from inside. */
    public boolean hits(@Nullable Entity by) {
        if (!closed() || !StrangeBosses.within(room, head.getX(), head.getZ())) return false;
        return by == null || StrangeBosses.within(room, by.getX(), by.getZ());
    }

    private boolean closed() {
        if (room == null || drawn < cells.size()) return false;
        for (Cell c : cells) if (c.state != State.RISEN) return false;
        return true;
    }

    // --- drawing and rising ------------------------------------------------------------------------

    private void draw(ServerLevel sl, int[] a, List<ServerPlayer> in) {
        ServerPlayer t = head.getTarget() instanceof ServerPlayer p && in.contains(p) ? p : in.get(head.getRandom().nextInt(in.size()));
        int side = StrangeBosses.roomSide(Seeds.combine(head.seed(), rooms++), head.stage());
        room = StrangeBosses.room(a, t.getBlockX(), t.getBlockZ(), side);
        cells.clear();
        for (int[] w : StrangeBosses.walls(room)) cells.add(new Cell(w[0], w[1]));
        drawn = 0;
        standUntil = 0;
        // It steps in across from them, a smear of chalk where it was.
        double cx = (room[0] + room[2] + 1) / 2.0, cz = (room[1] + room[3] + 1) / 2.0;
        double x = cx + (cx - t.getX()) * 0.6, z = cz + (cz - t.getZ()) * 0.6;
        x = Math.max(room[0] + 1.5, Math.min(room[2] - 0.5, x));
        z = Math.max(room[1] + 1.5, Math.min(room[3] - 0.5, z));
        int y = floor(sl, a, (int) Math.floor(x), (int) Math.floor(z));
        SceneFx.play(sl, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(head.getX(), head.getY() + 1, head.getZ()), 0.6f, 13); // was WHITE_ASH
        if (y != Integer.MIN_VALUE) head.teleportTo(x, y, z);
        sl.playSound(null, x, head.getY(), z, SoundEvents.BRUSH_GENERIC, SoundSource.HOSTILE, 1.4f, 0.8f);
    }

    /** A line rises into a wall. Whoever stood on it is thrown in, and hurt. */
    private void rise(ServerLevel sl, Cell c, List<ServerPlayer> in) {
        Props.remove(c.line);
        c.line = null;
        c.state = State.RISEN;
        double cx = (room[0] + room[2] + 1) / 2.0, cz = (room[1] + room[3] + 1) / 2.0;
        for (ServerPlayer p : in) {
            if (p.getBlockX() != c.x || p.getBlockZ() != c.z || Math.abs(p.getY() - c.base) > 1.5) continue;
            double dx = cx - (c.x + 0.5), dz = cz - (c.z + 0.5), len = Math.max(1e-3, Math.hypot(dx, dz));
            p.teleportTo(c.x + 0.5 + dx / len * 1.2, p.getY(), c.z + 0.5 + dz / len * 1.2);
            p.hurt(head.damageSources().mobAttack(head), (float) (head.getAttributeValue(Attributes.ATTACK_DAMAGE) * StrangeBosses.RISE_SHARE));
        }
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + StrangeBosses.WALL_TICKS + 40;
        for (int k = 0; k < StrangeBosses.WALL_HEIGHT; k++) {
            BlockPos b = new BlockPos(c.x, c.base + k, c.z);
            if (!sl.getBlockState(b).isAir() || lent.lent(b)) break;
            lent.lendQuietly(sl, b, WALL, due);
            c.lent.add(b);
        }
        if (Math.floorMod(c.x + c.z, 3) == 0) sl.playSound(null, c.x + 0.5, c.base, c.z + 0.5, SoundEvents.CALCITE_PLACE, SoundSource.HOSTILE, 1.0f, 0.7f);
    }

    /** A line walked over (not stood on) before it rises scuffs out. */
    private boolean scuffed(ServerLevel sl, Cell c, List<ServerPlayer> in) {
        for (ServerPlayer p : in) {
            if (p.getBlockX() != c.x || p.getBlockZ() != c.z || Math.abs(p.getY() - c.base) > 1.5) continue;
            Vec3 was = last.get(p.getUUID());
            if (was == null || Math.hypot(p.getX() - was.x, p.getZ() - was.z) < 0.08) continue;
            Props.remove(c.line);
            c.line = null;
            c.state = State.ERASED;
            SceneFx.play(sl, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(c.x + 0.5, c.base + 0.1, c.z + 0.5), 0.45f, 4); // was WHITE_ASH
            sl.playSound(null, c.x + 0.5, c.base, c.z + 0.5, SoundEvents.BRUSH_SAND, SoundSource.HOSTILE, 0.8f, 1.2f);
            return true;
        }
        return false;
    }

    /** Someone crouched against a standing wall rubs its column out. */
    private void rub(ServerLevel sl, Cell c, List<ServerPlayer> in) {
        for (ServerPlayer p : in) {
            if (!p.isCrouching() || Math.hypot(p.getX() - (c.x + 0.5), p.getZ() - (c.z + 0.5)) > 1.3) continue;
            int t = rubbing.merge(p.getUUID(), 1, Integer::sum);
            if (t % 4 == 0) SceneFx.play(sl, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(c.x + 0.5, c.base + 1, c.z + 0.5), 0.45f, 2); // was WHITE_ASH
            if (t < StrangeBosses.RUB_TICKS) return;
            rubbing.remove(p.getUUID());
            for (BlockPos b : c.lent) LentBlocks.get(sl).giveBackNow(sl, b);
            c.lent.clear();
            c.state = State.ERASED;
            sl.playSound(null, c.x + 0.5, c.base + 1, c.z + 0.5, SoundEvents.BRUSH_SAND_COMPLETED, SoundSource.HOSTILE, 1.2f, 0.9f);
            return;
        }
    }

    private void fall(ServerLevel sl) {
        clear(sl);
        gapIn = StrangeBosses.drawGap(head.stage());
    }

    // --- helpers ---------------------------------------------------------------------------------

    /** The lowest standing place (air over something solid) in the room's height at {@code x, z}, or MIN_VALUE. */
    private static int floor(ServerLevel sl, int[] a, int x, int z) {
        for (int y = a[1]; y < a[4]; y++) {
            BlockPos b = new BlockPos(x, y, z);
            if (sl.getBlockState(b).isAir() && !sl.getBlockState(b.below()).isAir()) return y;
        }
        return Integer.MIN_VALUE;
    }

    private void remember(List<ServerPlayer> in) {
        last.clear();
        for (ServerPlayer p : in) last.put(p.getUUID(), p.position());
        rubbing.keySet().removeIf(u -> {
            for (ServerPlayer p : in) if (p.getUUID().equals(u)) return !p.isCrouching();
            return true;
        });
    }

    private List<ServerPlayer> players(ServerLevel sl) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && head.inRoom(p, 0)) out.add(p);
        return out;
    }

    /** Its lines rubbed away and its walls given back (a fall, a reset, its end). */
    public void clear(ServerLevel sl) {
        for (Cell c : cells) {
            Props.remove(c.line);
            for (BlockPos b : c.lent) LentBlocks.get(sl).giveBackNow(sl, b);
        }
        cells.clear();
        room = null;
        drawn = 0;
        standUntil = 0;
    }
}
