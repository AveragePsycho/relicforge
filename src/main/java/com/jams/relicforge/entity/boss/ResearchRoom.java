package com.jams.relicforge.entity.boss;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.SecurityMoves;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.secret.DefenderBodies;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.secret.ResearchFloor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Head of Security's moves in the Research Floor's Security hall (plan 3). Lockdown (its signature): the klaxon, red
 * lines on the floor, and bars slam down along them, cutting the hall into pens with one gap in each line; whoever stands
 * on a line when it drops is caught. Sweep: a searchlight follows its quarry, locks, and burns down the cone (the hall's
 * pillars are cover). Arc: the coils charge and lightning jumps between everyone standing close together (spread out).
 * Suppress: the turret pod tracks you down a red lane and fires a burst; anyone out of sight when a round goes isn't hit.
 * Deploy: the beacon calls defenders out of the hall's docks to fight with it. Its stages strip the hall: the turrets'
 * iron, the alarm lamps, the floodlights, then the monitor screens and the red floor grid; all of it is put back when
 * it's let go.
 */
public final class ResearchRoom implements RoomMoves {
    private static final int RED = 0xE0261A, LIGHT = 0xDDEEFF, ARC = 0x66CCFF, AMBER = 0xFFB020;

    /** Lockdown: how long the bars stand, the gap left in each line, how high they reach. */
    static final int LOCK_TICKS = 160, LOCK_GAP = 3, LOCK_HEIGHT = 3;
    /** Sweep: the cone, and when it stops following. */
    static final int SWEEP_TELL = 30, SWEEP_LOCK = 10;
    static final double SWEEP_RANGE = 26, SWEEP_HALF = 32;
    /** Arc: how close counts as close (the lightning jumps), what each jump adds. */
    static final double ARC_LINK = 4.5, ARC_SCALE = 0.55, ARC_JUMP = 0.45;
    /** Suppress: rounds in the burst, ticks between them, each round's share of its blow. */
    static final int ROUNDS = 5, ROUND_GAP = 4;
    static final double ROUND_SCALE = 0.32;

    private static final class State {
        int tell;
        Vec3 sweep;
        final List<int[]> lines = new ArrayList<>();
        UUID suppressing;
        int rounds, roundIn;
        final List<UUID> deployed = new ArrayList<>();
    }

    private final Map<DepartmentHead, State> states = new WeakHashMap<>();

    private State state(DepartmentHead h) {
        return states.computeIfAbsent(h, k -> new State());
    }

    // --- the room ---------------------------------------------------------------------------------

    @Override
    public boolean madeOf(String part, BlockState s) {
        return switch (BossSheet.id(part)) {
            case "turret_pod", "blast_shutter" -> s.is(Blocks.IRON_BLOCK);
            case "alarm_beacon" -> s.is(Blocks.REDSTONE_LAMP);
            case "searchlight" -> s.is(Blocks.SEA_LANTERN);
            case "arc_coils" -> s.is(Blocks.LIGHT_BLUE_STAINED_GLASS) || s.is(Blocks.RED_STAINED_GLASS);
            default -> false;
        };
    }

    @Override
    public BlockState stripped(ServerLevel sl, BlockPos pos, BlockState was) {
        return Blocks.GRAY_CONCRETE.defaultBlockState();
    }

