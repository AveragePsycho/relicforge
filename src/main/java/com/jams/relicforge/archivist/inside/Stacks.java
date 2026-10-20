package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.setpieces.FontMote;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ring two, the Stacks (blight/archivist-inside-design.md R1-R8 all A), as the server runs it beside ring one: its own
 * progress ({@link InsideState#stacks}) with its blocks kept in step, its wells and put-back pads, its index stones'
 * trails to the great eyes (R5A), the Page-turn sweeping round it (R4A), and the way there: once ring one's spoke is open,
 * its lift rises from every great eye of ring one every {@link InsideRules#SPOKE_EVERY} ticks and carries whoever stands
 * on one up to ring two (R2A).
 */
final class Stacks {
    private Stacks() {}

    /** Ticks a ride up the spoke takes, white the while. */
    static final int RIDE = 70;
    /** How far off a player sees a lit index stone's trail or a lift gathering. */
    static final double SEE = 160;

    /** What each ring two feature last showed (by feature id: ids repeat between the rings, so ring two keeps its own). */
    private static final Map<Integer, Integer> SHOWN = new HashMap<>();
    private static int shownClean = -1;
    private static final Map<UUID, Integer> ON_PAD = new HashMap<>();
    /** Riders the spoke is carrying inward: the server tick each arrives, and the district they rose in. */
    private static final Map<UUID, int[]> RIDING = new HashMap<>();

    static void clear() {
        SHOWN.clear();
        shownClean = -1;
        ON_PAD.clear();
        RIDING.clear();
        StacksGround.clear();
    }

    static boolean on(Entity e) {
        return Bands.ring(e.getZ()) == 2;
    }

    static List<ServerPlayer> of(List<ServerPlayer> inside) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : inside) if (on(p)) out.add(p);
        return out;
    }

    /** Ring two's x for an entity (0..TWO_LEN). */
    static double ringX(double x) {
        return StacksPlan.wrap((int) Math.floor(x)) + (x - Math.floor(x));
    }

    /** The copy of ring two's x {@code r} nearest world x {@code x}. */
    static double nearestCopy(double r, double x) {
        return r + Math.round((x - r) / Bands.TWO_LEN) * (double) Bands.TWO_LEN;
    }

    /** Where a ring two feature stands in the world (its middle, one over its deck). */
    static BlockPos at(Feature f) {
        return new BlockPos(f.r(), StacksPlan.standY(f), Bands.TWO_Z + f.z());
    }

    // ---- ticking ----------------------------------------------------------------------------------------------------

    /** A tick of ring two's clock (it shares ring one's: both run while anyone is inside). */
    static void tick(MinecraftServer server, ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        List<ServerPlayer> two = of(inside);
        RingProgress.Ticked t = s.stacks.tick(s.time, two.size());
        if (t.sealed() != 0) {
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                if ((t.sealed() >> d & 1) != 0) level.playSound(null, at(StacksPlan.feature(Kind.DOOR, d, 0)), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 3f, 0.4f);
            }
        }
        if (t.spokeOpened()) Inside.ringTwoSpoke(server);
        pageTurn(level, s, two);
        lift(level, s, inside);
        riders(server);
        StacksGround.tick(level, s, two);
    }

    /** Every ten ticks: blocks, wells, pads, lights. */
    static void slow(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        refresh(level, s);
        List<ServerPlayer> two = of(inside);
        for (ServerPlayer p : two) {
            wells(p, s);
            pads(p, s);
        }
        if (!two.isEmpty()) {
            padLights(level, s, two);
            indexTrails(level, s, two);
        }
        StacksGround.slow(level, s, two);
    }

    /** Redraws whatever on ring two changed how it shows. */
    static void refresh(ServerLevel level, InsideState s) {
        StacksPlan.View v = s.view().stacks();
        int clean = s.stacks.cleanMask();
        if (shownClean != -1 && clean != shownClean) {
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) if (((clean ^ shownClean) >> d & 1) != 0) InsideWork.restampDistrictTwo(level, d);
        }
        shownClean = clean;
        for (Feature f : StacksPlan.features()) {
            int now = switch (f.kind()) {
                case DOOR -> v.doorOpen(f.district()) ? 1 : 0;
                case SOCKET -> v.eyeOpen(f.district()) ? 1 : 0;
                case BATTERY -> v.battery(f.district(), f.index());
                case SPAWNER -> v.deskClean(f.district(), f.index()) ? 1 : 0;
                case WELL -> v.well(f.district(), f.index());
                case PAD -> v.padLit(f.district()) ? 1 : 0;
                case INDEX -> v.indexLit(f.district()) ? 1 : 0;
            };
            Integer was = SHOWN.put(f.id(), now);
            if (was != null && was != now) InsideWork.restampTwo(level, f);
        }
    }

    /** Standing in one of ring two's wells: drink. */
    static void wells(ServerPlayer p, InsideState s) {
        if (p.isSpectator()) return;
        Feature f = StacksPlan.at(p.getX(), p.getY(), p.getZ(), 0, 1.9);
        if (f == null || f.kind() != Kind.WELL) return;
        // the Curator's gaze (G6A): no well gives to whoever its lamp is on
        if (com.jams.relicforge.archivist.inside.guardian.Curator.silenced(p)) {
            com.jams.relicforge.archivist.inside.guardian.Curator.hush(p);
            return;
        }
        MinecraftServer server = p.server;
        double have = Beyond.share(server, p.getUUID()), cap = Beyond.shareCap(server);
        double got = s.stacks.drink(f.district(), f.index(), Math.max(0, cap - have));
        if (got <= 0) {
            if (server.getTickCount() % 60 == 0) {
                p.displayClientMessage(Component.translatable(have >= cap - 1e-6 ? "message.relicforge.inside.well_full"
                        : "message.relicforge.inside.well_dry"), true);
            }
            return;
        }
        s.setDirty();
        ArchivistState.addShare(server, p.getUUID(), (float) got);
        Beyond.sync(p);
        InsideCues.well(p.serverLevel(), p);
        if (server.getTickCount() % 40 == 0) {
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 0.6f + (float) have);
            p.displayClientMessage(Component.translatable("message.relicforge.inside.drinking", (int) Math.round((have + got) * 100),
                    (int) Math.round(s.stacks.well(f.district(), f.index()) * 100)), true);
        }
    }

    /** Whether ring two's district d pad is lit now (staggered off ring one's). */
    static boolean padLit(InsideState s, int d) {
        return InsideState.padLit(s.time, d + 3);
    }

    /** Standing on one of ring two's lit pads: after a moment, home (R2A). */
    static void pads(ServerPlayer p, InsideState s) {
        Feature f = StacksPlan.at(p.getX(), p.getY(), p.getZ(), 0, 2);
        if (f == null || f.kind() != Kind.PAD || !padLit(s, f.district()) || p.isSpectator()) {
            ON_PAD.remove(p.getUUID());
            return;
        }
        int stood = ON_PAD.merge(p.getUUID(), 10, Integer::sum);
        InsideCues.padStand(p.serverLevel(), p);
        if (stood == 10) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.pad_rising"), true);
            Inside.sync(p, Inside.PAD_STAND + 20);
        }
        if (stood >= Inside.PAD_STAND) {
            ON_PAD.remove(p.getUUID());
            Inside.putBack(p);
        }
    }

    static void padLights(ServerLevel level, InsideState s, List<ServerPlayer> two) {
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            if (!padLit(s, d)) continue;
            Feature f = StacksPlan.feature(Kind.PAD, d, 0);
            for (ServerPlayer p : two) {
                double x = nearestCopy(f.r() + 0.5, p.getX());
                if (Math.abs(x - p.getX()) > SEE) continue;
                InsideCues.padLight(p, x, StacksPlan.standY(f) + 1, Bands.TWO_Z + f.z() + 0.5);
            }
        }
    }

    /**
     * A lit index stone shows the way to its district's great eye: a run of light along the floors, turn by turn through
     * the maze (and up and down its stairs), moving toward the eye.
     */
    static void indexTrails(ServerLevel level, InsideState s, List<ServerPlayer> two) {
        long t = s.time / 10;
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            if (!s.stacks.indexLit[d] || s.stacks.eyeOpen[d]) continue;
            List<int[]> trail = StacksPlan.parts(d).trail();
            if (trail.size() < 2) continue;
            int start = StacksPlan.start(d);
            for (ServerPlayer p : two) {
                double base = nearestCopy(start, p.getX());
                boolean near = false;
                Vec3[] pts = new Vec3[trail.size()];
                for (int i = 0; i < pts.length; i++) {
                    int[] q = trail.get(i);
                    pts[i] = new Vec3(base + q[1] + 0.5, StacksPlan.levelY(q[0]) + 1.3, Bands.TWO_Z + q[2] + 0.5);
                    if (Math.abs(pts[i].x - p.getX()) < SEE) near = true;
                }
                if (!near) continue;
                // in runs of the packet's points, each run starting where the last ended
                int step = InsideFxPacket.MAX_POINTS;
                for (int i = 0; i < pts.length - 1; i += step) {
                    InsideCues.indexPath(p, java.util.Arrays.copyOfRange(pts, i, Math.min(pts.length, i + step + 1)), (int) (t % 5));
                }
            }
        }
    }

    // ---- the Page-turn (R4A) ------------------------------------------------------------------------------------------

    static void pageTurn(ServerLevel level, InsideState s, List<ServerPlayer> two) {
        long t = s.time;
        long in = InsideRules.pageIn(t);
        if (in == InsideRules.PAGE_WARN) {
            for (ServerPlayer p : two) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.page_coming", InsideRules.PAGE_WARN / 20), false);
                Inside.sync(p, 0);
            }
        }
        if (in > 0 && in <= InsideRules.PAGE_WARN && t % 20 == 0) {
            for (ServerPlayer p : two) {
                level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.5f + (InsideRules.PAGE_WARN - in) / 100f, 0.5f);
            }
        }
        double front = InsideRules.pageX(t);
        if (Double.isNaN(front)) return;
        if (InsideRules.pageRun(t - 1) < 0) {
            for (ServerPlayer p : two) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.page_turning"), false);
                Inside.sync(p, 0);
            }
        }
        for (ServerPlayer p : two) {
            if (p.isSpectator()) continue;
            double x = nearestCopy(front, p.getX()), gap = Math.abs(x - p.getX());
            if (gap < 64 && t % 6 == 0) {
                level.playSound(null, BlockPos.containing(x, p.getY() + 4, p.getZ()), SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE, 2.5f, 1.6f);
                level.playSound(null, BlockPos.containing(x, p.getY() + 4, p.getZ()), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 3f, 0.4f);
            }
            if (gap < 96 && t % 2 == 0) {
                InsideCues.pageWall(p, x, RingPlan.FLOOR + RingPlan.WALL / 2.0, Bands.TWO_Z + 0.5, RingPlan.WALL / 2.0, Bands.TWO_HALF * 0.5);
            }
            if (InsideRules.pagePassed(t, ringX(p.getX()))) wiped(level, s, p);
        }
    }

    /** The page passes over {@code p}: wiped, unless sheltered. */
    static void wiped(ServerLevel level, InsideState s, ServerPlayer p) {
        if (sheltered(s, p)) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.page_sheltered"), true);
            level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1f, 1.8f);
            return;
        }
        MinecraftServer server = p.server;
        p.hurt(ModDamageTypes.source(level, ModDamageTypes.PAGE_TURN, null), (float) InsideRules.PAGE_HIT);
        double have = Beyond.share(server, p.getUUID()), drop = have * InsideRules.PAGE_DROP;
        if (drop > 1e-6 && p.isAlive()) {
            ArchivistState.addShare(server, p.getUUID(), (float) -drop);
            int n = Math.max(1, (int) Math.round(drop / InsideRules.MOTE));
            for (int i = 0; i < n; i++) {
                double a = i * 2.39996, rr = 1.5 + 0.5 * i;
                FontMote.share(level, p.getX() + Math.cos(a) * rr, p.getY() + 1, p.getZ() + Math.sin(a) * rr, (float) (drop / n));
            }
            Beyond.sync(p);
        }
        Inside.sync(p, 16);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.page_wiped"), true);
        level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 2f, 0.5f);
    }

    /** In a margin, or within a lit battery's shield on its level. */
    static boolean sheltered(InsideState s, ServerPlayer p) {
        if (StacksPlan.inMargin(p.getX(), p.getY(), p.getZ())) return true;
        double r = ringX(p.getX()), zl = p.getZ() - Bands.TWO_Z;
        for (Feature f : StacksPlan.features()) {
            if (f.kind() != Kind.BATTERY || s.stacks.battery(f.district(), f.index()) < InsideRules.LIT) continue;
            if (Math.abs(p.getY() - StacksPlan.standY(f)) > 8) continue;
            if (Math.hypot(StacksPlan.toward(f.r(), (int) Math.floor(r)), zl - f.z()) <= InsideRules.FEVER_SHIELD) return true;
        }
        return false;
    }

    // ---- the spoke's lift from ring one (R2A) ---------------------------------------------------------------------------

    static void lift(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        if (!s.progress.spokeOpen) return;
        if (s.spokeAt < 0) {
            s.spokeAt = s.time;
            s.setDirty();
        }
        long t = s.time, ph = InsideRules.spokePhase(t, s.spokeAt);
        boolean gathering = InsideRules.spokeGathering(t, s.spokeAt);
        List<ServerPlayer> one = new ArrayList<>();
        for (ServerPlayer p : inside) if (!on(p) && !RIDING.containsKey(p.getUUID())) one.add(p);
        if (ph == 0) {
            for (ServerPlayer p : one) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_gathering", InsideRules.SPOKE_GATHER / 20), false);
                Inside.sync(p, 0);
            }
        }
        if (gathering && t % 4 == 0) {
            // a ring of light round each great eye, and a column up from it
            for (int d = 0; d < RingPlan.DISTRICTS; d++) {
                Feature f = RingPlan.feature(Kind.SOCKET, d, 0);
                for (ServerPlayer p : one) {
                    double x = Inside.nearestCopy(f.r() + 0.5, p.getX());
                    if (Math.abs(x - p.getX()) > SEE) continue;
                    InsideCues.liftGather(p, x, RingPlan.FLOOR + 1.3, f.z() + 0.5, InsideRules.SPOKE_R, (t / 4 % 16) * Math.PI / 8);
                }
            }
        }
        if (!InsideRules.spokeRises(t, s.spokeAt)) return;
        int carried = 0;
        for (ServerPlayer p : one) {
            if (p.isSpectator() || p.getY() > RingPlan.FLOOR + 6) continue;
            for (int d = 0; d < RingPlan.DISTRICTS; d++) {
                Feature f = RingPlan.feature(Kind.SOCKET, d, 0);
                double x = Inside.nearestCopy(f.r() + 0.5, p.getX());
                if (Math.hypot(x - p.getX(), f.z() + 0.5 - p.getZ()) > InsideRules.SPOKE_R) continue;
                ride(p, d);
                carried++;
                break;
            }
        }
        for (ServerPlayer p : one) {
            if (!RIDING.containsKey(p.getUUID())) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_rose", carried, InsideRules.SPOKE_EVERY / 20), true);
            }
        }
    }

    static void ride(ServerPlayer p, int d) {
        RIDING.put(p.getUUID(), new int[] {p.server.getTickCount() + RIDE, d});
        p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, RIDE + 10, 5, false, false, false));
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2f, 0.5f);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 2f, 0.6f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_riding"), true);
        Inside.sync(p, RIDE + 40);
    }

    /** Riders who've reached the top are set down on ring two, beside their district's pad. */
    static void riders(MinecraftServer server) {
        Iterator<Map.Entry<UUID, int[]>> it = RIDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, int[]> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !Inside.in(p.level())) {
                it.remove();
                continue;
            }
            InsideCues.liftRider(p.serverLevel(), p);
            if (server.getTickCount() < e.getValue()[0]) continue;
            it.remove();
            arrive(p, e.getValue()[1]);
        }
    }

    /** Onto ring two at district d, a few steps from its pad (not on it, or it would take them straight home). */
    static boolean arrive(ServerPlayer p, int d) {
        Feature f = StacksPlan.feature(Kind.PAD, d, 0);
        p.removeEffect(MobEffects.LEVITATION);
        p.resetFallDistance();
        // beside the pad across the nave, where nothing of the floors above hangs over
        com.jams.relicforge.core.archivist.inside.layout.DistrictLayout L = StacksPlan.layout(d);
        int l = StacksPlan.local(f.r()), z = f.z() + (f.z() >= 0 ? -StacksPlan.PAD_R - 2 : StacksPlan.PAD_R + 2);
        for (int k = 0; k < 8 && L.ground(3, l, z) != com.jams.relicforge.core.archivist.inside.layout.Ground.VOID; k++) l += 4;
        boolean ok = Inside.send(p, StacksPlan.start(d) + l + 0.5, Bands.TWO_Z + z + 0.5, -90f);
        if (ok) {
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false, false));
            p.displayClientMessage(Component.translatable("message.relicforge.inside.arrived_two"), false);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.AMBIENT, 2f, 0.5f);
        }
        return ok;
    }

    /** Whether {@code p} is being carried up the spoke now. */
    static boolean riding(ServerPlayer p) {
        return RIDING.containsKey(p.getUUID());
    }

    /** Ticks until ring one's spoke lift next rises (-1 while the spoke is shut). */
    static int liftIn(InsideState s) {
        if (!s.progress.spokeOpen || s.spokeAt < 0) return -1;
        long ph = InsideRules.spokePhase(s.time, s.spokeAt);
        return (int) (ph <= InsideRules.SPOKE_GATHER ? InsideRules.SPOKE_GATHER - ph : InsideRules.SPOKE_EVERY - ph + InsideRules.SPOKE_GATHER);
    }
}
