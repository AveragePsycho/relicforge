package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.inside.guardian.Guardian;
import com.jams.relicforge.archivist.inside.guardian.GuardianContent;
import com.jams.relicforge.archivist.setpieces.FontMote;
import com.jams.relicforge.core.archivist.inside.GuardianState;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Verb;
import com.jams.relicforge.research.Research;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The rings' guardians, server side (blight/archivist-inside-design.md G5A-G7A; the rules are {@link GuardianState}).
 * {@link #hold} stands between a pour and a ring's batteries: the last battery before the spoke wakes the ring's guardian
 * there instead of taking the Font, and while it lives no battery on the ring takes any. {@link #tick} keeps it in the
 * world (put back if it went missing) and the batteries lit at its waking lit. {@link #beaten} is its death: the guarded
 * battery lights, a Font cache bursts out, everyone near gets Findings, and the ring's cells hold back ({@link #calm}).
 */
public final class Guardians {
    private Guardians() {}

    /** Who counts as near when it falls (Findings, the cache's size). */
    static final double NEAR = 64;
    /** The cache: this many motes, plus this many per player near, of this much share each. */
    static final int CACHE = 6, CACHE_PER = 4;
    static final float CACHE_SHARE = 0.06f;

    /** A pour into battery {@code f} on {@code ring} at {@code pos}: true when the guardian took it (refused or woke). */
    static boolean hold(ServerPlayer p, Feature f, BlockPos pos, int ring) {
        MinecraftServer server = p.server;
        InsideState s = InsideState.of(server);
        RingProgress g = s.ring(ring);
        GuardianState gs = s.guard(ring);
        int k = f.district() * g.BATTERIES + f.index();
        switch (gs.pour(g, k, Inside.onRing(server, ring).size())) {
            case POUR -> {
                return false;
            }
            case HELD -> {
                if (server.getTickCount() % 10 < 4) {
                    InsideCues.guardHeld(p.serverLevel(), Vec3.atCenterOf(pos));
                    p.displayClientMessage(Component.translatable("message.relicforge.inside.guardian_holds_" + ring), true);
                }
                return true;
            }
            case EYES_FIRST -> {
                if (server.getTickCount() % 10 < 4) p.displayClientMessage(Component.translatable("message.relicforge.inside.guardian_eyes_first"), true);
                return true;
            }
            default -> {
                wake(p.serverLevel(), s, ring, k, p.getX());
                return true;
            }
        }
    }

    /** Ring {@code ring}'s guardian wakes over battery {@code k}, at the copy of it nearest {@code nearX}. */
    static void wake(ServerLevel level, InsideState s, int ring, int k, double nearX) {
        RingProgress g = s.ring(ring);
        s.guard(ring).wake(g, k);
        s.setDirty();
        Guardian e = spawn(level, ring, k, nearX);
        Vec3 at = e != null ? e.position() : battery(ring, k, nearX);
        InsideCues.guardWake(level, at, 12, ring);
        level.playSound(null, BlockPos.containing(at), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 4f, 0.5f);
        level.playSound(null, BlockPos.containing(at), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2f, 0.6f);
        Pouring.tellAll(level.getServer(), Component.translatable("message.relicforge.inside.guardian_wakes_" + ring));
    }

    @Nullable
    private static Guardian spawn(ServerLevel level, int ring, int k, double nearX) {
        Guardian e = GuardianContent.create(level, ring);
        if (e == null) return null;
        e.wakeAt(battery(ring, k, nearX));
        e.setHealth(e.getMaxHealth());
        level.addFreshEntity(e);
        return e;
    }

    /** Where battery {@code k} of {@code ring} stands, at its copy nearest {@code nearX} (its middle, on the floor). */
    public static Vec3 battery(int ring, int k, double nearX) {
        int per = ring == 3 ? ScriptoriumPlan.INKWELLS : ring == 2 ? StacksPlan.BATTERY_COUNT : RingPlan.BATTERY_COUNT;
        int d = k / per, i = k % per;
        BlockPos at;
        double x;
        if (ring == 2) {
            Feature f = StacksPlan.feature(Kind.BATTERY, d, i);
            at = Stacks.at(f);
            x = Stacks.nearestCopy(at.getX() + 0.5, nearX);
        } else if (ring == 3) {
            Feature f = ScriptoriumPlan.feature(Kind.BATTERY, d, i);
            at = Scriptorium.at(f);
            x = Scriptorium.nearestCopy(at.getX() + 0.5, nearX);
        } else {
            Feature f = RingPlan.feature(Kind.BATTERY, d, i);
            at = Inside.at(f);
            x = Inside.nearestCopy(at.getX() + 0.5, nearX);
        }
        return new Vec3(x, at.getY(), at.getZ() + 0.5);
    }

    /** A tick while anyone is inside: guardians kept in the world, the batteries lit at their waking held lit. */
    static void tick(MinecraftServer server, ServerLevel level, InsideState s) {
        if (s.time % 20 != 0) return;
        for (int ring = 1; ring <= 3; ring++) {
            GuardianState gs = s.guard(ring);
            if (!gs.awake()) continue;
            gs.hold(s.ring(ring));
            List<Guardian> found = new ArrayList<>();
            for (Entity e : level.getAllEntities()) if (e instanceof Guardian x && x.isAlive() && x.ring() == ring) found.add(x);
            // only ever one: any extra (a copy loaded back in after it was put back) goes
            for (int i = 1; i < found.size(); i++) found.get(i).discard();
            if (!found.isEmpty()) continue;
            List<ServerPlayer> on = Inside.onRing(server, ring);
            if (on.isEmpty()) continue;
            Vec3 at = battery(ring, gs.guarded, on.get(0).getX());
            // put back only where its arena is loaded, so a copy saved in an unloaded chunk can't come back as a second
            if (!level.isLoaded(BlockPos.containing(at))) continue;
            spawn(level, ring, gs.guarded, on.get(0).getX());
        }
    }

    /** Ring {@code ring}'s cells hold back now (its guardian fell a short while ago, G7A). */
    public static boolean calm(MinecraftServer server, int ring) {
        InsideState s = InsideState.of(server);
        return s.guard(ring).calm(s.time);
    }

    /** A guardian died: its battery lights, a Font cache bursts out, everyone near gets Findings, the cells hold back. */
    public static void beaten(Guardian e) {
        if (!(e.level() instanceof ServerLevel level)) return;
        MinecraftServer server = level.getServer();
        InsideState s = InsideState.of(server);
        int ring = e.ring();
        GuardianState gs = s.guard(ring);
        if (!gs.awake()) return;
        RingProgress g = s.ring(ring);
        gs.beat(g, s.time);
        s.setDirty();
        Vec3 at = e.position();
        InsideCues.guardFall(level, at, e.getBbHeight(), ring);
        level.playSound(null, e.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 4f, 0.7f);
        level.playSound(null, e.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.HOSTILE, 2f, 0.8f);
        List<ServerPlayer> near = new ArrayList<>();
        for (ServerPlayer p : Inside.players(server)) if (p.position().distanceToSqr(at) < NEAR * NEAR) near.add(p);
        int motes = CACHE + CACHE_PER * near.size();
        for (int i = 0; i < motes; i++) {
            double ang = Math.PI * 2 * i / motes, r = 1.5 + level.random.nextDouble() * 3.5;
            FontMote.share(level, at.x + Math.cos(ang) * r, at.y + 0.5 + level.random.nextDouble() * 1.5, at.z + Math.sin(ang) * r, CACHE_SHARE);
        }
        String name = switch (ring) {
            case 2 -> "the Curator";
            case 3 -> "the Scrivener";
            default -> "the Phagocyte";
        };
        for (ServerPlayer p : near) {
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            if (near.size() == 1) qs.add(Qualifier.SOLO);
            Research.observe(p, new Deed(Verb.SLAY, "guardian:" + ring, name, 150 + 100 * ring, -1, Research.level(p), qs,
                    Set.of("blight", "boss", "archivist"), near.size(), 1));
        }
        int need = InsideRules.spokeNeeds(Inside.onRing(server, ring).size(), g.battery.length);
        Pouring.tellAll(server, Component.translatable("message.relicforge.inside.guardian_fell_" + ring, g.lit(), need));
        Inside.refresh(level, s);
        Stacks.refresh(level, s);
        Scriptorium.refresh(level, s);
        Inside.syncAll(server, true);
    }
}