    @Override
    public void gone(DepartmentHead h, ServerLevel sl) {
        states.remove(h);
        // The hall as the plan has it: its lamps, lights, screens and iron back, the bars gone.
        ResearchFloor.restore(sl, ResearchPlan.PLAN.hall);
    }

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case SecurityMoves.LOCKDOWN -> 40;
            case SecurityMoves.SWEEP -> SWEEP_TELL;
            case SecurityMoves.ARC -> 28;
            case SecurityMoves.DEPLOY -> 30;
            default -> 20;
        };
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        double d = h.distanceTo(target);
        return switch (move) {
            case SecurityMoves.SWEEP -> d <= SWEEP_RANGE;
            case SecurityMoves.SUPPRESS -> d <= 30 && h.hasLineOfSight(target);
            case SecurityMoves.DEPLOY -> h.arena() != null && alive(h, h.level() instanceof ServerLevel sl ? sl : null) < 2 + h.stage() / 2;
            default -> d <= 28;
        };
    }

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        State st = states.get(h);
        if (st == null || st.rounds <= 0) return;
        if (--st.roundIn > 0) return;
        st.roundIn = ROUND_GAP;
        st.rounds--;
        if (st.suppressing != null && sl.getEntity(st.suppressing) instanceof LivingEntity t && t.isAlive()) round(h, sl, t);
    }

    // --- tells ------------------------------------------------------------------------------------

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell = 0;
        LivingEntity t = h.getTarget();
        switch (move) {
            case SecurityMoves.LOCKDOWN -> {
                pickLines(h, sl, st, t);
                int slot = 10;
                double fy = floorY(h);
                for (int[] l : st.lines) {
                    // Each line as two walls either side of its gap.
                    Vec3 a = new Vec3(l[0] + 0.5, fy, l[1] + 0.5), b = new Vec3(l[2] + 0.5, fy, l[3] + 0.5);
                    Vec3 g0 = new Vec3(l[4] + 0.5, fy, l[5] + 0.5), g1 = new Vec3(l[6] + 0.5, fy, l[7] + 0.5);
                    Tells.wall(h, slot++, a, g0, LOCK_HEIGHT, RED, tellTicks(move));
                    Tells.wall(h, slot++, g1, b, LOCK_HEIGHT, RED, tellTicks(move));
                }
                Tells.cue(h, "research.lockdown");
            }
            case SecurityMoves.SWEEP -> {
                st.sweep = null;
                if (t != null) Tells.coneAt(h, Tells.MAIN, t, SWEEP_RANGE, SWEEP_HALF, LIGHT, SWEEP_TELL);
                Tells.cue(h, "research.sweep");
            }
            case SecurityMoves.ARC -> {
                int slot = 10;
                for (Player p : players(h, sl)) Tells.ringOn(h, slot++, p, Double.NaN, ARC_LINK, ARC, tellTicks(move));
                Tells.aura(h, Tells.SECOND, 2.5, ARC, tellTicks(move));
                Tells.cue(h, "research.arc");
            }
            case SecurityMoves.SUPPRESS -> {
                if (t != null) Tells.lane(h, Tells.MAIN, h.getEyePosition(), t.getEyePosition(), 0.6, RED, tellTicks(move));
                Tells.cue(h, "research.suppress");
            }
            case SecurityMoves.DEPLOY -> {
                int slot = 10;
                for (ResearchPlan.Dock d : securityDocks()) Tells.ring(h, slot++, dockAt(d), 1.5, AMBER, tellTicks(move));
                Tells.cue(h, "research.deploy");
            }
            default -> {}
        }
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell++;
        LivingEntity t = h.getTarget();
        switch (move) {
            case SecurityMoves.SWEEP -> {
                if (st.tell <= SWEEP_TELL - SWEEP_LOCK && t != null) {
                    h.getLookControl().setLookAt(t, 30, 30);
                    st.sweep = flat(t.position().subtract(h.position()));
                }
                if (st.sweep != null && st.tell == SWEEP_TELL - SWEEP_LOCK + 1)
                    Tells.cone(h, Tells.MAIN, h.position(), st.sweep, SWEEP_RANGE, SWEEP_HALF, RED, SWEEP_LOCK);
                if (st.sweep != null && st.tell % 3 == 0) beam(sl, h, st.sweep, false);
            }
            case SecurityMoves.ARC -> {
                if (st.tell % 3 == 0) SceneFx.play(sl, SceneVerb.FLICKER, SceneLook.SPECIMEN, new Vec3(h.getX(), h.getY(0.7), h.getZ()), 1.2f, 2); // was ELECTRIC_SPARK
            }
            case SecurityMoves.SUPPRESS -> {
                if (t != null) h.getLookControl().setLookAt(t, 30, 30);
                Vec3 eye = h.getEyePosition().add(h.getLookAngle().scale(1.2));
                if (st.tell % 2 == 0) SceneFx.tint(sl, 0xFF2618, SceneVerb.FLICKER, SceneLook.SPECIMEN, eye, 0.2f, 1); // was LENS
            }
            case SecurityMoves.LOCKDOWN -> {
                if (st.tell % 10 == 0) for (int[] l : st.lines)
                    SceneFx.tint(sl, 0xFF2618, SceneVerb.TRAIL, SceneLook.SPECIMEN, new Vec3((l[0] + l[2]) / 2.0 + 0.5, floorY(h) + 0.1, (l[1] + l[3]) / 2.0 + 0.5), (float) Math.max(0.2, Math.max(Math.abs(l[2] - l[0]) / 3.0, Math.abs(l[3] - l[1]) / 3.0) * 1.5), 10); // was LENS
            }
            default -> {}
        }
    }

    // --- landing ----------------------------------------------------------------------------------

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        State st = state(h);
        switch (move) {
            case SecurityMoves.LOCKDOWN -> lockdown(h, sl, st);
            case SecurityMoves.SWEEP -> sweep(h, sl, st, target);
            case SecurityMoves.ARC -> arc(h, sl);
            case SecurityMoves.SUPPRESS -> {
                st.suppressing = target.getUUID();
                st.rounds = ROUNDS;
                st.roundIn = 1;
            }
            case SecurityMoves.DEPLOY -> deploy(h, sl, st);
            default -> {}
        }
    }

    /**
     * The lines: one along the hall through its quarry's x and one across through its z (and from the second stage a
     * third beside the first), each with a gap somewhere away from where the quarry stands. A line is {x0, z0, x1, z1,
     * gap start x, z, gap end x, z}.
     */
    private static void pickLines(DepartmentHead h, ServerLevel sl, State st, LivingEntity t) {
        st.lines.clear();
        int[] a = h.arena();
        if (a == null) return;
        Vec3 at = t != null ? t.position() : h.position();
        int tx = Math.max(a[0] + 2, Math.min(a[3] - 2, (int) Math.floor(at.x)));
        int tz = Math.max(a[2] + 2, Math.min(a[5] - 2, (int) Math.floor(at.z)));
        var r = sl.getRandom();
        st.lines.add(line(true, tx, a[2] + 1, a[5] - 1, tz, r));
        st.lines.add(line(false, tz, a[0] + 1, a[3] - 1, tx, r));
        if (h.stage() >= 2) {
            int x2 = tx + (tx - a[0] > a[3] - tx ? -7 : 7);
            if (x2 > a[0] + 1 && x2 < a[3] - 1) st.lines.add(line(true, x2, a[2] + 1, a[5] - 1, tz, r));
        }
    }

    /** A line along z at x = {@code at} ({@code alongZ}) or along x at z = {@code at}, from {@code lo} to {@code hi}. */
    private static int[] line(boolean alongZ, int at, int lo, int hi, int avoid, net.minecraft.util.RandomSource r) {
        int gap;
        int tries = 0;
        do gap = lo + r.nextInt(Math.max(1, hi - lo - LOCK_GAP + 2));
        while (gap <= avoid + 1 && gap + LOCK_GAP >= avoid - 1 && ++tries < 8);
        int g1 = Math.min(hi, gap + LOCK_GAP - 1);
        return alongZ ? new int[] {at, lo, at, hi, at, gap, at, g1} : new int[] {lo, at, hi, at, gap, at, g1, at};
    }

    private static void lockdown(DepartmentHead h, ServerLevel sl, State st) {
        int[] a = h.arena();
        if (a == null) return;
        int fy = a[1] + 1;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + LOCK_TICKS + 20L * h.stage();
        float dmg = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.8);
        List<LivingEntity> caught = new ArrayList<>();
        for (int[] l : st.lines) {
            boolean alongZ = l[0] == l[2];
            int lo = alongZ ? l[1] : l[0], hi = alongZ ? l[3] : l[2], g0 = alongZ ? l[5] : l[4], g1 = alongZ ? l[7] : l[6];
            for (int i = lo; i <= hi; i++) {
                if (i >= g0 && i <= g1) continue;
                for (int y = fy; y < fy + LOCK_HEIGHT; y++) {
                    BlockPos p = alongZ ? new BlockPos(l[0], y, i) : new BlockPos(i, y, l[1]);
                    if (!sl.isLoaded(p) || !sl.getBlockState(p).isAir()) continue;
                    List<LivingEntity> in = sl.getEntitiesOfClass(LivingEntity.class, new AABB(p), e -> e.isAlive() && e != h && !h.spares(e));
                    if (!in.isEmpty()) {
                        for (LivingEntity e : in) if (!caught.contains(e)) caught.add(e);
                        continue;
                    }
                    BlockState bars = Block.updateFromNeighbourShapes(Blocks.IRON_BARS.defaultBlockState(), sl, p);
                    lent.lend(sl, p, bars, due);
                }
            }
        }
        for (LivingEntity e : caught) {
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.hurt(sl.damageSources().mobAttack(h), dmg)) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2));
                Tells.impact(h, e.position(), 1.5, RED, 0.35);
            }
        }
        Tells.cue(h, "research.lockdown_land");
        st.lines.clear();
    }

    private static void sweep(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        Vec3 dir = st.sweep != null ? st.sweep : flat(target.position().subtract(h.position()));
        double cos = Math.cos(Math.toRadians(SWEEP_HALF));
        float dmg = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.9);
        for (Player p : players(h, sl)) {
            Vec3 to = p.position().subtract(h.position());
            double d = to.length();
            if (d > SWEEP_RANGE || d < 0.01 || flat(to).dot(dir) < cos || !h.hasLineOfSight(p)) continue;
            if (p.hurt(sl.damageSources().mobAttack(h), dmg)) {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), h);
                p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0), h);
            }
        }
        beam(sl, h, dir, true);
        Tells.cue(h, "research.sweep_land");
        st.sweep = null;
    }

    /** Lightning to everyone in the hall; it jumps between those standing close, and each jump adds to both. */
    private static void arc(DepartmentHead h, ServerLevel sl) {
        List<Player> ps = players(h, sl);
        double atk = h.getAttributeValue(Attributes.ATTACK_DAMAGE);
        Vec3 from = new Vec3(h.getX(), h.getY(0.8), h.getZ());
        for (Player p : ps) {
            int links = 0;
            for (Player o : ps) if (o != p && o.distanceTo(p) <= ARC_LINK) {
                links++;
                sparks(sl, p.getBoundingBox().getCenter(), o.getBoundingBox().getCenter());
            }
            sparks(sl, from, p.getBoundingBox().getCenter());
            p.hurt(sl.damageSources().lightningBolt(), (float) (atk * (ARC_SCALE + ARC_JUMP * links)));
        }
        Tells.impact(h, h.position(), 3, ARC, 0.3);
        Tells.cue(h, "research.arc_land");
    }

    /** One round of the burst: a line of sparks, and a hit if it's still in sight. */
    private static void round(DepartmentHead h, ServerLevel sl, LivingEntity t) {
        Vec3 eye = h.getEyePosition();
        Vec3 to = t.getBoundingBox().getCenter().add((sl.getRandom().nextDouble() - 0.5) * 0.6, 0, (sl.getRandom().nextDouble() - 0.5) * 0.6);
        HitResult hit = sl.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, h));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
        sparks(sl, eye, end);
        Tells.cue(sl, eye, "research.suppress_shot", 0.8f, 1f);
        if (hit.getType() != HitResult.Type.MISS) {
            SceneFx.play(sl, SceneVerb.SPARKS, SceneLook.SPECIMEN, end, 0.2f, 1); // was CRIT
            return;
        }
        if (t instanceof Player p && (p.isCreative() || p.isSpectator())) return;
        t.invulnerableTime = 0;   // a burst, not one blow
        t.hurt(sl.damageSources().mobAttack(h), (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * ROUND_SCALE));
    }

    /** Out of the hall's docks: two defenders (three from the second stage), fighting with it. */
    private void deploy(DepartmentHead h, ServerLevel sl, State st) {
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return;
        List<ResearchPlan.Dock> docks = securityDocks();
        int want = Math.min(docks.size(), 2 + h.stage() / 2 - alive(h, sl));
        for (int i = 0, made = 0; i < docks.size() && made < want; i++) {
            ResearchPlan.Dock d = docks.get((i + sl.getRandom().nextInt(docks.size())) % docks.size());
            DefenderBodies.Role role = sl.getRandom().nextBoolean() ? DefenderBodies.Role.SENTINEL : DefenderBodies.Role.SEEKER;
            BodyGenome g = DefenderBodies.body(pool, role, sl.getRandom().nextLong());
            Vec3 at = dockAt(d);
            Facsimile f = h.lesser(sl, at, g);
            if (f == null) continue;
            made++;
            st.deployed.add(f.getUUID());
            SceneFx.play(sl, SceneVerb.FLICKER, SceneLook.SPECIMEN, new Vec3(at.x, at.y + 1, at.z), 0.45f, 5); // was ELECTRIC_SPARK
        }
        Tells.cue(h, "research.deploy_land");
    }

    private int alive(DepartmentHead h, ServerLevel sl) {
        State st = states.get(h);
        if (st == null || sl == null) return 0;
        st.deployed.removeIf(id -> !(sl.getEntity(id) instanceof Facsimile f) || !f.isAlive());
        return st.deployed.size();
    }

    // --- helpers ----------------------------------------------------------------------------------

    private static List<ResearchPlan.Dock> securityDocks() {
        List<ResearchPlan.Dock> out = new ArrayList<>();
        for (ResearchPlan.Dock d : ResearchPlan.PLAN.docks) if (d.zone().equals("security")) out.add(d);
        return out;
    }

    private static Vec3 dockAt(ResearchPlan.Dock d) {
        return Vec3.atBottomCenterOf(ResearchFloor.ORIGIN.offset(d.x(), d.y(), d.z()));
    }

    private static List<Player> players(DepartmentHead h, ServerLevel sl) {
        int[] a = h.arena();
        AABB box = a == null ? h.getBoundingBox().inflate(28) : new AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1);
        return sl.getEntitiesOfClass(Player.class, box, p -> p.isAlive() && !p.isCreative() && !p.isSpectator());
    }

    private static double floorY(DepartmentHead h) {
        int[] a = h.arena();
        return a == null ? h.getY() : a[1] + 1.02;
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : f.normalize();
    }

    /** Its sweep down {@code dir}: motes along it while aiming (was END_ROD), a flash at the eye when it fires (was FLASH). */
    private static void beam(ServerLevel sl, DepartmentHead h, Vec3 dir, boolean fired) {
        Vec3 from = h.getEyePosition(), to = from.add(dir.scale(SWEEP_RANGE)).add(0, -SWEEP_RANGE * 0.04, 0);
        SceneFx.play(sl, SceneVerb.TRAIL, SceneLook.SPECIMEN, from.add(dir.scale(2)), to, 0.3f, fired ? 8 : 2);
        if (fired) SceneFx.play(sl, SceneVerb.FLICKER, SceneLook.SPECIMEN, from, 1f, 4);
    }

    /** A thin arc from a to b (was ELECTRIC_SPARK at every half block). */
    private static void sparks(ServerLevel sl, Vec3 a, Vec3 b) {
        SceneFx.play(sl, SceneVerb.TRAIL, SceneLook.SPECIMEN, a, b, 0.2f, 3);
    }
}
