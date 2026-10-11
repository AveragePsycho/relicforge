package com.jams.relicforge.core.role;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.List;

/**
 * Everything the runtime needs to know about a relic's roles beyond casting it: its boon's
 * strength and price, and its trigger's cost and cooldown. Pure function of genome and pool,
 * like {@link CastProfile}, so it's unit tested and the same on client and server.
 *
 * @param boonResource   what a boon is paid with (Stamina for physical boons, else Mana)
 * @param reserveShare   ALWAYS boons: the share of max {@code boonResource} held back while equipped
 * @param useCost        PER_USE boons: paid each time
 * @param costPerSecond  SUSTAINED boons: paid each second it's in use
 * @param magnitude      the boon's one number (blocks, a share, a count: see {@link Boons.Spec#unit})
 * @param triggerCost    what a reactive relic pays when it fires (in its cast resource)
 * @param triggerCooldownTicks how long before it can fire again
 */
public record RoleProfile(List<String> roles, String boon, Boons.Usage usage, ResourceKind boonResource, double reserveShare,
                          double useCost, double costPerSecond, double magnitude, String trigger, ResourceKind triggerResource,
                          double triggerCost, int triggerCooldownTicks) {

    /** How much less a boon costs at each rarity (Common to Mythic): rarer relics are more efficient. */
    private static final double[] EFFICIENCY = {1.0, 0.9, 0.8, 0.7, 0.6};
    /** Most of a pool any one relic may reserve. */
    public static final double MAX_RESERVE = 0.4;

    public static RoleProfile of(RelicGenome g, AxisPool pool) {
        return of(g, pool, com.jams.relicforge.core.compose.RuleBook.EMPTY);
    }

    /**
     * With the profile modifiers in {@code book} that match the relic: trigger_cooldown,
     * trigger_cost, boon_magnitude (still capped) and reserve (a share of the reserve).
     */
    public static RoleProfile of(RelicGenome g, AxisPool pool, com.jams.relicforge.core.compose.RuleBook book) {
        // The cast profile adds the relic's own tweaks itself (rf257: adding them here too counted them twice).
        com.jams.relicforge.core.compose.RuleBook outside = book;
        RoleProfile p = base(g, pool, book);
        book = com.jams.relicforge.core.compose.RelicTweaks.with(book, g, pool); // its own entries' tweaks (rf213)
        if (book.modifiers().isEmpty()) return p;
        java.util.Set<String> t = com.jams.relicforge.core.compose.RelicTags.of(g, pool);
        double magnitude = p.magnitude;
        if (!p.boon.isEmpty()) {
            Boons.Spec spec = Boons.get(p.boon).orElse(Boons.fallback(p.boon));
            magnitude = Math.min(spec.cap(), Math.max(0, book.apply("boon_magnitude", magnitude, t)));
        }
        return new RoleProfile(p.roles, p.boon, p.usage, p.boonResource,
                Math.min(MAX_RESERVE, Math.max(0, book.apply("reserve", p.reserveShare, t))), p.useCost, p.costPerSecond, magnitude,
                p.trigger, p.triggerResource, Math.max(0, book.apply("trigger_cost", p.triggerCost, t)),
                Math.max(triggerFloor(g, pool, outside, p), (int) Math.round(book.apply("trigger_cooldown", p.triggerCooldownTicks, t))));
    }

    /**
     * rf260: however its modifiers hurry it, a reactive relic never answers sooner than its trigger's own least wait
     * (last_breath's two minutes) or than casting the same relic would come back ({@code book} without the relic's own
     * tweaks: CastProfile adds those itself).
     */
    private static int triggerFloor(RelicGenome g, AxisPool pool, com.jams.relicforge.core.compose.RuleBook book, RoleProfile p) {
        if (p.trigger.isEmpty() || !g.hasDelivery()) return 0;
        return Math.max(Triggers.of(p.trigger, pool).minCooldown(), CastProfile.of(g, pool, book).cooldownTicks());
    }

    private static RoleProfile base(RelicGenome g, AxisPool pool, com.jams.relicforge.core.compose.RuleBook book) {
        String boon = g.isPassive() ? g.boon() : "";
        Boons.Spec spec = boon.isEmpty() ? null : Boons.get(boon).orElse(Boons.fallback(boon));
        Boons.Usage usage = spec == null ? null : spec.usage();
        ResourceKind boonResource = ResourceKind.MANA;
        double reserve = 0, use = 0, perSecond = 0, magnitude = 0;
        if (spec != null) {
            boolean physical = spec.physical()
                    || pool.get(AxisType.BOON, boon).map(e -> e.provides().contains("physical_boon")).orElse(false);
            boonResource = physical ? ResourceKind.STAMINA : ResourceKind.MANA;
            List<String> mods = g.activeModifiers();
            double price = EFFICIENCY[g.rarity().ordinal()] * Math.pow(0.85, g.activeCount(Mutation.Kind.EFFICIENCY));
            // rf259: by the tags a modifier provides (Roles.BOON_MODIFIER...), so a pack modifier tagged so works the same.
            if (taggedWith(mods, pool, Roles.BOON_MODIFIER)) price *= 0.7;
            if (taggedWith(mods, pool, Roles.TIMED_BOON_MODIFIER) && spec.usage() != Boons.Usage.ALWAYS) price *= 0.75;
            switch (spec.usage()) {
                case ALWAYS -> reserve = Math.min(MAX_RESERVE, spec.cost() * price);
                case PER_USE -> use = spec.cost() * price;
                case SUSTAINED -> perSecond = spec.cost() * price;
            }
            magnitude = magnitude(spec, g, pool);
        }

        String trigger = g.isReactive() ? g.trigger() : "";
        ResourceKind triggerResource = ResourceKind.MANA;
        double triggerCost = 0;
        int triggerCooldown = 0;
        if (!trigger.isEmpty() && g.hasDelivery()) {
            CastProfile cp = CastProfile.of(g, pool, book);
            Triggers.Spec t = Triggers.of(trigger, pool);
            triggerResource = cp.resource();
            triggerCost = cp.mode() == CastMode.INSTANT ? cp.cost() : cp.costPerSecond();
            triggerCooldown = Math.max(t.minCooldown(), (int) Math.round(cp.cooldownTicks() * Triggers.COOLDOWN_SCALE));
        }
        return new RoleProfile(g.roles(), boon, usage, boonResource, reserve, use, perSecond, magnitude, trigger,
                triggerResource, triggerCost, triggerCooldown);
    }

    /** A boon's strength: up with rarity, level and potency (and its potency shifts), out with widened or extended range. */
    static double magnitude(Boons.Spec spec, RelicGenome g) {
        return magnitude(spec, g, null);
    }

    /** As above, reading reach modifiers by their tag in {@code pool} (rf259; null: by the built-in ids). */
    static double magnitude(Boons.Spec spec, RelicGenome g, AxisPool pool) {
        if (spec.perTier() == 0 && spec.cap() == spec.base()) return spec.base(); // on or off: nothing to grow
        double m = spec.base() + spec.perTier() * g.rarity().ordinal();
        m *= (1 + 0.05 * (g.level() - 1)) * g.potency() * Math.pow(1.15, g.activeCount(Mutation.Kind.POTENCY));
        if (spec.radial()) {
            List<String> mods = g.activeModifiers();
            if (pool == null) {
                if (mods.contains("widened")) m *= 1.5;
                if (mods.contains("extended_range")) m *= 1.5;
            } else {
                for (String id : mods) {
                    if (pool.get(AxisType.MODIFIER, id).map(e -> e.provides().contains(Roles.RADIAL_BOON_MODIFIER)).orElse(false)) m *= 1.5;
                }
            }
        }
        if (spec.unit().equals("count") || spec.unit().equals("level")) m = Math.floor(m);
        return Math.min(spec.cap(), m);
    }

    /** Whether any of {@code mods} provides {@code tag}. */
    private static boolean taggedWith(List<String> mods, AxisPool pool, String tag) {
        for (String id : mods) if (pool.get(AxisType.MODIFIER, id).map(e -> e.provides().contains(tag)).orElse(false)) return true;
        return false;
    }

    /** Armour a bulwark adds besides its knockback resistance. */
    public double bulwarkArmor(Rarity rarity) {
        return boon.equals("bulwark") ? Boons.bulwarkArmor(rarity) : 0;
    }
}
