package com.jams.relicforge.strange;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Strange side step 3 (RM12 House Rule): a relic with the house_rule motif keeps one rule of its own, fixed by its seed:
 * don't sprint, don't look back (a turn of more than {@value #LOOK_BACK} degrees inside half a second), or don't stand
 * still ({@value #STILL_TICKS} ticks without moving). Kept, the relic's power climbs over the rule's seconds; broken, the
 * relic locks for its lockout and the climb starts over. Nothing says which rule it is: the only tell is a low note, to
 * the bearer alone, when it breaks. A relic is watched from its first cast, and forgotten five minutes after its last.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HouseRules {
    private HouseRules() {}

    public enum Rule { NO_SPRINTING, NO_LOOKING_BACK, NO_STANDING_STILL }

    static final float LOOK_BACK = 140;
    static final int STILL_TICKS = 60, CHECK = 5, FORGET = 6000;

    /** The rule a relic of seed {@code seed} keeps. */
    public static Rule of(long seed) {
        return Rule.values()[(int) Math.floorMod(seed ^ (seed >>> 29), (long) Rule.values().length)];
    }

    private static final class Watch {
        final Rule rule;
        long keptSince, lastCast, lockedUntil;
        int lockout = 200, still;
        float yawThen;
        double xThen, zThen;

        Watch(Rule rule, long now) {
            this.rule = rule;
            this.keptSince = now;
        }
    }

    private static final Map<UUID, Map<Long, Watch>> WATCHED = new HashMap<>();

    /** The cast's power for its kept rule: 1, climbing to 1 + max over the rule's seconds. */
    public static double power(CastContext ctx, EffectSpec a) {
        if (!(ctx.caster() instanceof ServerPlayer p)) return 1;
        long now = p.level().getGameTime();
        Watch w = WATCHED.computeIfAbsent(p.getUUID(), k -> new HashMap<>())
                .computeIfAbsent(ctx.genome().seed(), s -> new Watch(of(s), now));
        if (w.lastCast == 0) remember(w, p);
        w.lastCast = now;
        w.lockout = (int) Math.round(a.num("lockout", 10) * 20);
        if (now < w.lockedUntil) return 1;
        double full = Math.max(20, a.num("seconds", 60) * 20);
        return 1 + a.num("max", 0.5) * Math.min(1, (now - w.keptSince) / full);
    }

    private static void remember(Watch w, ServerPlayer p) {
        w.yawThen = p.getYRot();
        w.xThen = p.getX();
        w.zThen = p.getZ();
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % CHECK != 0) return;
        Map<Long, Watch> mine = WATCHED.get(p.getUUID());
        if (mine == null) return;
        long now = p.level().getGameTime();
        mine.values().removeIf(w -> now - w.lastCast > FORGET);
        if (mine.isEmpty()) {
            WATCHED.remove(p.getUUID());
            return;
        }
        for (Map.Entry<Long, Watch> e : mine.entrySet()) {
            Watch w = e.getValue();
            boolean moved = Mth.square(p.getX() - w.xThen) + Mth.square(p.getZ() - w.zThen) > 0.01;
            w.still = moved ? 0 : w.still + CHECK;
            boolean broken = switch (w.rule) {
                case NO_SPRINTING -> p.isSprinting();
                case NO_LOOKING_BACK -> Math.abs(Mth.wrapDegrees(p.getYRot() - w.yawThen)) > LOOK_BACK;
                case NO_STANDING_STILL -> w.still >= STILL_TICKS && !p.isSleeping();
            };
            if (p.tickCount % (CHECK * 2) == 0) w.yawThen = p.getYRot();
            w.xThen = p.getX();
            w.zThen = p.getZ();
            if (now < w.lockedUntil) {
                w.keptSince = w.lockedUntil; // the climb starts again once the lockout is over
                continue;
            }
            if (broken) broke(p, e.getKey(), w, now);
        }
    }

    private static void broke(ServerPlayer p, long seed, Watch w, long now) {
        w.lockedUntil = now + w.lockout;
        w.keptSince = w.lockedUntil;
        w.still = 0;
        SpatialCore.get(p).ifPresent(core -> {
            for (int seat = 0; seat < SpatialCore.SEATS; seat++) {
                var g = core.genome(seat);
                if (g != null && g.seed() == seed) core.setCooldown(seat, Math.max(core.cooldown(seat), w.lockout));
            }
        });
        p.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.9f, 0.5f);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        WATCHED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        WATCHED.clear();
    }
}
