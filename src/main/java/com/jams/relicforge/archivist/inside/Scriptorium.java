package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ring three, the Scriptorium (blight/archivist-inside-design.md T1-T8 all A), as the server runs it beside rings one
 * and two: its own progress ({@link InsideState#three}) with its blocks kept in step, its wells and put-back pads, its
 * seals (T5A: poured, a district's ink holds still and its cells weaken), the Gaze sweeping its pages (T4A), and the way
 * there: once ring two's spoke is open, its lift rises from every great eye of ring two every
 * {@link InsideRules#SPOKE_EVERY} ticks and carries whoever stands on one up to ring three (T2A). Ring three's spoke,
 * its inkwells lit at once and all six great eyes open, wins the piece (T7A, until the Heart is built inside).
 */
final class Scriptorium {
    private Scriptorium() {}

    /** How far off a player sees a lit pad or a lift gathering. */
    static final double SEE = 160;

    /** What each ring three feature last showed (by feature id: ids repeat between the rings, so ring three keeps its own). */
    private static final Map<Integer, Integer> SHOWN = new HashMap<>();
    private static int shownClean = -1, shownSealed = -1;
    private static final Map<UUID, Integer> ON_PAD = new HashMap<>();
    /** Riders ring two's spoke is carrying inward: the server tick each arrives, and the district they rose in. */
    private static final Map<UUID, int[]> RIDING = new HashMap<>();

    static void clear() {
        SHOWN.clear();
        shownClean = -1;
        shownSealed = -1;
        ON_PAD.clear();
        RIDING.clear();
    }

    static boolean on(Entity e) {
        return Bands.ring(e.getZ()) == 3;
    }

    static List<ServerPlayer> of(List<ServerPlayer> inside) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : inside) if (on(p)) out.add(p);
        return out;
    }

    /** Ring three's x for an entity (0..THREE_LEN). */
    static double ringX(double x) {
        return ScriptoriumPlan.wrap((int) Math.floor(x)) + (x - Math.floor(x));
    }

    /** The copy of ring three's x {@code r} nearest world x {@code x}. */
    static double nearestCopy(double r, double x) {
        return r + Math.round((x - r) / Bands.THREE_LEN) * (double) Bands.THREE_LEN;
    }

    /** Where a ring three feature stands in the world (its middle, one over the page). */
    static BlockPos at(Feature f) {
        return new BlockPos(f.r(), ScriptoriumPlan.STAND, Bands.THREE_Z + f.z());
    }

    // ---- ticking ----------------------------------------------------------------------------------------------------

    /** A tick of ring three (on the rings' shared clock). */
    static void tick(MinecraftServer server, ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        List<ServerPlayer> three = of(inside);
        RingProgress.Ticked t = s.three.tick(s.time, three.size());
        if (t.sealed() != 0) {
            for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
                if ((t.sealed() >> d & 1) != 0) level.playSound(null, at(ScriptoriumPlan.feature(Kind.DOOR, d, 0)), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 3f, 0.4f);
            }
        }
        if (t.spokeOpened()) Inside.ringThreeWon(server);
        gaze(level, s, three);
        lift(level, s, inside);
        riders(server);
    }

    /** Every ten ticks: blocks, wells, pads, lights. */
    static void slow(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        refresh(level, s);
        List<ServerPlayer> three = of(inside);
        for (ServerPlayer p : three) {
            wells(p, s);
            pads(p, s);
        }
        if (!three.isEmpty()) padLights(level, s, three);
    }

    /** Redraws whatever on ring three changed how it shows (a district's pages once its racks are cleansed or its seal poured). */
    static void refresh(ServerLevel level, InsideState s) {
        var v = s.view().three();
        int clean = s.three.cleanMask(), sealed = sealedMask(s.three);
        if (shownClean != -1 && (clean != shownClean || sealed != shownSealed)) {
            int changed = (clean ^ shownClean) | (sealed ^ shownSealed);
            for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) if ((changed >> d & 1) != 0) InsideWork.restampDistrictThree(level, d);
        }
        shownClean = clean;
        shownSealed = sealed;
        for (Feature f : ScriptoriumPlan.features()) {
            int now = switch (f.kind()) {
                case DOOR -> v.doorOpen(f.district()) ? 1 : 0;
                case SOCKET -> v.eyeOpen(f.district()) ? 1 : 0;
                case BATTERY -> v.inkwell(f.district(), f.index());
                case SPAWNER -> v.rackClean(f.district(), f.index()) ? 1 : 0;
                case WELL -> v.well(f.district(), f.index());
                case PAD -> v.padLit(f.district()) ? 1 : 0;
                case INDEX -> v.sealed(f.district()) ? 1 : 0;
            };
            Integer was = SHOWN.put(f.id(), now);
            if (was != null && was != now) InsideWork.restampThree(level, f);
        }
    }

    static int sealedMask(RingProgress g) {
        int m = 0;
        for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) if (g.indexLit[d]) m |= 1 << d;
        return m;
    }

    /** Whether ring three's district d is sealed (its ink holds still; its cells are weaker). */
    public static boolean sealed(MinecraftServer server, int d) {
        return InsideState.of(server).three.indexLit[d];
    }

    /** Standing in one of ring three's wells: drink. */
    static void wells(ServerPlayer p, InsideState s) {
        if (p.isSpectator()) return;
        Feature f = ScriptoriumPlan.at(p.getX(), p.getY(), p.getZ(), 0, 1.9);
        if (f == null || f.kind() != Kind.WELL) return;
        MinecraftServer server = p.server;
        double have = Beyond.share(server, p.getUUID()), cap = Beyond.shareCap(server);
        double got = s.three.drink(f.district(), f.index(), Math.max(0, cap - have));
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
        p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.5, p.getZ(), 4, 0.5, 0.4, 0.5, 0.02);
        if (server.getTickCount() % 40 == 0) {
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 0.6f + (float) have);
            p.displayClientMessage(Component.translatable("message.relicforge.inside.drinking", (int) Math.round((have + got) * 100),
                    (int) Math.round(s.three.well(f.district(), f.index()) * 100)), true);
        }
    }

    /** Whether ring three's district d pad is lit now (staggered off the other rings'). */
    static boolean padLit(InsideState s, int d) {
        return InsideState.padLit(s.time, d + 1);
    }

    /** Standing on one of ring three's lit pads: after a moment, home (T2A). */
    static void pads(ServerPlayer p, InsideState s) {
        Feature f = ScriptoriumPlan.at(p.getX(), p.getY(), p.getZ(), 0, 2);
        if (f == null || f.kind() != Kind.PAD || !padLit(s, f.district()) || p.isSpectator()) {
            ON_PAD.remove(p.getUUID());
            return;
        }
        int stood = ON_PAD.merge(p.getUUID(), 10, Integer::sum);
        p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.2, p.getZ(), 10, 0.6, 1.2, 0.6, 0.05);
        if (stood == 10) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.pad_rising"), true);
            Inside.sync(p, Inside.PAD_STAND + 20);
        }
        if (stood >= Inside.PAD_STAND) {
            ON_PAD.remove(p.getUUID());
            Inside.putBack(p);
        }
    }

    static void padLights(ServerLevel level, InsideState s, List<ServerPlayer> three) {
        for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
            if (!padLit(s, d)) continue;
            Feature f = ScriptoriumPlan.feature(Kind.PAD, d, 0);
            for (ServerPlayer p : three) {
                double x = nearestCopy(f.r() + 0.5, p.getX());
                if (Math.abs(x - p.getX()) > SEE) continue;
                level.sendParticles(p, ParticleTypes.END_ROD, true, x, ScriptoriumPlan.STAND + 1, Bands.THREE_Z + f.z() + 0.5, 12, 0.8, 6, 0.8, 0.01);
            }
        }
    }

    // ---- the Gaze (T4A) ---------------------------------------------------------------------------------------------

    static void gaze(ServerLevel level, InsideState s, List<ServerPlayer> three) {
        long t = s.time, in = InsideRules.gazeIn(t);
        if (in == InsideRules.GAZE_WARN) {
            for (ServerPlayer p : three) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.gaze_coming", InsideRules.GAZE_WARN / 20), false);
                Inside.sync(p, 0);
            }
        }
        if (in > 0 && in <= InsideRules.GAZE_WARN && t % 20 == 0) {
            for (ServerPlayer p : three) level.playSound(null, p.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2f, 0.5f + (InsideRules.GAZE_WARN - in) / 400f);
        }
        double f = InsideRules.gazeAt(t);
        if (Double.isNaN(f)) return;
        if (Double.isNaN(InsideRules.gazeAt(t - 1))) {
            for (ServerPlayer p : three) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.gaze_open"), false);
                Inside.sync(p, 0);
            }
        }
        for (ServerPlayer p : three) {
            if (p.isSpectator()) continue;
            double[] g = nearestStare(f, p.getX(), p.getZ());
            double gap = Math.hypot(g[0] - p.getX(), g[1] - p.getZ());
            if (gap < 48 && t % 3 == 0) {
                level.sendParticles(p, ParticleTypes.END_ROD, true, g[0], ScriptoriumPlan.STAND + 12, g[1], 30, InsideRules.GAZE_R * 0.4, 10, InsideRules.GAZE_R * 0.4, 0.01);
                level.sendParticles(p, ParticleTypes.FLAME, true, g[0], ScriptoriumPlan.STAND + 0.2, g[1], 6, InsideRules.GAZE_R * 0.5, 0.05, InsideRules.GAZE_R * 0.5, 0.01);
            }
            if (gap < 32 && t % 10 == 0) level.playSound(null, BlockPos.containing(g[0], p.getY() + 3, g[1]), SoundEvents.FIRE_AMBIENT, SoundSource.HOSTILE, 3f, 0.5f);
            if (gap <= InsideRules.GAZE_R && t % 20 == 0) seared(level, s, p);
        }
    }

    /** The stare nearest (x, z) at {@code f} through its sweep: world {x, z} (one stare per district, round the ring). */
    static double[] nearestStare(double f, double x, double z) {
        double[] best = null;
        double bestD = Double.MAX_VALUE;
        for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
            double[] g = ScriptoriumPlan.gaze(d, f);
            double gx = nearestCopy(g[0], x), gz = Bands.THREE_Z + g[1];
            double dd = Math.hypot(gx - x, gz - z);
            if (dd < bestD) {
                bestD = dd;
                best = new double[] {gx, gz};
            }
        }
        return best;
    }

    /** The stare on {@code p}: seared and Marked, unless sheltered. */
    static void seared(ServerLevel level, InsideState s, ServerPlayer p) {
        if (sheltered(s, p)) {
            if (level.getServer().getTickCount() % 40 == 0) p.displayClientMessage(Component.translatable("message.relicforge.inside.gaze_sheltered"), true);
            return;
        }
        p.hurt(ModDamageTypes.source(level, ModDamageTypes.GAZE, null), InsideRules.GAZE_BURN);
        p.setSecondsOnFire(2);
        Inside.mark(p, InsideRules.MARK);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.gaze_seared"), true);
    }

    /** Under a canopy or in a doorway, or within a lit inkwell's shield. */
    static boolean sheltered(InsideState s, ServerPlayer p) {
        if (ScriptoriumPlan.underCover(p.getX(), p.getY(), p.getZ())) return true;
        double r = ringX(p.getX()), zl = p.getZ() - Bands.THREE_Z;
        for (Feature f : ScriptoriumPlan.features()) {
            if (f.kind() != Kind.BATTERY || s.three.battery(f.district(), f.index()) < InsideRules.LIT) continue;
            if (Math.hypot(ScriptoriumPlan.toward(f.r(), (int) Math.floor(r)), zl - f.z()) <= InsideRules.FEVER_SHIELD) return true;
        }
        return false;
    }

    // ---- ring two's spoke lift up here (T2A) ------------------------------------------------------------------------

    static void lift(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        if (!s.stacks.spokeOpen) return;
        if (s.twoSpokeAt < 0) {
            s.twoSpokeAt = s.time;
            s.setDirty();
        }
        long t = s.time, ph = InsideRules.spokePhase(t, s.twoSpokeAt);
        boolean gathering = InsideRules.spokeGathering(t, s.twoSpokeAt);
        List<ServerPlayer> two = new ArrayList<>();
        for (ServerPlayer p : inside) if (Stacks.on(p) && !RIDING.containsKey(p.getUUID())) two.add(p);
        if (ph == 0) {
            for (ServerPlayer p : two) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_gathering", InsideRules.SPOKE_GATHER / 20), false);
                Inside.sync(p, 0);
            }
        }
        if (gathering && t % 4 == 0) {
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                Feature f = StacksPlan.feature(Kind.SOCKET, d, 0);
                double y = StacksPlan.standY(f);
                for (ServerPlayer p : two) {
                    double x = Stacks.nearestCopy(f.r() + 0.5, p.getX());
                    if (Math.abs(x - p.getX()) > SEE) continue;
                    double a0 = (t / 4 % 16) * Math.PI / 8;
                    for (int k = 0; k < 8; k++) {
                        double a = a0 + k * Math.PI / 4;
                        level.sendParticles(p, ParticleTypes.END_ROD, true, x + Math.cos(a) * InsideRules.SPOKE_R, y + 0.3,
                                Bands.TWO_Z + f.z() + 0.5 + Math.sin(a) * InsideRules.SPOKE_R, 1, 0, 0.05, 0, 0);
                    }
                    level.sendParticles(p, ParticleTypes.END_ROD, true, x, y + 11, Bands.TWO_Z + f.z() + 0.5, 8, 1, 10, 1, 0.01);
                }
            }
        }
        if (!InsideRules.spokeRises(t, s.twoSpokeAt)) return;
        int carried = 0;
        for (ServerPlayer p : two) {
            if (p.isSpectator()) continue;
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                Feature f = StacksPlan.feature(Kind.SOCKET, d, 0);
                if (Math.abs(p.getY() - StacksPlan.standY(f)) > 5) continue;
                double x = Stacks.nearestCopy(f.r() + 0.5, p.getX());
                if (Math.hypot(x - p.getX(), Bands.TWO_Z + f.z() + 0.5 - p.getZ()) > InsideRules.SPOKE_R) continue;
                ride(p, d);
                carried++;
                break;
            }
        }
        for (ServerPlayer p : two) {
            if (!RIDING.containsKey(p.getUUID())) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_rose", carried, InsideRules.SPOKE_EVERY / 20), true);
            }
        }
    }

    static void ride(ServerPlayer p, int d) {
        RIDING.put(p.getUUID(), new int[] {p.server.getTickCount() + Stacks.RIDE, d});
        p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, Stacks.RIDE + 10, 5, false, false, false));
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2f, 0.5f);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 2f, 0.6f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_riding"), true);
        Inside.sync(p, Stacks.RIDE + 40);
    }

    /** Riders who've reached the top are set down on ring three, beside their district's pad. */
    static void riders(MinecraftServer server) {
        Iterator<Map.Entry<UUID, int[]>> it = RIDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, int[]> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !Inside.in(p.level())) {
                it.remove();
                continue;
            }
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() - 0.5, p.getZ(), 3, 0.4, 0.2, 0.4, 0.02);
            if (server.getTickCount() < e.getValue()[0]) continue;
            it.remove();
            arrive(p, e.getValue()[1]);
        }
    }

    /** Onto ring three at district d, on its first page a few steps past the pad (not on it, or it would take them straight home). */
    static boolean arrive(ServerPlayer p, int d) {
        Feature f = ScriptoriumPlan.feature(Kind.PAD, d, 0);
        p.removeEffect(MobEffects.LEVITATION);
        p.resetFallDistance();
        double x = f.r() + (ScriptoriumPlan.FIRST - ScriptoriumPlan.PAD[0]) + 2.5;
        boolean ok = Inside.send(p, x, Bands.THREE_Z + f.z() + 0.5, -90f);
        if (ok) {
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false, false));
            p.displayClientMessage(Component.translatable("message.relicforge.inside.arrived_three"), false);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.AMBIENT, 2f, 0.7f);
        }
        return ok;
    }

    /** Whether {@code p} is being carried up ring two's spoke now. */
    static boolean riding(ServerPlayer p) {
        return RIDING.containsKey(p.getUUID());
    }

    /** Ticks until ring two's spoke lift next rises (-1 while the spoke is shut). */
    static int liftIn(InsideState s) {
        if (!s.stacks.spokeOpen || s.twoSpokeAt < 0) return -1;
        long ph = InsideRules.spokePhase(s.time, s.twoSpokeAt);
        return (int) (ph <= InsideRules.SPOKE_GATHER ? InsideRules.SPOKE_GATHER - ph : InsideRules.SPOKE_EVERY - ph + InsideRules.SPOKE_GATHER);
    }

    /** Ring three's batteries for the spoke and its eyes, for the commands' progress line. */
    static String line(InsideState s, int inside) {
        RingProgress g = s.three;
        return g.lit() + "/" + InsideRules.spokeNeeds(inside, g.battery.length) + " inkwells, " + g.eyesOpen() + "/6 eyes";
    }

    /** Ring three's floor is broken: a column there with nothing to stand on, for spawning and rescue. */
    static boolean footing(double x, double z) {
        int r = ScriptoriumPlan.wrap((int) Math.floor(x));
        return ScriptoriumPlan.footing(ScriptoriumPlan.district(r), ScriptoriumPlan.local(r), (int) Math.floor(z) - Bands.THREE_Z);
    }
}
