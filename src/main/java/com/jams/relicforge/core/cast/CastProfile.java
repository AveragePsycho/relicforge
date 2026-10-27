package com.jams.relicforge.core.cast;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Everything the runtime needs to know about casting a relic, derived from its genome.
 * All numbers are in book scale (variant units). Pure function of genome + pool, so it's
 * unit tested and identical on client (for the radial menu) and server (for the real cast).
 *
 * @param mode             instant, channel (hold to sustain) or toggle (switch on/off)
 * @param resource         Mana or Stamina
 * @param cost             paid up front: the full cost for instant casts, one second's worth to start a sustained one
 * @param costPerSecond    continuous drain while a channel or toggle is active (0 for instant)
 * @param cooldownTicks    lockout after an instant cast, or after a sustained effect ends
 * @param damage           damage per full hit; sustained effects deal this per second, split across pulses
 * @param range            reach in blocks for aimed deliveries
 * @param radius           area radius in blocks for area and zone deliveries
 * @param extraTargets     additional targets beyond the first for single-target deliveries
 * @param enemiesOnly      area effects skip allies
 * @param lifestealFraction fraction of damage dealt returned to the caster as health
 * @param angle            degrees across a cone or arc (rf257: its settings', or the shape's own, then tweaks and
 *                         affixes); 0 for a delivery with no width
 * @param hop              blocks a chain jumps between creatures (rf257, likewise); 0 for one that doesn't jump
 */
