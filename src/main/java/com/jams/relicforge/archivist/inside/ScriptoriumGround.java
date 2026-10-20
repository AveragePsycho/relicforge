package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.inside.cells.Cell;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Fold;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Gate;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Leaf;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Pages;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;

import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;

/**
 * Ring three's ground at work (blight/archivist-inside-design.md G3A), on the rings' shared clock, as
 * {@link ScriptoriumPlan} draws it: the ink's tide rising in the gutters (warned, then deep: it drags and bites), the
 * blotted words written back and erased again by turns (fading first; whoever stands on one as it goes drops to ring
 * two), the folding leaves lifting into a ramp and a wall and lying down again (riders carried, the rest tipped back onto
 * the page, nobody left inside a block), the quill thicket (slow underfoot; cells in it hide), and the seal gates, poured
 * open for good. Each change of the ground is redrawn through {@link InsideWork} from the live view; every sight is a
 * Lodestone cue ({@link InsideCues}).
 */
final class ScriptoriumGround {
    private ScriptoriumGround() {}

    /** How far off a player sees the ground stir. */
    static final double SEE = 72;
    /** How long after a leaf moves its riders are watched (its blocks go down a slice a tick). */
    static final int WATCH = 60;

    private static final int D = ScriptoriumPlan.DISTRICTS;
    /** What each district last showed, -1 before the first look: ink deep (0/1), blots written back (a bit a set), leaf pose. */
    private static final int[] INK = new int[D], BLOTS = new int[D], FOLDS = new int[D];
    /** The server tick each district's leaves last moved. */
    private static final int[] MOVED = new int[D];

    static {
        clear();
    }

    static void clear() {
        Arrays.fill(INK, -1);
        Arrays.fill(BLOTS, -1);
        Arrays.fill(FOLDS, -1);
        Arrays.fill(MOVED, -WATCH * 2);
    }

    /** A tick of ring three's ground (only while anyone is inside; its clock stands still otherwise). */
    static void tick(ServerLevel level, InsideState s, List<ServerPlayer> three) {
        long t = s.time;
        int now = level.getServer().getTickCount();
        for (int d = 0; d < D; d++) {
            Pages P = ScriptoriumPlan.pages(d);
            ink(level, P, d, t, three);
            blots(level, P, d, t, three);
            folds(level, P, d, t, now, three);
        }
        for (ServerPlayer p : three) underfoot(level, s, p, t, now);
        if (t % 20 == 0) hide(level, three);
    }

    // ---- the ink's tide ---------------------------------------------------------------------------------------------

