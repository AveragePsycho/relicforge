package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Tidebound's Ascendancy (New Leaf depth pass, step 5b). Roots: Gills, Salt Skin, Brine. Depths thrives deep and
 * in the Abyss, Current makes water relics drag and pull, Rain carries the water with it. Trials: five hundred blocks
 * swum in the Abyss, five thousand swum anywhere, thirty kills in the rain, and a boss brought down from the water.
 * Tells: bubbles and drips.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendTide {
    private AscendTide() {}

    static final int SEA = 0x2A6AB0;
    /** Crush Depth: relics on foes in water. Eddy: water relics on foes in water. Drag: how long they slow. */
    static final double CRUSH_DEPTH = 1.15, EDDY = 1.2;
    static final int DRAG_TICKS = 20;
    /** Undertow: how far a water relic hit pulls its foe toward you. */
    static final double UNDERTOW = 1.5;
    /** Pressure Native: in the Abyss, relics hit this much harder and blows land this much softer. */
    static final double NATIVE_DEALT = 1.3, NATIVE_TAKEN = 0.8;
    /** Trials' lengths (blocks). */
    static final int ABYSS_SWIM = 500, SWIM = 5000;

    private static final class Live {
        Vec3 last;
        double swum, abyssSwum;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.TIDEBOUND, id);
    }

    static boolean abyss(LivingEntity e) {
        return e.level().dimension() == BackroomsLevels.ABYSS.key();
    }

    /** The Path's "in water": in it, or (Downpour) out in the rain. */
    public static boolean wet(ServerPlayer p) {
        if (p.isInWaterOrBubble()) return true;
        return has(p, "downpour") && AscendHooks.rainy(p);
    }

    private static boolean water(CastContext ctx) {
        return ctx.genome().elements().contains("water");
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p) return 1;
        double f = 1;
        boolean wetFoe = target.isInWaterOrBubble();
        if (wetFoe && has(p, "crush_depth")) f *= CRUSH_DEPTH;
        if (abyss(p) && has(p, "pressure_native")) f *= NATIVE_DEALT;
        if (water(ctx) && Allies.foe(p, target)) {
            if (wetFoe && has(p, "eddy")) f *= EDDY;
            if (has(p, "drag")) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DRAG_TICKS, 1));
            if (has(p, "undertow") && !AscendKit.boss(target)) {
                Vec3 to = p.position().subtract(target.position());
                double d = to.length();
                if (d > 2) {
                    Vec3 pull = to.normalize().scale(Math.min(UNDERTOW, d - 1.5) * 0.45);
                    target.push(pull.x, Math.max(0.1, pull.y), pull.z);
                    target.hurtMarked = true;
                }
            }
        }
        return f;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && abyss(p) && has(p, "pressure_native"))
            event.setAmount(event.getAmount() * (float) NATIVE_TAKEN);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (event.getSource().getEntity() instanceof ServerPlayer k && AscendKit.walks(k, Path.TIDEBOUND) && AscendHooks.rainy(k))
            AscendService.advance(k, "tide_storm", 1);
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.TIDEBOUND)) if (p.isInWaterOrBubble()) AscendService.advance(p, "tide_boss", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        if (!AscendKit.walks(p, Path.TIDEBOUND) || !p.isAlive()) return;
        Live l = LIVE.of(p);
        Vec3 now = p.position();
        if (l.last != null && p.isInWater() && !p.isPassenger()) {
            double d = Math.min(8, l.last.distanceTo(now));
            l.swum += d;
            if (abyss(p)) l.abyssSwum += d;
            if (l.swum >= 10) {
                AscendService.advance(p, "tide_swim", (int) l.swum);
                l.swum -= (int) l.swum;
            }
            if (l.abyssSwum >= 10) {
                AscendService.advance(p, "tide_abyss", (int) l.abyssSwum);
                l.abyssSwum -= (int) l.abyssSwum;
            }
        }
        l.last = now;
        // Abyssal Sight: clear eyes under water (kept well above the flicker threshold).
        if (has(p, "abyssal_sight") && p.isEyeInFluid(FluidTags.WATER)) {
            MobEffectInstance nv = p.getEffect(MobEffects.NIGHT_VISION);
            if (nv == null || nv.getDuration() < 220) p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, true, false, false));
        }
    }
}
