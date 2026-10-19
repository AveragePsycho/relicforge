package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.InsideRules.Fever;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Ring one's two hazards (blight/archivist-inside-design.md I4A, I9A): the rift across each district, which a light
 * bridge spans while a battery beside it is lit and which swallows whoever falls in (spitting them back on the lip,
 * scalded and lighter by some Font); and the fever, a heat surge each district the Blight holds runs now and then, which
 * burns anyone not near a lit battery ({@link InsideRules#fever}).
 */
final class Hazards {
    private Hazards() {}

    /** The bridges as they were last drawn, by district bit; -1 before the first look. */
    private static int shownBridges = -1;

    static void clear() {
        shownBridges = -1;
    }

    /** Puts up or takes down the bridges whose batteries changed. */
    static void bridges(ServerLevel level, InsideState s) {
        int now = 0;
        for (int d = 0; d < RingPlan.DISTRICTS; d++) if (s.progress.bridge(d)) now |= 1 << d;
        if (shownBridges != -1 && now != shownBridges) {
            for (int d = 0; d < RingPlan.DISTRICTS; d++) {
                if (((now ^ shownBridges) >> d & 1) == 0) continue;
                int r = RingPlan.rift(d);
                InsideWork.restamp(level, r, -RingPlan.HALF, r + RingPlan.RIFT_LEN - 1, RingPlan.HALF - 1, RingPlan.FLOOR - 3, RingPlan.FLOOR + 1);
                BlockPos mid = new BlockPos(r + RingPlan.RIFT_LEN / 2, RingPlan.FLOOR + 1, 0);
                boolean up = (now >> d & 1) != 0;
                level.playSound(null, mid, up ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 4f, up ? 1.2f : 0.7f);
            }
        }
        shownBridges = now;
    }

    // ---- the rifts ---------------------------------------------------------------------------------------------------

    /** Whoever falls far enough down a rift is swallowed; creatures are simply gone. */
    static void swallow(ServerLevel level, List<ServerPlayer> inside) {
        double under = RingPlan.FLOOR - InsidePlan.SWALLOW;
        for (ServerPlayer p : inside) {
            if (p.getY() >= under || p.isSpectator() || p.isPassenger()) continue;
            spitOut(level, p);
        }
        if (level.getServer().getTickCount() % 20 != 0) return;
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Player || e.getY() >= under - 16) continue;
            if (e instanceof LivingEntity) e.discard();
        }
    }

    static void spitOut(ServerLevel level, ServerPlayer p) {
        if (Bands.ring(p.getZ()) == 3) {
            // off ring three's edge: down to ring two below it, by the same district (T6A)
            int d = Math.floorMod((int) Math.floor(p.getX()) - Bands.THREE_OFFSET, Bands.THREE_LEN) * 6 / Bands.THREE_LEN;
            Stacks.arrive(p, Math.min(5, d));
            return;
        }
        if (Bands.ring(p.getZ()) != 1) {
            // ring two has no rifts yet: whoever falls off it is put back on its floor where they were
            p.teleportTo(level, p.getX(), RingPlan.FLOOR + 1, Math.max(Bands.TWO_Z - Bands.TWO_HALF + 2, Math.min(Bands.TWO_Z + Bands.TWO_HALF - 3, p.getZ())),
                    p.getYRot(), p.getXRot());
            p.setDeltaMovement(0, 0, 0);
            p.resetFallDistance();
            return;
        }
        int r = RingPlan.wrap((int) Math.floor(p.getX()));
        int d = RingPlan.district(r), l = RingPlan.local(r);
        int rift = RingPlan.rift(d);
        // back up on the lip they fell from: the nearer side of the gash
        boolean before = l < RingPlan.RIFT_AT + RingPlan.RIFT_LEN / 2;
        int toR = before ? rift - 3 : rift + RingPlan.RIFT_LEN + 2;
        double x = p.getX() + RingPlan.toward(r, RingPlan.wrap(toR)) + 0.5 - (p.getX() - Math.floor(p.getX()));
        double z = Math.max(-RingPlan.HALF + 2, Math.min(RingPlan.HALF - 3, p.getZ()));
        int y = InsidePlan.top((int) Math.floor(x), (int) Math.floor(z)) + 1;
        p.teleportTo(level, x, y, z, p.getYRot(), p.getXRot());
        p.setDeltaMovement(0, 0, 0);
        p.resetFallDistance();
        p.hurtMarked = true;
        p.hurt(ModDamageTypes.source(level, ModDamageTypes.DIGESTED, null), InsideRules.SWALLOWED);
        Beyond.spendShare(p, InsideRules.SWALLOW_SHARE);
        Beyond.sync(p);
        level.sendParticles(ParticleTypes.SOUL, x, y + 0.5, z, 20, 0.6, 0.6, 0.6, 0.05);
        level.playSound(null, p.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1f, 0.5f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.swallowed"), true);
    }

    // ---- the fever ---------------------------------------------------------------------------------------------------

    /** The fever's phase where {@code p} stands now. */
    static Fever feverAt(InsideState s, ServerPlayer p) {
        if (Bands.ring(p.getZ()) != 1) return Fever.NONE;
        int d = RingPlan.district(RingPlan.wrap((int) Math.floor(p.getX())));
        return InsideRules.fever(s.time, d, s.progress.districtClean(d));
    }

    static int feverLeft(InsideState s, ServerPlayer p) {
        if (Bands.ring(p.getZ()) != 1) return 0;
        int d = RingPlan.district(RingPlan.wrap((int) Math.floor(p.getX())));
        return InsideRules.feverLeft(s.time, d, s.progress.districtClean(d));
    }

    /** Whether a lit battery of {@code p}'s district is near enough to shield them. */
    static boolean shielded(InsideState s, ServerPlayer p) {
        int r = RingPlan.wrap((int) Math.floor(p.getX()));
        int d = RingPlan.district(r);
        for (int i = 0; i < RingPlan.BATTERIES.length; i++) {
            if (s.progress.battery(d, i) < InsideRules.LIT) continue;
            Feature f = RingPlan.feature(Kind.BATTERY, d, i);
            if (Math.hypot(RingPlan.toward(f.r(), r), p.getZ() - f.z()) <= InsideRules.FEVER_SHIELD) return true;
        }
        return false;
    }

    static void fever(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        long t = s.time;
        for (ServerPlayer p : inside) {
            if (p.isSpectator() || Bands.ring(p.getZ()) != 1) continue;
            int d = RingPlan.district(RingPlan.wrap((int) Math.floor(p.getX())));
            boolean clean = s.progress.districtClean(d);
            Fever f = InsideRules.fever(t, d, clean), was = InsideRules.fever(t - 1, d, clean);
            if (f == Fever.NONE) continue;
            boolean safe = shielded(s, p);
            if (f != was) {
                // the turn of a phase: say so, once, and show it at once
                Inside.sync(p, 0);
                p.displayClientMessage(Component.translatable(f == Fever.RISING ? "message.relicforge.inside.fever_rising"
                        : safe ? "message.relicforge.inside.fever_shielded" : "message.relicforge.inside.fever_surge"), false);
                level.playSound(null, p.blockPosition(), f == Fever.RISING ? SoundEvents.WARDEN_HEARTBEAT : SoundEvents.BLAZE_SHOOT,
                        SoundSource.HOSTILE, 2f, f == Fever.RISING ? 0.6f : 0.5f);
            }
            if (f == Fever.RISING) {
                if (t % 20 == 0) level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.4f, 0.7f);
                if (t % 5 == 0) level.sendParticles(ParticleTypes.WHITE_ASH, p.getX(), p.getY() + 1, p.getZ(), 6, 3, 1.5, 3, 0.01);
                continue;
            }
            if (t % 4 == 0) {
                level.sendParticles(safe ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.SMALL_FLAME, p.getX(), p.getY() + 0.4, p.getZ(),
                        safe ? 2 : 5, 2, 0.4, 2, 0.01);
            }
            if (t % 20 != 0) continue;
            if (safe) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.fever_shielded"), true);
            } else {
                p.hurt(ModDamageTypes.source(level, ModDamageTypes.FEVER, null), InsideRules.FEVER_BURN);
                p.displayClientMessage(Component.translatable("message.relicforge.inside.fever_burning"), true);
            }
        }
        // the lit batteries show how far they hold it off while it runs
        if (t % 10 != 0) return;
        for (int d = 0; d < RingPlan.DISTRICTS; d++) {
            if (InsideRules.fever(t, d, s.progress.districtClean(d)) == Fever.NONE) continue;
            for (int i = 0; i < RingPlan.BATTERIES.length; i++) {
                if (s.progress.battery(d, i) < InsideRules.LIT) continue;
                Feature f = RingPlan.feature(Kind.BATTERY, d, i);
                BlockPos c = Inside.at(f);
                for (int k = 0; k < 32; k++) {
                    double a = Math.PI * 2 * (k + (t / 10 % 2) * 0.5) / 32;
                    double x = c.getX() + 0.5 + Math.cos(a) * InsideRules.FEVER_SHIELD, z = c.getZ() + 0.5 + Math.sin(a) * InsideRules.FEVER_SHIELD;
                    level.sendParticles(ParticleTypes.END_ROD, x, InsidePlan.top((int) Math.floor(x), (int) Math.floor(z)) + 1.2, z, 1, 0, 0.1, 0, 0);
                }
            }
        }
    }
}
