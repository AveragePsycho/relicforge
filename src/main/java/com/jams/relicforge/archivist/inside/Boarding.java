package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.fight.ArchivistFight;
import com.jams.relicforge.archivist.fight.FightData;
import com.jams.relicforge.archivist.fight.TakenGround;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.fight.CoreShape;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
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
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Getting in (blight/archivist-inside-design.md I1A: ride the ground it takes). Through the Return its arms keep taking
 * ground, reaching for whoever carries the most Font (it smells what was taken from it); a ring of light marks the core
 * while the arm lowers, and everyone standing on it when the arm closes rides up with it through the tear, then is taken
 * inside, onto that same ground grafted onto ring one. Anyone carrying enough can call a taking under themselves
 * ({@link #call}). Act 1's taken ground is grafted on the first time anyone goes in ({@link #firstEntry}).
 */
@Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID)
public final class Boarding {
    private Boarding() {}

    /** Act 1's cores take at most this many graft slots, so boarding ground always finds one. */
    static final int ACT1_SLOTS = 12;
    /** Ticks into a ride when the core's kept blocks are grafted on (the taking is done by then). */
    static final int GRAFT_AT = 200;
    /** The white fade's length, starting this long before the ride ends. */
    static final int FADE = 100, FADE_BEFORE = 50;

    /** A boarder on their way up. */
    private static final class Ride {
        final UUID player;
        final int core, surface;
        final BoardingSeat seat;
        final double ox, oz;
        final long start;
        int[] slot;
        boolean grafted, faded;

        Ride(UUID player, int core, int surface, BoardingSeat seat, double ox, double oz, long start) {
            this.player = player;
            this.core = core;
            this.surface = surface;
            this.seat = seat;
            this.ox = ox;
            this.oz = oz;
            this.start = start;
        }
    }

    private static final List<Ride> RIDES = new ArrayList<>();
    /** Cores an arm is coming down on for boarding, and whom it came for. */
    private static final Map<Integer, UUID> REACHING = new HashMap<>();
    private static long nextReach;
    /** Game time the Return's inside piece last ticked boarding (takings close on ground only while it runs). */
    private static long activeAt = Long.MIN_VALUE;
    /** Boarders who found every slot taken land on these in turn. */
    private static int overflow;

    static {
        ArchivistFight.gripped = Boarding::gripped;
    }

    /** Loads this class (and its hook into the takings). */
    static void init() {}

    static void clear() {
        RIDES.clear();
        REACHING.clear();
        nextReach = 0;
        activeAt = Long.MIN_VALUE;
    }

    /**
     * A tick of the Return fought inside (the set piece calls it): the arms and takings carry on, one reaches for the
     * Font's top carrier every so often, and boarders ride up and are taken in.
     */
    public static void tick(ServerLevel level, long clock) {
        activeAt = level.getGameTime();
        ArchivistFight.returnTick(level);
        if (clock >= nextReach) {
            nextReach = clock + (reach(level) ? InsideRules.BOARD_EVERY : 200);
        }
        if (level.getGameTime() % 5 == 0) rings(level);
        rides(level);
    }

    /** Reaches for whoever carries the most Font (at least enough to smell). */
    static boolean reach(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ServerPlayer best = null;
        double most = InsideRules.SMELLS;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isPassenger()) continue;
            double s = Beyond.share(server, p.getUUID());
            if (s >= most) {
                most = s;
                best = p;
            }
        }
        if (best == null) return false;
        int core = ArchivistFight.takeNear(level, best, InsideRules.BOARD_NEAR, InsideRules.BOARD_FAR);
        if (core < 0) return false;
        REACHING.put(core, best.getUUID());
        best.displayClientMessage(Component.translatable("message.relicforge.inside.reaching"), false);
        level.playSound(null, best.blockPosition(), SoundEvents.WARDEN_SNIFF, SoundSource.HOSTILE, 3f, 0.5f);
        return true;
    }

    /**
     * Calls a taking right under {@code p} by pouring Font into the ground (sneak + use, empty hand, while the Return
     * is fought inside). False if they carry too little, or the ground there can't be taken.
     */
    public static boolean call(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        MinecraftServer server = p.server;
        if (level.getGameTime() - activeAt > 40 || level != server.overworld()) return false;
        for (int id : REACHING.keySet()) {
            FightData.Core c = FightData.of(server).core(id);
            if (c != null && !c.lifted && on(c, p)) {
                p.displayClientMessage(Component.translatable("message.relicforge.inside.already_reaching"), true);
                return true;
            }
        }
        if (Beyond.share(server, p.getUUID()) < InsideRules.CALL) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.call_short", (int) Math.round(InsideRules.CALL * 100)), true);
            return true;
        }
        int core = ArchivistFight.takeNear(level, p, 0, 3);
        if (core < 0) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.call_nowhere"), true);
            return true;
        }
        Beyond.spendShare(p, InsideRules.CALL);
        REACHING.put(core, p.getUUID());
        level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.2, p.getZ(), 30, 0.4, 0.1, 0.4, 0.2);
        level.playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.5f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.called"), false);
        return true;
    }

    /** Test: an arm comes down right under {@code p} now (the Return must be fought inside). */
    public static boolean boardNow(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (level.getGameTime() - activeAt > 40 || level != p.server.overworld()) return false;
        int core = ArchivistFight.takeNear(level, p, 0, 3);
        if (core < 0) return false;
        REACHING.put(core, p.getUUID());
        return true;
    }

    /** A ring of light round each core an arm is lowering onto. */
    static void rings(ServerLevel level) {
        FightData d = FightData.of(level.getServer());
        Iterator<Map.Entry<Integer, UUID>> it = REACHING.entrySet().iterator();
        while (it.hasNext()) {
            FightData.Core c = d.core(it.next().getKey());
            if (c == null || c.lifted) {
                it.remove();
                continue;
            }
            CoreShape s = c.shape;
            int n = Math.max(24, s.radius() * 5);
            double phase = level.getGameTime() * 0.05;
            for (int k = 0; k < n; k++) {
                double a = phase + k * Math.PI * 2 / n;
                double x = s.cx() + 0.5 + Math.cos(a) * s.radius(), z = s.cz() + 0.5 + Math.sin(a) * s.radius();
                level.sendParticles(ParticleTypes.END_ROD, x, c.surface + 1.2, z, 1, 0, 0.4, 0, 0.01);
            }
        }
    }

    /** Whether {@code p} stands on core {@code c}'s ground. */
    static boolean on(FightData.Core c, ServerPlayer p) {
        int bx = (int) Math.floor(p.getX()), bz = (int) Math.floor(p.getZ());
        return c.shape.depthAt(bx, bz) > 0 && p.getY() > c.surface - 4 && p.getY() < c.surface + 14;
    }

    /** A taking arm has closed: everyone on its ground (while the Return is fought inside) rides up with it. */
    static void gripped(ServerLevel level, FightData.Core c) {
        if (level.getGameTime() - activeAt > 40 || ArchivistState.of(level.getServer()).stage() != Stage.RETURN) return;
        REACHING.remove(c.id);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isPassenger() || !on(c, p)) continue;
            BoardingSeat seat = InsideContent.SEAT.get().create(level);
            if (seat == null) continue;
            offMiddle(c, p);
            seat.on(c.id, p.getX(), p.getY(), p.getZ());
            level.addFreshEntity(seat);
            if (!p.startRiding(seat, true)) {
                seat.discard();
                continue;
            }
            // if anything breaks the ride, they come down gently
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, InsideRules.RIDE + 400, 0, false, false, false));
            RIDES.add(new Ride(p.getUUID(), c.id, c.surface, seat, p.getX() - c.shape.cx() - 0.5, p.getZ() - c.shape.cz() - 0.5,
                    level.getGameTime()));
            p.displayClientMessage(Component.translatable("message.relicforge.inside.riding"), true);
        }
    }

    /**
     * The ground hangs from the arm's fingertip, right over its middle: anyone stood there would ride up looking into
     * the finger, so they're stepped out from under it first.
     */
    static void offMiddle(FightData.Core c, ServerPlayer p) {
        double mx = c.shape.cx() + 0.5, mz = c.shape.cz() + 0.5, dx = p.getX() - mx, dz = p.getZ() - mz;
        double d = Math.hypot(dx, dz), want = Math.min(UNDER_FINGER, c.shape.radius() - 1.5);
        if (want <= 0 || d >= want) return;
        if (d < 0.1) {
            double yaw = Math.toRadians(p.getYRot());
            dx = -Math.sin(yaw);
            dz = Math.cos(yaw);
            d = 1;
        }
        double x = mx + dx / d * want, z = mz + dz / d * want;
        if (c.shape.depthAt((int) Math.floor(x), (int) Math.floor(z)) <= 0) return;
        p.teleportTo(x, p.getY(), z);
    }

    /** How far from the middle a boarder is stepped, clear of the fingertip. */
    static final double UNDER_FINGER = 5;

    /** Boarders rising: the ground is grafted inside as they near the top; the white takes them; they're in. */
    static void rides(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ServerLevel inside = Inside.level(server);
        Iterator<Ride> it = RIDES.iterator();
        while (it.hasNext()) {
            Ride r = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(r.player);
            long age = level.getGameTime() - r.start;
            if (p == null || inside == null || p.getVehicle() != r.seat) {
                r.seat.releasing = true;
                r.seat.discard();
                it.remove();
                continue;
            }
            if (!r.grafted && age >= GRAFT_AT && !ArchivistFight.taking()) {
                r.grafted = true;
                r.slot = graftOrSlot(inside, r.core, r.surface);
            }
            if (!r.faded && age >= InsideRules.RIDE - FADE_BEFORE) {
                r.faded = true;
                Inside.sync(p, FADE);
                level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.5f, 0.5f);
            }
            if (age < InsideRules.RIDE) continue;
            if (r.slot == null) r.slot = graftOrSlot(inside, r.core, r.surface);
            InsideWork.finishGrafts(inside);
            double x = r.slot[0] + 0.5 + clamp(r.ox, InsideWork.GRAFT_R - 2), z = r.slot[1] + 0.5 + clamp(r.oz, InsideWork.GRAFT_R - 2);
            z = Math.max(-RingPlan.HALF + 3, Math.min(RingPlan.HALF - 3, z));
            r.seat.releasing = true;
            it.remove();
            p.removeEffect(MobEffects.SLOW_FALLING);
            Inside.send(p, x, z, p.getYRot());
            r.seat.discard();
        }
    }

    private static double clamp(double v, double m) {
        return Math.max(-m, Math.min(m, v));
    }

    /** Grafts the core on if it can be; else a slot in turn to land on. */
    static int[] graftOrSlot(ServerLevel inside, int core, int surface) {
        int[] at = TakenGround.load(inside.getServer(), core) == null ? null : InsideWork.graft(inside, core, surface);
        if (at != null) return at;
        List<int[]> slots = RingPlan.graftSlots();
        return slots.get(Math.floorMod(overflow++, slots.size()));
    }

    /** The first time anyone goes in: Act 1's taken ground is grafted on, in the order it was taken. */
    static void firstEntry(MinecraftServer server) {
        ServerLevel inside = Inside.level(server);
        if (inside == null) return;
        InsideState s = InsideState.of(server);
        for (FightData.Core c : FightData.of(server).cores) {
            if (s.grafts.size() >= ACT1_SLOTS) return;
            if (!c.lifted || c.putBack || s.grafted.contains(c.id)) continue;
            InsideWork.graft(inside, c.id, c.surface);
        }
    }

    /** Boarders can't get off mid-air; only when the white takes them. */
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof BoardingSeat seat && !seat.releasing && seat.isAlive()
                && !event.getLevel().isClientSide) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clear();
    }

    /** Ticks a rider has been riding, or -1 (the HUD and commands). */
    public static long riding(ServerPlayer p) {
        for (Ride r : RIDES) if (r.player.equals(p.getUUID())) return p.level().getGameTime() - r.start;
        return -1;
    }

    static BlockPos coreMiddle(FightData.Core c) {
        return new BlockPos(c.shape.cx(), c.surface, c.shape.cz());
    }
}
