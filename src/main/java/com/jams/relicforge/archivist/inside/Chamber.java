package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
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
 * The Heart's chamber inside the sun-eye (I12A; its fight waits on H1-H8), and the way in: once ring three's spoke is
 * open, its lift rises from every great eye of ring three every {@link InsideRules#SPOKE_EVERY} ticks and carries
 * whoever stands on one into the chamber (H2A). Until the Heart is fought in here ring three's spoke still wins the piece
 * and sets everyone down outside, so the lift only runs on trial ({@code /relicforge archivist inside heart lift}).
 */
final class Chamber {
    private Chamber() {}

    /** Whether the Heart is fought in here yet (H1-H8): until then ring three's spoke wins the piece instead. */
    static final boolean OPEN = false;

    /** The lift running on trial (a test command), without the piece being won. */
    static boolean trial;
    private static final Map<UUID, Integer> RIDING = new HashMap<>();

    static void clear() {
        trial = false;
        RIDING.clear();
    }

    static boolean on(Entity e) {
        return Bands.ring(e.getZ()) == 4;
    }

    static void tick(MinecraftServer server, ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        lift(level, s, inside);
        riders(server);
    }

    static boolean running(InsideState s) {
        return trial || OPEN && s.three.spokeOpen;
    }

    static void lift(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        if (!running(s)) return;
        if (s.threeSpokeAt < 0) {
            s.threeSpokeAt = s.time;
            s.setDirty();
        }
        long t = s.time, ph = InsideRules.spokePhase(t, s.threeSpokeAt);
        List<ServerPlayer> three = new ArrayList<>();
        for (ServerPlayer p : inside) if (Scriptorium.on(p) && !RIDING.containsKey(p.getUUID())) three.add(p);
        if (ph == 0) {
            for (ServerPlayer p : three) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_gathering", InsideRules.SPOKE_GATHER / 20), false);
                Inside.sync(p, 0);
            }
        }
        if (InsideRules.spokeGathering(t, s.threeSpokeAt) && t % 4 == 0) {
            for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
                Feature f = ScriptoriumPlan.feature(Kind.SOCKET, d, 0);
                for (ServerPlayer p : three) {
                    double x = Scriptorium.nearestCopy(f.r() + 0.5, p.getX());
                    if (Math.abs(x - p.getX()) > Scriptorium.SEE) continue;
                    double a0 = (t / 4 % 16) * Math.PI / 8;
                    for (int k = 0; k < 8; k++) {
                        double a = a0 + k * Math.PI / 4;
                        level.sendParticles(p, ParticleTypes.END_ROD, true, x + Math.cos(a) * InsideRules.SPOKE_R, ScriptoriumPlan.STAND + 0.3,
                                Bands.THREE_Z + f.z() + 0.5 + Math.sin(a) * InsideRules.SPOKE_R, 1, 0, 0.05, 0, 0);
                    }
                    level.sendParticles(p, ParticleTypes.END_ROD, true, x, ScriptoriumPlan.STAND + 11, Bands.THREE_Z + f.z() + 0.5, 8, 1, 10, 1, 0.01);
                }
            }
        }
        if (!InsideRules.spokeRises(t, s.threeSpokeAt)) return;
        int carried = 0;
        for (ServerPlayer p : three) {
            if (p.isSpectator() || Math.abs(p.getY() - ScriptoriumPlan.STAND) > 5) continue;
            for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
                Feature f = ScriptoriumPlan.feature(Kind.SOCKET, d, 0);
                double x = Scriptorium.nearestCopy(f.r() + 0.5, p.getX());
                if (Math.hypot(x - p.getX(), Bands.THREE_Z + f.z() + 0.5 - p.getZ()) > InsideRules.SPOKE_R) continue;
                ride(p);
                carried++;
                break;
            }
        }
        for (ServerPlayer p : three) {
            if (!RIDING.containsKey(p.getUUID())) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_rose", carried, InsideRules.SPOKE_EVERY / 20), true);
            }
        }
    }

    static void ride(ServerPlayer p) {
        RIDING.put(p.getUUID(), p.server.getTickCount() + Stacks.RIDE);
        p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, Stacks.RIDE + 10, 5, false, false, false));
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2f, 0.5f);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 2f, 0.4f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.lift_riding"), true);
        Inside.sync(p, Stacks.RIDE + 40);
    }

    static void riders(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Integer>> it = RIDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !Inside.in(p.level())) {
                it.remove();
                continue;
            }
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() - 0.5, p.getZ(), 3, 0.4, 0.2, 0.4, 0.02);
            if (server.getTickCount() < e.getValue()) continue;
            it.remove();
            arrive(p);
        }
    }

    /** Into the chamber, near its wall, facing the middle. */
    static boolean arrive(ServerPlayer p) {
        p.removeEffect(MobEffects.LEVITATION);
        p.resetFallDistance();
        boolean ok = Inside.send(p, Bands.HEART_X + 0.5, Bands.HEART_Z + Bands.HEART_R - 10.5, 180f);
        if (ok) {
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false, false));
            p.displayClientMessage(Component.translatable("message.relicforge.inside.arrived_heart"), false);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 3f, 0.4f);
        }
        return ok;
    }

    /** Ticks until ring three's spoke lift next rises (-1 while it doesn't run). */
    static int liftIn(InsideState s) {
        if (!running(s) || s.threeSpokeAt < 0) return -1;
        long ph = InsideRules.spokePhase(s.time, s.threeSpokeAt);
        return (int) (ph <= InsideRules.SPOKE_GATHER ? InsideRules.SPOKE_GATHER - ph : InsideRules.SPOKE_EVERY - ph + InsideRules.SPOKE_GATHER);
    }
}