    static void ink(ServerLevel level, Pages P, int d, long t, List<ServerPlayer> three) {
        if (P.inks.isEmpty()) return;
        int deep = ScriptoriumPlan.inkDeep(d, t) ? 1 : 0;
        if (INK[d] != -1 && INK[d] != deep) {
            for (Obstacle o : P.inks) InsideWork.restampThreeBox(level, d, o.l0(), o.z0(), o.l1(), o.z1(), FLOOR - 1, FLOOR + 1);
            for (ServerPlayer p : in(three, d)) {
                if (deep == 1) level.playSound(null, p.blockPosition(), SoundEvents.BUCKET_FILL, SoundSource.HOSTILE, 1.6f, 0.4f);
                else level.playSound(null, p.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.HOSTILE, 1.2f, 0.5f);
            }
        }
        INK[d] = deep;
        boolean rising = ScriptoriumPlan.inkRising(d, t);
        if (rising && ScriptoriumPlan.inkRising(d, t - 1) != rising) {
            for (ServerPlayer p : in(three, d)) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.ink_rising"), true);
                level.playSound(null, p.blockPosition(), SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.HOSTILE, 1.5f, 0.6f);
            }
        }
        if (!(rising && t % 5 == 0) && !(deep == 1 && t % 10 == 0)) return;
        for (ServerPlayer p : near(three, d)) {
            for (Obstacle o : P.inks) {
                double[] a = world(p, d, o.l0(), o.z0()), b = {a[0] + o.l1() - o.l0(), a[1] + o.z1() - o.z0()};
                if (!seen(p, a, b)) continue;
                InsideCues.threeInk(p, a[0], FLOOR + (deep == 1 ? 1.9 : 0.1), a[1], b[0], b[1], deep == 1);
            }
        }
    }

    // ---- the blotted words ------------------------------------------------------------------------------------------

    static void blots(ServerLevel level, Pages P, int d, long t, List<ServerPlayer> three) {
        if (P.blots.isEmpty()) return;
        int back = (ScriptoriumPlan.blotBack(d, 0, t) ? 1 : 0) | (ScriptoriumPlan.blotBack(d, 1, t) ? 2 : 0);
        if (BLOTS[d] != -1 && BLOTS[d] != back) {
            for (Obstacle o : P.blots) InsideWork.restampThreeBox(level, d, o.l0(), o.z0(), o.l1(), o.z1(), FLOOR - 1, FLOOR);
            for (ServerPlayer p : in(three, d)) level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.2f, 0.5f);
        }
        BLOTS[d] = back;
        if (t % 5 != 0) return;
        for (ServerPlayer p : near(three, d)) {
            for (int[] b : P.blotBoxes) {
                int set = b[4];
                boolean fading = ScriptoriumPlan.blotFading(d, set, t);
                boolean writing = ScriptoriumPlan.blotWriting(d, set, t);
                if (!fading && !writing) continue;
                double[] a = world(p, d, b[0], b[1]), c = {a[0] + b[2] - b[0], a[1] + b[3] - b[1]};
                if (!seen(p, a, c)) continue;
                InsideCues.threeBlot(p, a[0], FLOOR + 1.02, a[1], c[0], c[1], !fading);
            }
        }
    }

    // ---- the folding leaves -----------------------------------------------------------------------------------------

    static void folds(ServerLevel level, Pages P, int d, long t, int now, List<ServerPlayer> three) {
        if (P.leaves.isEmpty()) return;
        Fold pose = ScriptoriumPlan.fold(d, t);
        if (FOLDS[d] != -1 && FOLDS[d] != pose.ordinal()) {
            Fold was = Fold.values()[FOLDS[d]];
            for (Leaf f : P.leaves) {
                int a = Math.min(f.l0(), f.crease()), b = Math.max(f.l1(), f.crease() + 1);
                InsideWork.restampThreeBox(level, d, a, f.z0(), b, f.z1(), FLOOR - 1, FLOOR + f.length() + 1);
                for (ServerPlayer p : in(three, d)) carry(level, p, d, f, was, pose);
            }
            MOVED[d] = now;
            for (ServerPlayer p : in(three, d)) {
                level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2f, pose == Fold.FLAT ? 0.7f : 0.4f);
                if (pose != Fold.FLAT) level.playSound(null, p.blockPosition(), SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.HOSTILE, 1.4f, 0.5f);
            }
        }
        FOLDS[d] = pose.ordinal();
        boolean stir = ScriptoriumPlan.foldStirring(d, t);
        if (stir && !ScriptoriumPlan.foldStirring(d, t - 1)) {
            for (ServerPlayer p : in(three, d)) p.displayClientMessage(Component.translatable("message.relicforge.inside.fold_stirring"), true);
        }
        boolean moving = pose == Fold.RAMP;
        if ((stir || moving) && t % 4 == 0) {
            for (ServerPlayer p : near(three, d)) {
                for (Leaf f : P.leaves) {
                    double[] a = world(p, d, f.crease(), f.z0()), b = {a[0] + 1, a[1] + f.z1() - f.z0()};
                    if (!seen(p, a, b)) continue;
                    InsideCues.threeFold(p, a[0], FLOOR + 1.05, a[1], b[0], b[1], moving ? 1 : 0);
                }
            }
        }
        if (now - MOVED[d] <= WATCH) for (ServerPlayer p : in(three, d)) unstick(level, p);
    }

    /**
     * Someone on a leaf as it moves: lifting, they ride up the ramp where it reaches them and the rest are tipped back
     * onto the page; standing up, the ramp's riders are tipped back; lying down, the ramp's riders are set down on it.
     */
    static void carry(ServerLevel level, ServerPlayer p, int d, Leaf f, Fold was, Fold pose) {
        if (p.isSpectator()) return;
        int[] at = cell(p);
        if (at[0] != d || at[2] < f.z0() || at[2] >= f.z1()) return;
        int k = f.from(at[1]);
        if (k < 1 || k > f.length()) return;
        int top = ScriptoriumPlan.leafTop(f, at[1], was);
        if (top < 0 || p.getY() < top + 0.5 || p.getY() > top + 2.5) return;
        int to = ScriptoriumPlan.leafTop(f, at[1], pose);
        if (pose != Fold.WALL && to >= 0) {
            // carried: up the ramp with it, or set down on the flat leaf
            p.teleportTo(level, p.getX(), to + 1.0, p.getZ(), p.getYRot(), p.getXRot());
            p.resetFallDistance();
            return;
        }
        // tipped back off it, onto the page before the crease
        double x = p.getX() + (f.crease() - f.dir() * 2 - at[1]);
        p.teleportTo(level, x, FLOOR + 1.0, p.getZ(), p.getYRot(), p.getXRot());
        p.setDeltaMovement(-f.dir() * 0.5, 0.35, 0);
        p.hurtMarked = true;
        p.resetFallDistance();
        p.displayClientMessage(Component.translatable("message.relicforge.inside.fold_tipped"), true);
    }

    /** Nobody is left inside a block: whoever is, is lifted to the first room above them. */
    static void unstick(ServerLevel level, ServerPlayer p) {
        if (p.isSpectator() || level.noCollision(p)) return;
        AABB box = p.getBoundingBox();
        for (int up = 1; up <= 40; up++) {
            if (!level.noCollision(p, box.move(0, up, 0))) continue;
            p.teleportTo(level, p.getX(), p.getY() + up, p.getZ(), p.getYRot(), p.getXRot());
            p.resetFallDistance();
            return;
        }
    }

    // ---- underfoot: deep ink bites, the thicket drags -----------------------------------------------------------------

    static void underfoot(ServerLevel level, InsideState s, ServerPlayer p, long t, int now) {
        if (p.isSpectator() || p.isCreative()) return;
        int[] at = cell(p);
        Pages P = ScriptoriumPlan.pages(at[0]);
        if (at[1] < 3) return;
        Ground g = P.ground(at[1], at[2]);
        double y = p.getY();
        if (g == Ground.INK && ScriptoriumPlan.inkDeep(at[0], t) && y < FLOOR + 2 && y > FLOOR - 1.5) {
            // it drags like a Quill's pool, harder; a jump still gets you out of the gutter
            if (t % 5 == 0) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 2, false, false, true));
            if (t % 20 == 0) {
                p.hurt(ModDamageTypes.source(level, ModDamageTypes.CORROSIVE, null), ScriptoriumPlan.INK_BITE);
                InsideCues.inkSplash(level, p, 0.6);
                p.displayClientMessage(Component.translatable("message.relicforge.inside.ink_deep"), true);
            }
        } else if ((g == Ground.THICKET || g == Ground.STEM) && y < FLOOR + 2 && y > FLOOR + 0.5) {
            if (t % 10 == 0) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, 1, false, false, true));
        } else if (g == Ground.BLOT && t % 10 == 0 && y > FLOOR + 0.5 && y < FLOOR + 2) {
            int set = P.blotSet(at[1], at[2]);
            if (set >= 0 && ScriptoriumPlan.blotFading(at[0], set, t)) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.blot_fading"), true);
            }
        }
    }

    /** Cells in a quill thicket hide among its stems (unseen until someone comes close). */
    static void hide(ServerLevel level, List<ServerPlayer> three) {
        if (three.isEmpty()) return;
        for (ServerPlayer p : three) {
            for (Cell c : level.getEntitiesOfClass(Cell.class, p.getBoundingBox().inflate(48, 12, 48), Cell::isAlive)) {
                int[] at = cellOf(c.getX(), c.getZ());
                if (at[1] < 3) continue;
                Ground g = ScriptoriumPlan.pages(at[0]).ground(at[1], at[2]);
                boolean thicket = (g == Ground.THICKET || g == Ground.STEM) && Math.abs(c.getY() - ScriptoriumPlan.STAND) < 1.5;
                boolean close = false;
                for (ServerPlayer o : three) if (o.distanceToSqr(c) < 3.5 * 3.5) close = true;
                if (thicket && !close) c.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 30, 0, false, false, false));
                else if (c.hasEffect(MobEffects.INVISIBILITY)) c.removeEffect(MobEffects.INVISIBILITY);
            }
        }
    }

    // ---- the seal gates ---------------------------------------------------------------------------------------------

    /** {@code p} pours at {@code pos}: if it's one of ring three's seal gates, into it. True if it was a gate. */
    static boolean pour(ServerPlayer p, BlockPos pos) {
        if (Bands.ring(pos.getZ() + 0.5) != 3 || pos.getY() < FLOOR || pos.getY() > FLOOR + ScriptoriumPlan.WAX_H) return false;
        int r = ScriptoriumPlan.wrap(pos.getX()), d = ScriptoriumPlan.district(r), l = ScriptoriumPlan.local(r);
        Gate gate = ScriptoriumPlan.pages(d).gate(l, pos.getZ() - Bands.THREE_Z);
        if (gate == null) return false;
        MinecraftServer server = p.server;
        InsideState s = InsideState.of(server);
        RingProgress g = s.three();
        if (g.gateOpen(d, gate.index())) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.full_gate"), true);
            return true;
        }
        double have = Beyond.share(server, p.getUUID());
        if (have <= 1e-6) {
            if (server.getTickCount() % 10 < 4) p.displayClientMessage(Component.translatable("message.relicforge.inside.no_font"), true);
            return true;
        }
        RingProgress.Poured out = g.pourGate(d, gate.index(), Math.min(have, InsideRules.POUR));
        ServerLevel level = p.serverLevel();
        if (out.used() > 0) {
            Beyond.spendShare(p, out.used());
            s.setDirty();
            Pouring.beam(level, p, pos);
        }
        int k = d * ScriptoriumPlan.GATES + gate.index();
        if (out.outcome() == RingProgress.Outcome.OPENED) {
            InsideWork.restampThreeBox(level, d, gate.l0(), gate.z0(), gate.l1(), gate.z1(), FLOOR, FLOOR + ScriptoriumPlan.WAX_H);
            int s0 = ScriptoriumPlan.start(d);
            double x0 = Scriptorium.nearestCopy(s0 + gate.l0(), pos.getX()), x1 = x0 + (gate.l1() - gate.l0());
            Vec3 a = new Vec3(x0, FLOOR + 1, Bands.THREE_Z + gate.z0() + 1), b = new Vec3(x1, FLOOR + 1 + ScriptoriumPlan.GATE_H, Bands.THREE_Z + gate.z1() - 1);
            InsideCues.threeGate(level, a, b);
            InsideCues.pourBurst(level, a.add(b).scale(0.5), InsideCues.SEAL, 3);
            level.playSound(null, pos, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 2f, 0.5f);
            level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.5f, 1.3f);
            Pouring.tellAll(server, Component.translatable("message.relicforge.inside.gate_opened", d + 1));
            s.publish();
        } else {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.poured_gate",
                    (int) Math.round(100 * g.gatePoured[k] / ScriptoriumPlan.GATE)), true);
        }
        return true;
    }

    /** Redraws district d's seal gates (a command opened them). */
    static void redrawGates(ServerLevel level, int d) {
        for (Gate g : ScriptoriumPlan.pages(d).gates) {
            InsideWork.restampThreeBox(level, d, g.l0(), g.z0(), g.l1(), g.z1(), FLOOR, FLOOR + ScriptoriumPlan.WAX_H);
        }
    }

    // ---- for the commands -------------------------------------------------------------------------------------------

    /** Where to stand on page {@code n} of district d's chain (1 the first after the landing): {l, zl} of plain page, or null. */
    static int[] pageStand(int d, int n) {
        Pages P = ScriptoriumPlan.pages(d);
        int k = 0;
        for (var seg : P.layout.segments) {
            if (seg.lane() != com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane.MAIN || seg.type().equals("landing")) continue;
            if (++k != n) continue;
            // the plainest block near the page's start: plain floor off the obstacle, a few rows in
            for (int l = seg.l0() + 1; l < seg.l1(); l++) {
                for (int dz = 0; dz < ScriptoriumPlan.PAGE_HALF - 3; dz++) {
                    for (int zl : new int[] {dz, -dz - 1}) {
                        if (P.ground(l, zl) == Ground.FLOOR && P.ground(l, zl + 1) == Ground.FLOOR && P.ground(l + 1, zl) == Ground.FLOOR) return new int[] {l, zl};
                    }
                }
            }
            return new int[] {seg.l0() + 1, 0};
        }
        return null;
    }

    /** Each district's chain of pages and how its ground stands now. */
    static String describe(InsideState s) {
        StringBuilder b = new StringBuilder("Ring three's ground (world seed's layout):");
        long t = s.time;
        for (int d = 0; d < D; d++) {
            Pages P = ScriptoriumPlan.pages(d);
            b.append("\n  district ").append(d + 1).append(':');
            int k = 0;
            for (var seg : P.layout.segments) {
                if (seg.lane() != com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane.MAIN || seg.type().equals("landing")) continue;
                b.append(' ').append(++k).append('.').append(seg.type());
            }
            if (!P.inks.isEmpty()) b.append(" | ink ").append(ScriptoriumPlan.inkDeep(d, t) ? "deep" : ScriptoriumPlan.inkRising(d, t) ? "rising" : "low");
            if (!P.blots.isEmpty()) b.append(" | blots written back: ").append(ScriptoriumPlan.blotBack(d, 0, t) ? "A" : "-").append(ScriptoriumPlan.blotBack(d, 1, t) ? "B" : "-");
            if (!P.leaves.isEmpty()) b.append(" | leaf ").append(ScriptoriumPlan.fold(d, t).name().toLowerCase(java.util.Locale.ROOT));
            if (!P.gates.isEmpty()) {
                b.append(" | gates");
                for (Gate g : P.gates) b.append(s.three().gateOpen(d, g.index()) ? " open" : " shut");
            }
            b.append(" | lecterns ").append(P.canopies.size());
        }
        return b.toString();
    }

    // ---- where things are -------------------------------------------------------------------------------------------

    /** {district, l, zl} of the block an entity stands in. */
    static int[] cell(ServerPlayer p) {
        return cellOf(p.getX(), p.getZ());
    }

    static int[] cellOf(double x, double z) {
        int r = ScriptoriumPlan.wrap((int) Math.floor(x));
        return new int[] {ScriptoriumPlan.district(r), ScriptoriumPlan.local(r), (int) Math.floor(z) - Bands.THREE_Z};
    }

    /** The players standing in district d. */
    static List<ServerPlayer> in(List<ServerPlayer> three, int d) {
        return three.stream().filter(p -> cell(p)[0] == d).toList();
    }

    /** The players near enough district d to see it stir. */
    static List<ServerPlayer> near(List<ServerPlayer> three, int d) {
        int s = ScriptoriumPlan.start(d);
        return three.stream().filter(p -> {
            double x = Scriptorium.nearestCopy(s + ScriptoriumPlan.DLEN / 2.0, p.getX());
            return Math.abs(x - p.getX()) < ScriptoriumPlan.DLEN / 2.0 + SEE;
        }).toList();
    }

    /** World {x, z} of district d's block corner (l, zl), at its copy nearest {@code p}. */
    static double[] world(ServerPlayer p, int d, int l, int zl) {
        return new double[] {Scriptorium.nearestCopy(ScriptoriumPlan.start(d) + l, p.getX()), Bands.THREE_Z + zl};
    }

    static boolean seen(ServerPlayer p, double[] a, double[] b) {
        double x = Math.max(a[0], Math.min(b[0], p.getX())), z = Math.max(a[1], Math.min(b[1], p.getZ()));
        return Math.hypot(x - p.getX(), z - p.getZ()) < SEE;
    }
}
