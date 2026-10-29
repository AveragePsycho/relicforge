package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.martial.Martial;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Bare Soul's Ascendancy (New Leaf depth pass, step 5b). Roots: Bare Nerve, Open Palms, Second Hide. Unbowed
 * makes the ward (the Path's absorption) bigger and quicker back, Lightfoot runs light, Open Hand fights with arts and
 * nothing to lose. Trials: a Department Head beaten with the ward never broken, fifty kills by art, the ward grown
 * back whole twenty times, and a long fall lived through. Tells: the ward's pale motes, a glassy crack when it breaks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendBare {
    private AscendBare() {}

    static final int PALE = 0xE6DCC2;
    /** Second Hide: how much faster it regrows; Wardstone: how much bigger it is. */
    static final double SECOND_HIDE = 2, WARDSTONE = 1.5;
    /** Breathe In: the ward regrows this long after the last hit taken (ticks). */
    static final int BREATHE = 60;
    /** Bare Bastion: the share of the ward a kill grows back. */
    static final double BASTION = 0.25;
    /** Soft Landing: falls hurt this much. */
    static final double SOFT_LANDING = 0.5;
    /** Empty Hands and Nothing to Lose: what arts hit for; Ward Breaker: ward an art hit grows back. */
    static final double EMPTY_HANDS = 1.1, NOTHING_TO_LOSE = 1.4, WARD_BREAKER = 1;
    /** Shatter Back: how far foes are thrown off when the ward breaks. */
    static final double SHATTER = 4;
    /** Trials: kills by art, full regrowths, a fall this long, how soon after an art hit a death counts as the art's. */
    static final int FALL = 30, ART_CREDIT = 10;

    private static final class Live {
        long lastBreak = Long.MIN_VALUE / 2, fellAt = Long.MIN_VALUE;
        boolean wasFull;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);
    /** Who last struck each creature with an art, and when (entity id -> {uuid, time}). */
    private static final Map<Integer, Object[]> ART_HITS = new HashMap<>();

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.BARE_SOUL, id);
    }

    // ---- what the Path's own code asks ---------------------------------------------------------------------------------

    public static double wardBy(ServerPlayer p) {
        return has(p, "wardstone") ? WARDSTONE : 1;
    }

    public static double regrowBy(ServerPlayer p) {
        return has(p, "second_hide") ? SECOND_HIDE : 1;
    }

    /** Breathe In: the ward regrows mid-fight once no hit has landed for a few seconds. */
    public static boolean breathes(ServerPlayer p, PlayerStats st, long now) {
        return has(p, "breathe_in") && now - st.lastHurt() >= BREATHE;
    }

    /** The ward grew back whole (the regrowth trial, once per filling). */
    public static void regrown(ServerPlayer p) {
        Live l = LIVE.of(p);
        if (l.wasFull) return;
        l.wasFull = true;
        AscendService.advance(p, "bare_regrow", 1);
    }

    /** Unencumbered: arts cost nothing while sprinting. */
    static double artCostBy(ServerPlayer p) {
        return p.isSprinting() && has(p, "unencumbered") ? 0 : 1;
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (!Martial.is(ctx.genome()) || target == p) return 1;
        ART_HITS.put(target.getId(), new Object[] {p.getUUID(), p.level().getGameTime()});
        if (ART_HITS.size() > 512) ART_HITS.values().removeIf(o -> p.level().getGameTime() - (long) o[1] > 200);
        double f = 1;
        if (has(p, "empty_hands")) f *= EMPTY_HANDS;
        if (p.getAbsorptionAmount() <= 0 && has(p, "nothing_to_lose")) f *= NOTHING_TO_LOSE;
        if (has(p, "ward_breaker")) {
            double cap = SpatialCore.get(p).map(core -> com.jams.relicforge.leaf.LeafPaths.bareWard(p, core)).orElse(0.0);
            if (p.getAbsorptionAmount() < cap) p.setAbsorptionAmount((float) Math.min(cap, p.getAbsorptionAmount() + WARD_BREAKER));
        }
        return f;
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.BARE_SOUL)) return;
        float ward = p.getAbsorptionAmount();
        if (ward <= 0) return;
        LIVE.of(p).wasFull = false;
        if (event.getAmount() < ward) return;
        // The ward breaks: a glassy crack, and Shatter Back throws foes off.
        LIVE.of(p).lastBreak = p.level().getGameTime();
        p.level().playSound(null, p.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.6f, 1.4f);
        AscendKit.motes(p, PALE, 10, 1f);
        if (has(p, "shatter_back")) {
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(SHATTER))) {
                if (m.distanceTo(p) > SHATTER || !Allies.foe(p, m)) continue;
                m.knockback(1.0, p.getX() - m.getX(), p.getZ() - m.getZ());
                m.hurtMarked = true;
            }
        }
    }

    @SubscribeEvent
    public static void fell(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.BARE_SOUL)) return;
        if (has(p, "soft_landing")) event.setDamageMultiplier(event.getDamageMultiplier() * (float) SOFT_LANDING);
        if (event.getDistance() >= FALL) LIVE.of(p).fellAt = p.level().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity dead = event.getEntity();
        long now = dead.level().getGameTime();
        if (dead instanceof ServerPlayer p) {
            Live l = LIVE.peek(p);
            if (l != null) l.fellAt = Long.MIN_VALUE;
            return;
        }
        Object[] art = ART_HITS.remove(dead.getId());
        if (art != null && now - (long) art[1] <= ART_CREDIT && dead.level().getPlayerByUUID((UUID) art[0]) instanceof ServerPlayer p)
            AscendService.advance(p, "bare_arts", 1);
        if (event.getSource().getEntity() instanceof ServerPlayer k && has(k, "bare_bastion")) {
            double cap = SpatialCore.get(k).map(core -> com.jams.relicforge.leaf.LeafPaths.bareWard(k, core)).orElse(0.0);
            if (k.getAbsorptionAmount() < cap) {
                k.setAbsorptionAmount((float) Math.min(cap, k.getAbsorptionAmount() + cap * BASTION));
                AscendKit.motes(k, PALE, 6, 0.8f);
            }
        }
        if (AscendKit.head(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.BARE_SOUL))
                if (now - LIVE.of(p).lastBreak > AscendKit.FIGHT_TICKS) AscendService.advance(p, "bare_head", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        Live l = LIVE.peek(p);
        if (l == null || l.fellAt == Long.MIN_VALUE || !p.isAlive()) return;
        if (p.level().getGameTime() - l.fellAt >= 20) {
            l.fellAt = Long.MIN_VALUE;
            AscendService.advance(p, "bare_fall", 1);
        }
    }
}
