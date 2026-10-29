package com.jams.relicforge.stats;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.stats.StatBook;
import com.jams.relicforge.core.stats.Stats;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The stats that act at the moment they matter rather than through a relic's profile: crits and
 * armour penetration on relic hits, healing power, element resistance, status resistance. Only
 * players have stats; everything here is a no-op (x1) for other creatures.
 */
public final class StatEffects {
    private StatEffects() {}

    /**
     * A relic hit's stat multiplier: a crit (by crit chance, for crit damage) and armour
     * penetration. Returns 1 for creatures without stats.
     */
    public static double relicHit(CastContext ctx, LivingEntity target) {
        if (!(ctx.caster() instanceof Player p)) return 1;
        double mult = 1;
        double pen = StatValues.effective(p, Stats.ARMOR_PEN);
        if (pen > 0) mult *= 1 + Math.min(0.8, 0.04 * target.getArmorValue()) * pen;
        mult *= com.jams.relicforge.leaf.margin.MarginKeys.wild(p); // the Margin's Wild Swing
        mult *= com.jams.relicforge.leaf.margin.MarginKeys.close(p, target); // and Close Work
        if (p instanceof net.minecraft.server.level.ServerPlayer sp) mult *= com.jams.relicforge.leaf.margin.MarginKeys.relicHit(sp, ctx, target); // and Intellect's
        if (p instanceof net.minecraft.server.level.ServerPlayer sp) mult *= com.jams.relicforge.leaf.ascend.AscendBlood.relicHit(sp, ctx, target); // the Bloodcaster's Ascendancy
        if (crit(p, target)) {
            mult *= com.jams.relicforge.leaf.margin.MarginKeys.critMultiplier(p, StatBook.critMultiplier(StatValues.derived(p)));
            critFlourish(ctx.level(), target);
            com.jams.relicforge.cast.MotifRuntime.onCrit(ctx, target);
            if (p instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.leaf.ascend.AscendBlood.crit(sp, ctx, target);
        }
        return mult;
    }

    /** Rolls a player's crit chance. */
    public static boolean crit(Player p) {
        return crit(p, null);
    }

    /** Rolls a player's crit chance on {@code target} (null: none known); a Fortune relic's luck bends it (rf453). */
    public static boolean crit(Player p, @javax.annotation.Nullable LivingEntity target) {
        double chance = StatValues.effective(p, Stats.CRIT_CHANCE);
        boolean rolled = chance > 0 && p.getRandom().nextDouble() < chance;
        boolean crit = com.jams.relicforge.rite.FortuneService.crit(p, target, rolled);
        if (crit && p instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.leaf.margin.MarginLive.crit(sp); // crit refunds
        return crit;
    }

    public static void critFlourish(ServerLevel level, LivingEntity target) {
        net.minecraft.world.phys.Vec3 mid = target.getBoundingBox().getCenter();
        com.jams.relicforge.juice.Juice.crit(target); // rf442: the blow confirms as a crit to whoever dealt it
        com.jams.relicforge.cast.Visuals.tinted(level, 0xFFE7A0, com.jams.relicforge.core.visual.PowerCue.CRIT, mid, mid, target.getBbWidth(), 0);
        com.jams.relicforge.effect.RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9f, 1.1f);
    }

    /** What a healer's heals and wards are worth: 1 + healing power. */
    public static double healing(LivingEntity healer) {
        return healer instanceof Player p ? Math.max(0, 1 + StatValues.raw(p, Stats.HEALING_POWER)) : 1;
    }

    /** A harmful status's duration on this creature, after its status resistance. */
    public static int statusTicks(LivingEntity target, int ticks) {
        if (!(target instanceof Player p)) return ticks;
        return (int) Math.max(1, Math.round(ticks * (1 - StatValues.effective(p, Stats.STATUS_RESIST))));
    }

    /**
     * As {@link #statusTicks(LivingEntity, int)}, and if the effect is a kind of control (fear, root,
     * confusion, stun: see {@link com.jams.relicforge.effect.ControlResistance}) also cut by the
     * attribute that resists it (rf81).
     */
    public static int statusTicks(LivingEntity target, net.minecraft.world.effect.MobEffect effect, int ticks) {
        int t = statusTicks(target, ticks);
        var control = com.jams.relicforge.effect.ControlResistance.controlOf(effect);
        return control == null ? t : com.jams.relicforge.effect.ControlResistance.ticks(target, control, t);
    }

    private static final java.util.List<String> RF252_TYPES = java.util.List.of("gale", "sonic", "rending", "radiant", "umbral");

    /**
     * The element this damage belongs to, for resistance: a relic damage type's element, or the
     * vanilla kind that matches; "" for physical damage (which resistance doesn't touch).
     */
    public static String elementOf(DamageSource source) {
        for (String e : ElementStyle.INDEXED) {
            // Force shares its damage type with element-less relics: that's physical, so only explosions count as force.
            if (e.isEmpty() || e.equals("force")) continue;
            if (source.is(ElementStyle.of(e).damage())) return e;
        }
        // rf255: the data elements' damage types, resisted as their likes (gale as force, radiant as fire...).
        for (String type : RF252_TYPES) {
            if (source.is(ElementStyle.damage(type))) return com.jams.relicforge.core.element.ElementBook.resistedAs(type);
        }
        if (source.is(DamageTypeTags.IS_FIRE)) return "fire";
        if (source.is(DamageTypeTags.IS_FREEZING)) return "ice";
        if (source.is(DamageTypeTags.IS_LIGHTNING)) return "lightning";
        if (source.is(DamageTypeTags.IS_DROWNING)) return "water";
        if (source.is(DamageTypeTags.IS_EXPLOSION)) return "force";
        if (source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC)) return "corrosive";
        if (source.is(DamageTypes.WITHER)) return "blood";
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) return "";  // the void kills regardless
        return "";
    }

    /** Damage after the victim's resistance to its element (players only; physical damage unchanged). */
    public static float resisted(LivingEntity victim, DamageSource source, float amount) {
        if (!(victim instanceof Player p) || amount <= 0) return amount;
        String element = elementOf(source);
        if (element.isEmpty()) return amount;
        float after = (float) StatBook.resisted(StatValues.derived(p), element, amount);
        // The Margin's Shield First: resistances count half.
        if (com.jams.relicforge.leaf.margin.MarginKeys.has(p, "shield_first"))
            after = (float) com.jams.relicforge.core.leaf.margin.MarginRules.shieldFirst(amount, after);
        return after;
    }
}