public record CastProfile(
        CastMode mode,
        ResourceKind resource,
        double cost,
        double costPerSecond,
        int cooldownTicks,
        double damage,
        double range,
        double radius,
        int extraTargets,
        boolean enemiesOnly,
        double lifestealFraction,
        double angle,
        double hop
) {
    // The sixth column is Transcendent (core.rank.Transcendence): a Mythic one tier on.
    private static final double[] BASE_COST = {5, 10, 15, 25, 40, 60};
    public static final double[] BASE_DAMAGE = {15, 25, 40, 70, 110, 160};

    /** A one-piece relic's cast cost at rank {@code tier} (0 Common .. 5 Transcendent), before its parts add to it (the guide's cast page). */
    public static double baseCost(int tier) {
        return BASE_COST[Math.max(0, Math.min(BASE_COST.length - 1, tier))];
    }
    /** rf124: the least a Fabled set piece (tag set_piece) waits between casts: 20 s. */
    public static final int SET_PIECE_COOLDOWN = 400;

    public boolean sustained() {
        return mode != CastMode.INSTANT;
    }

    public static CastProfile of(RelicGenome g, AxisPool pool) {
        return of(g, pool, com.jams.relicforge.core.compose.RuleBook.EMPTY);
    }

    /**
     * As {@link #of(RelicGenome, AxisPool)}, then the profile modifiers in {@code book} whose scope
     * matches the relic (artifact affixes, set bonuses, stats): cost, cooldown, damage, range, radius
     * and targets.
     */
    public static CastProfile of(RelicGenome g, AxisPool pool, com.jams.relicforge.core.compose.RuleBook book) {
        book = com.jams.relicforge.core.compose.RelicTweaks.with(book, g, pool); // its own entries' tweaks (rf213)
        CastProfile base = base(g, pool);
        if (book.modifiers().isEmpty()) return base;
        Set<String> t = com.jams.relicforge.core.compose.RelicTags.of(g, pool);
        double costScale = Math.max(0, book.apply("cost", 1, t));
        return new CastProfile(base.mode, base.resource, base.cost * costScale, base.costPerSecond * costScale,
                // A set piece's floor holds against everything that shortens waits (rf238: quickdraw, overdrive).
                (int) Math.max(t.contains("set_piece") ? SET_PIECE_COOLDOWN : 0, Math.round(book.apply("cooldown", base.cooldownTicks, t))),
                Math.max(0, book.apply("damage", base.damage, t)),
                Math.max(0, book.apply("range", base.range, t)),
                Math.max(0, book.apply("radius", base.radius, t)),
                (int) Math.max(0, Math.round(book.apply("targets", base.extraTargets, t))),
                base.enemiesOnly, base.lifestealFraction,
                // rf257: a width or a jump only changes where there is one (a bolt has no angle to widen).
                base.angle > 0 ? clamp(book.apply("angle", base.angle, t), MIN_ANGLE, 360) : 0,
                base.hop > 0 ? clamp(book.apply("hop", base.hop, t), 1, DeliverySpec.MAX_HOP) : 0);
    }

    /** rf257: the narrowest a cone or arc can be tweaked to, in degrees. */
    public static final double MIN_ANGLE = 10;

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static CastProfile base(RelicGenome g, AxisPool pool) {
        Set<String> tags = new HashSet<>();
        pool.get(AxisType.DELIVERY, g.delivery()).ifPresent(e -> tags.addAll(e.provides()));
        if (g.hasForm()) pool.get(AxisType.FORM, g.form()).ifPresent(e -> tags.addAll(e.provides()));
        addTags(pool, AxisType.PAYLOAD, g.payloads(), tags);
        List<String> motifs = g.activeMotifs();
        List<String> modifiers = g.activeModifiers();
        addTags(pool, AxisType.MOTIF, motifs, tags);
        addTags(pool, AxisType.MODIFIER, modifiers, tags);

        com.jams.relicforge.core.martial.MartialArt art = com.jams.relicforge.core.martial.MartialArt.byId(g.delivery());
        CastMode mode = tags.contains("toggle") ? CastMode.TOGGLE
                : tags.contains("channel") ? CastMode.CHANNEL
                : art != null && art.mode == com.jams.relicforge.core.martial.MartialArt.Mode.CHANNEL ? CastMode.CHANNEL // whirlwind, grab
                : CastMode.INSTANT;
        ResourceKind resource = tags.contains("physical") ? ResourceKind.STAMINA : ResourceKind.MANA;

        int tier = com.jams.relicforge.core.rank.Transcendence.tier(g);
        // rf240: a delivery's settings (core.cast.DeliverySpec) set its numbers before modifiers change them.
        DeliverySpec set = pool.get(AxisType.DELIVERY, g.delivery()).map(AxisEntry::settings).orElse(DeliverySpec.NONE);
        int complexity = g.payloads().size() + motifs.size() + modifiers.size();
        double costScale = 1 + 0.1 * Math.max(0, complexity - 1);
        if (modifiers.contains("costly_amplify")) costScale *= 1.5;
        if (modifiers.contains("reduced_cost")) costScale *= 0.7;
        costScale *= Math.pow(0.85, g.activeCount(Mutation.Kind.EFFICIENCY));
        double baseCost = BASE_COST[tier] * costScale * set.num("cost", tier, 1);

        double damage = BASE_DAMAGE[tier] * g.potency() * (1 + 0.1 * (g.level() - 1))
                * Math.pow(1.25, g.activeCount(Mutation.Kind.POTENCY));
        if (modifiers.contains("costly_amplify")) damage *= 1.4;
        damage *= com.jams.relicforge.core.rank.RankRules.damageScale(g); // rf124: a bargain's price buys power
        // rf512: a Grove relic hits softer, unless it's slow growing (which waits far longer instead, below).
        boolean grove = g.signature().rite().kind().equals(com.jams.relicforge.core.rite.GroveRite.ID);
        boolean slowGrowing = grove && motifs.contains(com.jams.relicforge.core.grove.GroveSpec.SLOW_GROWING);
        if (grove && !slowGrowing) damage *= com.jams.relicforge.core.grove.GroveSpec.DAMAGE_CUT;

        double cost;
        double perSecond;
        if (mode == CastMode.INSTANT) {
            cost = baseCost;
            perSecond = 0;
        } else {
            perSecond = baseCost * 0.5;
            cost = perSecond;
        }
        // rf472: the waits are CooldownRules' (raised, and a held cast also waits for how long it was held).
        int cooldown = CooldownRules.base(mode, baseCost);
        if (set.has("cooldown")) cooldown = CooldownRules.fromSettings(set.num("cooldown", tier, 1));
        // A martial art waits at least its own floor (a flurry can't be thrown back to back like a bolt).
        if (art != null) cooldown = com.jams.relicforge.core.martial.MartialRules.cooldown(art, cooldown);
        if (modifiers.contains("quick_cast")) cooldown = (int) Math.round(cooldown * 0.7);
        if (slowGrowing) cooldown = (int) Math.round(cooldown * com.jams.relicforge.core.grove.GroveSpec.SLOW_COOLDOWN);
        // A veil's parry and the lockout after it (core.form.VeilForm) are its real cooldown: the relic waits them
        // out too, so it never shows ready while a cast would only be refused.
        if (g.delivery().equals("veil")) {
            cooldown = Math.max(cooldown, com.jams.relicforge.core.form.VeilForm.parryTicks(g.rarity())
                    + com.jams.relicforge.core.form.VeilForm.PARRY_COOLDOWN);
        }
        // rf124: a Fabled set piece (stasis field, inversion) is big and controllable, never spammable.
        if (tags.contains("set_piece")) cooldown = Math.max(cooldown, SET_PIECE_COOLDOWN);

        double range = tags.contains("channel") ? 16
                : tags.contains("touch") ? 3.5
                : tags.contains("dash") ? 9
                : tags.contains("blink") ? 14
                // rf257: the built-in cone reaches 7 blocks as its own number (it was a cap in Targeting), so reach
                // tweaks, extended range and a narrowed cone's longer reach change it like any other delivery's.
                : g.delivery().equals("cone") && set.shape().isEmpty() ? 7
                : 24;
        range = set.num("range", tier, range);
        if (modifiers.contains("extended_range")) range *= 1.5;

        double radius;
        if (g.delivery().equals("domain")) radius = 10;
        else if (g.delivery().equals("orbiting_constructs")) radius = 2.5;
        else if (tags.contains("zone")) radius = 5;
        else if (tags.contains("arc")) radius = 4.5;
        else if (g.delivery().equals("wall") || g.delivery().equals("rampart")) radius = 3; // half the wall's length
        else if (tags.contains("trap")) radius = 2.5;
        else radius = 4;
        radius = set.num("radius", tier, radius);
        if (modifiers.contains("widened")) radius *= 1.5;

        int extraTargets = (int) modifiers.stream().filter("extra_target"::equals).count()
                + g.activeCount(Mutation.Kind.EXTRA_TARGET)
                + (tags.contains("multi") ? 2 : 0)
                + (int) Math.round(set.num("targets", tier, 0));

        // rf257: how wide a cone or arc sweeps and how far a chain jumps, from its settings or its shape's own.
        String shape = set.shape();
        boolean cone = shape.equals("cone") || shape.isEmpty() && g.delivery().equals("cone");
        boolean arc = shape.equals("arc") || shape.isEmpty() && tags.contains("arc") && art == null;
        double angle = cone ? set.num("angle", tier, DeliverySpec.CONE_ANGLE) : arc ? set.num("angle", tier, DeliverySpec.ARC_ANGLE) : 0;
        boolean chain = shape.equals("chain") || shape.isEmpty() && g.delivery().equals("chain");
        double hop = chain ? set.num("hop", tier, DeliveryRules.CHAIN_HOP) : 0;

        return new CastProfile(mode, resource, cost, perSecond, cooldown, damage, range, radius, extraTargets,
                modifiers.contains("enemies_only"), modifiers.contains("lifesteal") ? 0.15 : 0.0, angle, hop);
    }

    private static void addTags(AxisPool pool, AxisType axis, List<String> ids, Set<String> into) {
        for (String id : ids) pool.get(axis, id).map(AxisEntry::provides).ifPresent(into::addAll);
    }
}
