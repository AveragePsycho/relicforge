package com.jams.relicforge.strange;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses;
import com.jams.relicforge.core.fight.FightRead;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Strange side SB4, the Night Shift: one room fought at two hours. A glass wall (quiet lent blocks) splits its arena
 * across the middle; the Head works the day half, its night body (tinted, no bar of its own) the night half, each with
 * the room's own moves. A blow on either doesn't land then: it shows up on the other body {@link
 * StrangeBosses#WOUND_DELAY} later (a flinch, a red burst, the bar drops). Hazards cross the other way: each body marks a
 * ring on its own side of the glass, the mirror of where someone across it stands, and the hit lands over there. Crouch
 * against the glass a couple of seconds and you step through to the other half (how a Crew splits). Alone, the glass
 * moves you to the other half every {@link StrangeBosses#SWAP_TICKS}. Held by the day Head; never saved (the
 * glass goes back by itself).
 */
public final class NightShift {
    private record Wound(float amount, @Nullable UUID by, int due, boolean onNight) {}

    private static final class Hazard {
        final Vec3 tell, land;
        final boolean fromNight;
        int left = StrangeBosses.HAZARD_TELL;

        Hazard(Vec3 tell, Vec3 land, boolean fromNight) {
            this.tell = tell;
            this.land = land;
            this.fromNight = fromNight;
        }
    }

    private final DepartmentHead head;
    private final List<BlockPos> glass = new ArrayList<>();
    private final List<Wound> wounds = new ArrayList<>();
    private final List<Hazard> hazards = new ArrayList<>();
    private final java.util.Map<UUID, Integer> through = new java.util.HashMap<>();
    private int glassFor, dayIn = 60, nightIn = 100, swapIn = StrangeBosses.SWAP_TICKS;

    public NightShift(DepartmentHead head) {
        this.head = head;
    }

    public void tick(ServerLevel sl) {
        int[] a = head.arena();
        if (a == null) return;
        int[] g = StrangeBosses.glass(a);
        if (--glassFor <= 0) raiseGlass(sl, a, g);
        DepartmentHead night = head.nightBody(sl);
        int now = head.tickCount;
        // Wounds come due on the other body.
        for (Iterator<Wound> it = wounds.iterator(); it.hasNext(); ) {
            Wound w = it.next();
            if (now < w.due) continue;
            it.remove();
            land(sl, w, night);
            if (!head.isAlive()) return;
        }
        List<ServerPlayer> in = players(sl);
        // Hazards: each body marks the mirror of someone across the glass.
        if (--dayIn <= 0) {
            dayIn = StrangeBosses.hazardGap(head.stage());
            mark(sl, g, in, head, false);
        }
        if (night != null && --nightIn <= 0) {
            nightIn = StrangeBosses.hazardGap(head.stage());
            mark(sl, g, in, night, true);
        }
        hazards(sl);
        // Alone: the glass swaps your half.
        if (in.size() == 1 && --swapIn <= 0) {
            swapIn = StrangeBosses.SWAP_TICKS;
            swap(sl, a, g, in.get(0));
        }
        // Anyone crouched against the glass a while steps through it (how a Crew splits).
        for (ServerPlayer p : in) {
            double v = g[0] == 0 ? p.getX() : p.getZ(), off = Math.min(Math.abs(v - g[1]), Math.abs(v - (g[1] + 1)));
            if (!p.isCrouching() || off > 0.9) {
                through.remove(p.getUUID());
                continue;
            }
            int t = through.merge(p.getUUID(), 1, Integer::sum);
            if (t % 6 == 0) sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GLASS_HIT, SoundSource.HOSTILE, 0.6f, 1.5f);
            if (t >= StrangeBosses.THROUGH_TICKS) {
                through.remove(p.getUUID());
                swap(sl, a, g, p);
            }
        }
    }

    /** A blow on {@code onBody} (the Head or its night body), held for later on the other. */
    public void wound(float amount, @Nullable UUID by, boolean onNight) {
        if (amount > 0) wounds.add(new Wound(amount, by, head.tickCount + StrangeBosses.WOUND_DELAY, onNight));
    }

    private void land(ServerLevel sl, Wound w, @Nullable DepartmentHead night) {
        DepartmentHead shows = w.onNight || night == null ? head : night;
        SceneFx.play(sl, SceneVerb.SPARKS, SceneLook.HOUSE_INK, new Vec3(shows.getX(), shows.getY() + shows.getBbHeight() * 0.6, shows.getZ()), 0.45f, 3); // was DAMAGE_INDICATOR
        sl.playSound(null, shows.getX(), shows.getY(), shows.getZ(), SoundEvents.GLASS_HIT, SoundSource.HOSTILE, 1.4f, 0.6f);
        sl.getChunkSource().broadcast(shows, new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(shows));   // the flinch
        head.woundLands(sl, w.amount, w.by);
    }

    private void mark(ServerLevel sl, int[] g, List<ServerPlayer> in, DepartmentHead body, boolean fromNight) {
        int side = StrangeBosses.half(g, body.getX(), body.getZ());
        List<ServerPlayer> across = new ArrayList<>();
        for (ServerPlayer p : in) {
            int h = StrangeBosses.half(g, p.getX(), p.getZ());
            if (h != -1 && side != -1 && h != side) across.add(p);
        }
        if (across.isEmpty()) return;
        ServerPlayer p = across.get(head.getRandom().nextInt(across.size()));
        double[] m = StrangeBosses.mirror(g, p.getX(), p.getZ());
        hazards.add(new Hazard(new Vec3(m[0], p.getY(), m[1]), p.position(), fromNight));
        sl.playSound(null, m[0], p.getY(), m[1], fromNight ? com.jams.relicforge.secret.BuildingSounds.CHIME : com.jams.relicforge.secret.BuildingSounds.TOLL, SoundSource.HOSTILE, 1.2f, fromNight ? 0.5f : 1.4f);
    }

    private void hazards(ServerLevel sl) {
        double dmg = head.getAttributeValue(Attributes.ATTACK_DAMAGE) * StrangeBosses.HAZARD_SHARE;
        for (Iterator<Hazard> it = hazards.iterator(); it.hasNext(); ) {
            Hazard h = it.next();
            SceneLook look = h.fromNight ? SceneLook.HOUSE_INK : SceneLook.PIPE_HEAT;
            if (--h.left > 0) {
                if (h.left % 3 == 0) ring(sl, h.tell, look);
                continue;
            }
            it.remove();
            ring(sl, h.land, look);
            SceneFx.play(sl, h.fromNight ? SceneVerb.SEEP : SceneVerb.SPARKS, look, new Vec3(h.land.x, h.land.y + 0.2, h.land.z), 1.2f, 7); // was SCULK_SOUL / LAVA
            sl.playSound(null, h.land.x, h.land.y, h.land.z, h.fromNight ? com.jams.relicforge.secret.BuildingSounds.SHRIEK : SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 1.4f, 0.8f);
            for (ServerPlayer p : players(sl))
                if (p.position().distanceTo(h.land) < StrangeBosses.HAZARD_REACH) p.hurt(head.damageSources().mobAttack(head), (float) dmg);
        }
    }

    /** The hazard's edge: one ring cue (was sixteen flames round it). */
    private static void ring(ServerLevel sl, Vec3 at, SceneLook look) {
        SceneFx.play(sl, SceneVerb.RING, look, new Vec3(at.x, at.y + 0.1, at.z), (float) StrangeBosses.HAZARD_REACH, 2);
    }

    private void swap(ServerLevel sl, int[] a, int[] g, ServerPlayer p) {
        double[] m = StrangeBosses.mirror(g, p.getX(), p.getZ());
        // Right against the pane, the mirror is the pane itself: a step further on.
        if (StrangeBosses.half(g, m[0], m[1]) == -1 || Math.abs((g[0] == 0 ? m[0] : m[1]) - (g[1] + 0.5)) < 1.2) {
            double side = (g[0] == 0 ? m[0] : m[1]) >= g[1] + 0.5 ? 1 : -1;
            if (g[0] == 0) m[0] = g[1] + 0.5 + side * 1.4;
            else m[1] = g[1] + 0.5 + side * 1.4;
        }
        BlockPos to = null;
        for (int y = a[1]; y < a[4] && to == null; y++) {
            BlockPos b = BlockPos.containing(m[0], y, m[1]);
            if (sl.getBlockState(b).isAir() && sl.getBlockState(b.above()).isAir() && !sl.getBlockState(b.below()).isAir()) to = b;
        }
        if (to == null) return;
        SceneFx.play(sl, SceneVerb.SWIRL, SceneLook.HOUSE_INK, new Vec3(p.getX(), p.getY() + 1, p.getZ()), 0.45f, 10); // was REVERSE_PORTAL
        p.teleportTo(m[0], to.getY(), m[1]);
        sl.playSound(null, m[0], to.getY(), m[1], SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.0f, 1.6f);
    }

    // --- the glass ---------------------------------------------------------------------------------

    private void raiseGlass(ServerLevel sl, int[] a, int[] g) {
        glassFor = 1200;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + 2400;
        // Nobody is sealed into the pane: anyone standing in its line steps off it, to the nearer side.
        var box = new net.minecraft.world.phys.AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1);
        for (var e : sl.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box)) {
            if (StrangeBosses.half(g, e.getX(), e.getZ()) != -1) continue;
            double v = g[0] == 0 ? e.getX() : e.getZ(), step = v - g[1] < 0.5 ? g[1] - 0.6 - v : g[1] + 1.6 - v;
            if (g[0] == 0) e.teleportTo(e.getX() + step, e.getY(), e.getZ());
            else e.teleportTo(e.getX(), e.getY(), e.getZ() + step);
        }
        boolean first = glass.isEmpty();
        int from = g[0] == 0 ? a[2] : a[0], to = g[0] == 0 ? a[5] : a[3];
        for (int i = from; i <= to; i++) {
            for (int y = a[1]; y <= a[4]; y++) {
                BlockPos b = g[0] == 0 ? new BlockPos(g[1], y, i) : new BlockPos(i, y, g[1]);
                boolean ours = glass.contains(b);
                if (!ours && !sl.getBlockState(b).isAir()) continue;
                lent.lendQuietly(sl, b, Blocks.GLASS.defaultBlockState(), due);
                if (!ours) glass.add(b);
            }
        }
        if (first) sl.playSound(null, head.getX(), head.getY(), head.getZ(), SoundEvents.GLASS_PLACE, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    private List<ServerPlayer> players(ServerLevel sl) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && head.inRoom(p, 0)) out.add(p);
        return out;
    }

    /** The glass given back and every held wound and hazard dropped (a reset, its end). */
    public void clear(ServerLevel sl) {
        for (BlockPos b : glass) LentBlocks.get(sl).giveBackNow(sl, b);
        glass.clear();
        glassFor = 0;
        wounds.clear();
        hazards.clear();
    }

    /** The lowest a held wound may take it now (its stage line), as the fight reader holds any blow. */
    public static double floor(DepartmentHead h) {
        return FightRead.gateFloor(h.getMaxHealth(), h.stage(), h.mutating(), com.jams.relicforge.core.facsimile.Mutant.THRESHOLDS);
    }
}
