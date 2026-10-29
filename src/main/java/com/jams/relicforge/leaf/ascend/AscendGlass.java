package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.leaf.LeafPaths;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Glasswork (New Leaf, a new Path with its Illumination; depth pass step 5e). The rule: a third of your health, but
 * panes of glass ({@link PathRules#GLASS_PANES}) each take a whole blow and regrow one at a time once you've gone a
 * while unhit; everything you deal lands half again as hard. A pane breaking is heard and seen (glass shattering off
 * you), one regrowing chimes. Branches: Pane (Quick Glaze, Frosted, Glazier; Leaded Glass: four panes), Shard
 * (Splinters, Glass Rain; Shatter: a breaking pane bursts), Lens (Lens Flare, Magnify; Burning Glass: every pane up,
 * relics forty percent harder). Trials: a hundred blows taken on panes, fifty kills with every pane up, a boss downed
 * with a pane still standing, twenty kills under a third of your health.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendGlass {
    private AscendGlass() {}

    static final int PALE = 0xA8D8E8;
    private static final UUID HEALTH = LeafPaths.modifierId("leaf/glass_health");
    /** Quick Glaze: a pane regrows this much sooner. Leaded Glass: one more pane. */
    static final double QUICK_GLAZE = 0.7;
    /** Frosted: a breaking pane slows what struck it (ticks). */
    static final int FROSTED_TICKS = 60;
    /** Splinters: what a breaking pane cuts its striker for (flat, and of the blow it took). Shatter: what it bursts for round you. */
    static final float SPLINTERS = 2, SHATTER = 4;
    static final double SPLINTER_SHARE = 0.10, SHATTER_SHARE = 0.25, SHATTER_RANGE = 4, GLASS_RAIN_RANGE = 3;
    static final float GLASS_RAIN = 3;
    /** Lens Flare and Burning Glass: relic hits with every pane up. */
    static final double LENS_FLARE = 1.10, BURNING_GLASS = 1.40;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        int panes = -1;
        long lastHit, lastRegrow;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.GLASSWORK, id);
    }

    static int max(ServerPlayer p) {
        return PathRules.GLASS_PANES + (has(p, "leaded_glass") ? 1 : 0);
    }

    private static Live live(ServerPlayer p) {
        Live l = LIVE.of(p);
        if (l.panes < 0) l.panes = max(p);
        return l;
    }

    /** Whether every pane stands. */
    static boolean whole(ServerPlayer p) {
        return live(p).panes >= max(p);
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p || !whole(p)) return 1;
        if (has(p, "burning_glass")) return BURNING_GLASS;
        return has(p, "lens_flare") ? LENS_FLARE : 1;
    }

    private static void shards(LivingEntity at, int count) {
        if (at.level() instanceof ServerLevel level)
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), at.getX(), at.getY() + at.getBbHeight() * 0.6,
                    at.getZ(), count, 0.4, 0.5, 0.4, 0.15);
    }

    /** A pane takes the whole blow. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.GLASSWORK) || event.getAmount() <= 0) return;
        DamageSource src = event.getSource();
        if (src.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || p.invulnerableTime > 10 || p.isCreative()) return;
        if (src.getEntity() == null && !src.is(DamageTypeTags.IS_EXPLOSION) && !src.is(DamageTypeTags.IS_PROJECTILE)) return;
        Live l = live(p);
        long now = p.level().getGameTime();
        l.lastHit = now;
        if (l.panes <= 0) return;
        l.panes--;
        event.setCanceled(true);
        p.invulnerableTime = 20;
        shards(p, 24);
        p.level().playSound(null, p.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1f, 0.9f + p.getRandom().nextFloat() * 0.2f);
        AscendService.advance(p, "glass_panes", 1);
        LivingEntity striker = src.getEntity() instanceof LivingEntity e && e != p ? e : null;
        if (striker != null && has(p, "frosted")) striker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, FROSTED_TICKS, 1));
        if (striker != null && has(p, "splinters"))
            striker.hurt(p.damageSources().thorns(p), SPLINTERS + (float) (event.getAmount() * SPLINTER_SHARE));
        if (has(p, "shatter")) {
            float burst = SHATTER + (float) (event.getAmount() * SHATTER_SHARE);
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(SHATTER_RANGE))) {
                if (!Allies.foe(p, m)) continue;
                m.hurt(p.damageSources().thorns(p), burst);
                m.knockback(0.6, p.getX() - m.getX(), p.getZ() - m.getZ());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.GLASSWORK))
            event.setAmount(event.getAmount() * (float) PathRules.GLASS_DEALT);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.GLASSWORK)) if (live(p).panes > 0) AscendService.advance(p, "glass_boss", 1);
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k == null || !AscendKit.walks(k, Path.GLASSWORK)) return;
        if (whole(k)) AscendService.advance(k, "glass_full", 1);
        if (k.getHealth() < k.getMaxHealth() / 3) AscendService.advance(k, "glass_edge", 1);
        if (has(k, "glass_rain")) {
            shards(dead, 16);
            for (Mob m : dead.level().getEntitiesOfClass(Mob.class, dead.getBoundingBox().inflate(GLASS_RAIN_RANGE)))
                if (m != dead && Allies.foe(k, m)) m.hurt(k.damageSources().thorns(k), GLASS_RAIN);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 4) return;
        boolean glass = AscendKit.walks(p, Path.GLASSWORK);
        // A third of your health (rebuilt here, as every Path's modifiers are; off again on any other Path).
        float was = p.getMaxHealth();
        LeafPaths.modifier(p, Attributes.MAX_HEALTH, HEALTH, glass ? PathRules.GLASS_HEALTH - 1 : 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        if (!glass) {
            if (p.getMaxHealth() > was) p.heal(p.getMaxHealth() - was);
            return;
        }
        Live l = live(p);
        long now = p.level().getGameTime();
        int max = max(p);
        if (l.panes > max) l.panes = max;
        double every = PathRules.GLASS_REGROW * (has(p, "quick_glaze") ? QUICK_GLAZE : 1);
        if (l.panes < max && now - l.lastHit >= PathRules.GLASS_CALM && now - l.lastRegrow >= every) {
            l.panes++;
            l.lastRegrow = now;
            p.level().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.4f);
            AscendKit.motes(p, PALE, 6, 0.7f);
        }
        if (has(p, "glazier") && l.panes == max && p.tickCount % 40 == 4) p.heal(1);
    }
}
