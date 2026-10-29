package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.leaf.margin.MarginRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Rubrics and Seals at work, server side (New Leaf depth pass, step 4). Which are lit is kept on the Spatial Core
 * ({@link SpatialCore#marginKeys}, set by {@link MarginLive}); their numbers are in {@link MarginRules}. Each has one
 * small physical tell, never a line of chat.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MarginKeys {
    private MarginKeys() {}

    /** Whether {@code p} has the Rubric or Seal {@code id} lit. */
    public static boolean has(Player p, String id) {
        if (!(p instanceof ServerPlayer sp)) return false;
        return SpatialCore.get(sp).map(core -> core.marginKeys().contains(id)).orElse(false);
    }

    // ---- melee: Plain Strokes, Bare Knuckle, Wild Swing, Spellblade Pommel -----------------------------------------------

    /** Whether a melee blow from {@code p} may crit at all (Plain Strokes: never). */
    public static boolean mayCrit(ServerPlayer p) {
        return !has(p, "plain_strokes");
    }

    /**
     * A melee blow from {@code p} on {@code victim} after its crit was rolled: what the lit keystones make of it, and
     * their tells.
     */
    public static float melee(ServerPlayer p, LivingEntity victim, float amount, boolean crit, double critMultiplier) {
        java.util.Set<String> keys = SpatialCore.get(p).map(SpatialCore::marginKeys).orElse(java.util.Set.of());
        if (keys.isEmpty()) return amount;
        if (keys.contains("plain_strokes") && victim.getArmorValue() > 0) {
            amount *= (float) MarginRules.plainStrokes(victim.getArmorValue());
            // Tell: flakes of the armour it went straight through.
            burst(p, victim, new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.IRON_NUGGET)), 4, 0.15);
        }
        if (keys.contains("bare_knuckle")) {
            if (!p.getMainHandItem().isEmpty()) amount *= (float) MarginRules.KNUCKLE_HELD;
            else if (crit) {
                amount *= (float) ((critMultiplier + MarginRules.KNUCKLE_CRIT) / critMultiplier);
                // Tell: a puff of chalk off the knuckles.
                burst(p, victim, ParticleTypes.WHITE_ASH, 8, 0.05);
            }
        }
        if (keys.contains("wild_swing")) amount *= (float) wild(p);
        if (crit && keys.contains("spellblade_pommel")) pommel(p, victim);
        return amount;
    }

    /** Wild Swing: a roll for any hit (melee or relic); 1 without it. */
    public static double wild(Player p) {
        if (!has(p, "wild_swing")) return 1;
        double f = MarginRules.wild(p.getRandom().nextDouble());
        // Tell: the hardest and softest rolls leave a mark, a spark or a puff.
        if (p instanceof ServerPlayer sp && (f > 1.6 || f < 0.6) && sp.level() instanceof ServerLevel level)
            level.sendParticles(f > 1.6 ? ParticleTypes.CRIT : ParticleTypes.POOF, sp.getX(), sp.getY() + 1.2, sp.getZ(), 2, 0.2, 0.2, 0.2, 0.02);
        return f;
    }

    private static final Map<UUID, Long> POMMEL = new HashMap<>();

    /** Spellblade Pommel: a melee crit casts the first seated relic, free, now and then. */
    private static void pommel(ServerPlayer p, LivingEntity victim) {
        long now = p.level().getGameTime();
        Long last = POMMEL.get(p.getUUID());
        if (last != null && now - last < MarginRules.SPELLBLADE_EVERY) return;
        SpatialCore.get(p).ifPresent(core -> {
            int seat = firstCastable(core);
            if (seat < 0) return;
            RelicGenome g = core.genome(seat);
            CastProfile profile = core.profile(seat);
            POMMEL.put(p.getUUID(), now);
            // Tell: the relic's glyph-light runs down the blade (a quick enchant glint off the hand).
            burst(p, victim, ParticleTypes.ENCHANTED_HIT, 6, 0.1);
            EffectRunner.fire(CastContext.of(p, g, profile, 1, false, 0));
        });
    }

    /** The first seat holding an instant relic that can be cast. */
    private static int firstCastable(SpatialCore core) {
        for (int seat = 0; seat < SpatialCore.SEATS; seat++) {
            RelicGenome g = core.genome(seat);
            CastProfile pr = core.profile(seat);
            if (g == null || pr == null || !g.isActive() || pr.mode() != CastMode.INSTANT || core.leafDark(seat)) continue;
            return seat;
        }
        return -1;
    }

    // ---- Finesse: Featherweight, Spent Spark, Close Work, Untouched, Shock Bloom ---------------------------------------

    /** A crit's damage factor as the lit keystones leave it (Spent Spark: crits deal nothing extra). */
    public static double critMultiplier(Player p, double base) {
        return has(p, "spent_spark") ? 1 : base;
    }

    /** Close Work: a relic hit's factor by how far the target stands. */
    public static double close(Player p, LivingEntity target) {
        if (!has(p, "close_work")) return 1;
        double d = p.distanceTo(target);
        double f = MarginRules.close(d);
        // Tell: point-blank hits puff a little ring of smoke.
        if (d <= MarginRules.CLOSE_NEAR && p instanceof ServerPlayer sp) burst(sp, target, ParticleTypes.SMOKE, 5, 0.02);
        return f;
    }

    private static final Map<UUID, Long> LAST_HIT = new HashMap<>();

    /** Featherweight: a quarter of melee blows glance off. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attacked(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !has(p, "featherweight")) return;
        var src = event.getSource();
        if (!(src.getEntity() instanceof LivingEntity attacker) || src.getDirectEntity() != attacker || src.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) return;
        if (p.getRandom().nextDouble() >= MarginRules.FEATHER_GLANCE) return;
        event.setCanceled(true);
        // Tell: a pale sweep where the blow slid past.
        if (p.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.SWEEP_ATTACK, p.getX(), p.getY() + 1, p.getZ(), 1, 0, 0, 0, 0);
    }

    /** Untouched: less damage after a quiet spell, more just after a hit. */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void untouched(LivingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !has(p, "untouched") || event.getAmount() <= 0) return;
        long now = p.level().getGameTime();
        Long last = LAST_HIT.put(p.getUUID(), now);
        double f = MarginRules.untouched(last == null ? Long.MAX_VALUE : now - last);
        event.setAmount((float) (event.getAmount() * f));
        // Tell: the first blow after a quiet spell scatters a breath of mist off them.
        if (f < 1 && p.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1, p.getZ(), 4, 0.3, 0.3, 0.3, 0.01);
    }

    /** Shock Bloom: foes your lightning kills burst, the burst jumping on to a few more. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void bloom(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getSource().getEntity() instanceof ServerPlayer p) || !has(p, "shock_bloom")) return;
        if (!"lightning".equals(com.jams.relicforge.stats.StatEffects.elementOf(event.getSource()))) return;
        LivingEntity dead = event.getEntity();
        if (!(dead.level() instanceof ServerLevel level)) return;
        float dmg = (float) Math.min(MarginRules.BLOOM_CAP, dead.getMaxHealth() * MarginRules.BLOOM_SHARE);
        var src = com.jams.relicforge.registry.ModDamageTypes.source(level, com.jams.relicforge.registry.ModDamageTypes.SHOCK, p, p);
        int hit = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(MarginRules.BLOOM_REACH))) {
            if (hit >= MarginRules.BLOOM_TARGETS || e == dead || e == p || !e.isAlive() || !com.jams.relicforge.support.Allies.foe(p, e)) continue;
            e.hurt(src, dmg);
            hit++;
            // Tell: the burst's sparks run to each it jumps to.
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 6, 0.2, 0.3, 0.2, 0.1);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, dead.getX(), dead.getY() + dead.getBbHeight() / 2, dead.getZ(), 14, 0.4, 0.4, 0.4, 0.25);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void jumpCrit(CriticalHitEvent event) {
        // Plain Strokes: no jump crits either.
        if (event.getEntity() instanceof ServerPlayer p && has(p, "plain_strokes")) event.setResult(Event.Result.DENY);
    }

    // ---- Unflinching ---------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void knocked(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !has(p, "unflinching")) return;
        event.setCanceled(true);
        // Tell: the ground underfoot scuffs where the blow should have moved them.
        if (p.level() instanceof ServerLevel level) {
            BlockState under = level.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ()));
            if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), p.getX(), p.getY() + 0.05, p.getZ(), 8, 0.3, 0.02, 0.3, 0.05);
        }
    }

    // ---- Borrowed Hours ------------------------------------------------------------------------------------------------

    private record Debt(double perTick, int left) {}

    private static final Map<UUID, List<Debt>> OWED = new HashMap<>();
    private static boolean paying;

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingDamageEvent event) {
        if (paying || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !has(p, "borrowed_hours")) return;
        float amount = event.getAmount();
        if (!MarginRules.borrows(amount, p.getMaxHealth())) return;
        event.setAmount(0);
        OWED.computeIfAbsent(p.getUUID(), u -> new ArrayList<>()).add(new Debt(amount / (double) MarginRules.BORROW_TICKS, MarginRules.BORROW_TICKS));
    }

    private static final UUID FEATHER_ARMOUR = UUID.nameUUIDFromBytes("relicforge:margin/featherweight/armour".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final UUID FEATHER_TOUGH = UUID.nameUUIDFromBytes("relicforge:margin/featherweight/toughness".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    /** Featherweight: armour heavier than leather counts for nothing (looked at once a second). */
    private static void featherweight(ServerPlayer p) {
        double armour = 0, tough = 0;
        if (has(p, "featherweight")) {
            for (ItemStack worn : p.getArmorSlots()) {
                if (worn.getItem() instanceof net.minecraft.world.item.ArmorItem a && a.getMaterial() != net.minecraft.world.item.ArmorMaterials.LEATHER) {
                    armour += a.getDefense();
                    tough += a.getToughness();
                }
            }
        }
        set(p, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, FEATHER_ARMOUR, -armour);
        set(p, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS, FEATHER_TOUGH, -tough);
    }

    private static void set(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id, double amount) {
        var inst = p.getAttribute(attribute);
        if (inst == null) return;
        var now = inst.getModifier(id);
        if (now != null && Math.abs(now.getAmount() - amount) < 1e-9) return;
        if (now != null) inst.removeModifier(id);
        if (amount != 0) inst.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(id, "margin", amount,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION));
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % 20 == 7) featherweight(p);
        List<Debt> debts = OWED.get(p.getUUID());
        if (debts == null) return;
        if (!p.isAlive()) {
            OWED.remove(p.getUUID());
            return;
        }
        double due = 0;
        List<Debt> next = new ArrayList<>();
        for (Debt d : debts) {
            due += d.perTick();
            if (d.left() > 1) next.add(new Debt(d.perTick(), d.left() - 1));
        }
        if (next.isEmpty()) OWED.remove(p.getUUID());
        else OWED.put(p.getUUID(), next);
        float health = p.getHealth() - (float) due;
        if (health > 0) p.setHealth(health);
        else {
            paying = true;
            try {
                p.invulnerableTime = 0;
                p.hurt(p.damageSources().magic(), (float) due + 1);
            } finally {
                paying = false;
            }
        }
        // Tell: while owing, slow dark drops fall from them.
        if (p.tickCount % 10 == 0 && p.level() instanceof ServerLevel level)
            level.sendParticles(new DustParticleOptions(new Vector3f(0.35f, 0.02f, 0.04f), 0.8f), p.getX(), p.getY() + 0.9, p.getZ(), 1, 0.2, 0.3, 0.2, 0);
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_HIT.remove(event.getEntity().getUUID());
        OWED.remove(event.getEntity().getUUID());
        POMMEL.remove(event.getEntity().getUUID());
    }

    static void burst(ServerPlayer p, LivingEntity at, net.minecraft.core.particles.ParticleOptions particle, int count, double speed) {
        if (p.level() instanceof ServerLevel level)
            level.sendParticles(particle, at.getX(), at.getY() + at.getBbHeight() * 0.6, at.getZ(), count, at.getBbWidth() * 0.3, 0.2, at.getBbWidth() * 0.3, speed);
    }
}
