package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.FleshPlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.InsideRules.Fever;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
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
 * Ring one's two hazards (blight/archivist-inside-design.md I4A, I9A): the rift where a district's layout rolled one
 * (G3A: one segment of its chain, not every district's fixed gash), which a light bridge spans while a battery beside it is lit and which swallows whoever falls in (spitting them back on the lip,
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
                FleshPlan.Box rift = FleshPlan.of(d).rift, deck = FleshPlan.of(d).bridge;
                if (rift == null) continue;
                int r = RingPlan.start(d) + rift.l0();
                InsideWork.restamp(level, r, rift.z0(), r + rift.l1() - rift.l0() - 1, rift.z1() - 1, RingPlan.FLOOR - 3, RingPlan.FLOOR + 1);
                BlockPos mid = new BlockPos((int) Math.floor(RingPlan.start(d) + rift.midL()), RingPlan.FLOOR + 1,
                        (int) Math.floor(deck == null ? rift.midZ() : deck.midZ()));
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
            int d = com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.district(
                    com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.wrap((int) Math.floor(p.getX())));
            Stacks.arrive(p, d);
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
        FleshPlan.Box rift = FleshPlan.of(d).rift;
        // back up on the lip they fell from: the nearer side of the gash (or, with no rift here, where they went down)
        int toR = r;
        double z = Math.max(-RingPlan.HALF + 2, Math.min(RingPlan.HALF - 3, p.getZ()));
        if (rift != null) {
            boolean before = l < rift.midL();
            toR = RingPlan.start(d) + (before ? rift.l0() - 3 : rift.l1() + 2);
            z = Math.max(rift.z0() + 1.5, Math.min(rift.z1() - 1.5, z));
        }
        double x = p.getX() + RingPlan.toward(r, RingPlan.wrap(toR)) + 0.5 - (p.getX() - Math.floor(p.getX()));
        int y = InsidePlan.top((int) Math.floor(x), (int) Math.floor(z)) + 1;
        p.teleportTo(level, x, y, z, p.getYRot(), p.getXRot());
        p.setDeltaMovement(0, 0, 0);
        p.resetFallDistance();
        p.hurtMarked = true;
        p.hurt(ModDamageTypes.source(level, ModDamageTypes.DIGESTED, null), InsideRules.SWALLOWED);
        Beyond.spendShare(p, InsideRules.SWALLOW_SHARE);
        Beyond.sync(p);
        InsideCues.swallowed(level, x, y, z);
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
        for (int i = 0; i < RingPlan.BATTERY_COUNT; i++) {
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
                if (t % 5 == 0) InsideCues.feverRising(level, p);
                continue;
            }
            if (t % 4 == 0) InsideCues.feverSurge(level, p, safe);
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
            for (int i = 0; i < RingPlan.BATTERY_COUNT; i++) {
                if (s.progress.battery(d, i) < InsideRules.LIT) continue;
                Feature f = RingPlan.feature(Kind.BATTERY, d, i);
                BlockPos c = Inside.at(f);
                InsideCues.feverShield(level, c.getX() + 0.5, InsidePlan.top(c.getX(), c.getZ()), c.getZ() + 0.5, InsideRules.FEVER_SHIELD,
                        (int) (t / 10 % 2));
            }
        }
    }
}
