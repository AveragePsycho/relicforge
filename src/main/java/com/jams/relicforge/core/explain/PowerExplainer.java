package com.jams.relicforge.core.explain;

import com.jams.relicforge.core.compose.DamageScales;
import com.jams.relicforge.core.compose.WoundRules;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.effect.SecondaryKind;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.RoleProfile;
import com.jams.relicforge.core.role.Triggers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The translation layer: what a relic actually does, in plain language with its real numbers.
 * Every figure comes from the same profiles the runtime uses (CastProfile, EffectProfile,
 * DeliveryRules), so the explanation can't drift from the behaviour.
 *
 * Output is a list of lines, each a translation key plus arguments, so the item layer renders
 * them with the game's language files. Numbers arrive pre-formatted; {@link Key} arguments are
 * themselves translated (resource names, damage types, stack names).
 */
public final class PowerExplainer {
    private PowerExplainer() {}

    /** How a line is shown: the cast line, what it does, its affliction, its motifs and modifiers. */
    public enum Section { ROLE, CAST, DELIVERY, DAMAGE, EFFECT, AFFLICTION, MOTIF, MODIFIER }

    public record Line(Section section, String key, List<Object> args) {
        static Line of(Section section, String key, Object... args) {
            return new Line(section, "explain.relicforge." + key, Arrays.asList(args));
        }
    }

    /** An argument that is itself a translation key, possibly with arguments of its own. */
    public record Key(String key, List<Object> args) {
        public Key(String key) {
            this(key, List.of());
        }

        static Key of(String key, Object... args) {
            return new Key("explain.relicforge." + key, Arrays.asList(args));
        }
    }

    /** An argument that is shown as-is (generated names). */
    public record Literal(String text) {}

    /** An argument that is a lang key's text, or {@code fallback} where the lang has no such key (a datapack's resource, rf253). */
    public record Named(String key, String fallback) {}

    /** An argument that is an item, shown by the game's own name for it (rf220). */
    public record ItemName(String id) {}

    /** The pool of the explanation in progress, for the helpers below (explanations run one at a time per thread). */
    private static final ThreadLocal<AxisPool> POOL = new ThreadLocal<>();

    public static List<Line> explain(RelicGenome g, AxisPool pool) {
        return explain(g, pool, 1);
    }

    /** The lines for a relic held by someone of {@code level}: numbers that grow with level (rf239) are shown at it. */
    public static List<Line> explain(RelicGenome g, AxisPool pool, int level) {
        POOL.set(pool);
        LEVEL.set(Math.max(1, level));
        try {
            return explainWith(g, pool);
        } finally {
            POOL.remove();
            LEVEL.remove();
        }
    }

    /** The level of the explanation in progress (rf239; 1 when nobody's holding it). */
    private static final ThreadLocal<Integer> LEVEL = ThreadLocal.withInitial(() -> 1);

    /** Where a relic stands for numbers that grow: its rarity and the explanation's level. */
    static com.jams.relicforge.core.compose.Scaling.Scale scale(RelicGenome g) {
        return new com.jams.relicforge.core.compose.Scaling.Scale(com.jams.relicforge.core.rank.Transcendence.tier(g), LEVEL.get());
    }

    /** Fractions among the numbers that grow, said as percentages. */
    private static final java.util.Set<String> SHARES = java.util.Set.of("share", "chance", "health", "power", "per", "max");
    /** Numbers that have their own word in a "grows" line. */
    private static final java.util.Set<String> NAMED = java.util.Set.of("seconds", "radius", "share", "amplifier", "count", "amount",
            "strength", "health", "range", "chance", "multiplier", "hits", "window", "power", "delay");

    /**
     * rf239: after an effect whose numbers grow with level, a line saying by how much; rf253: and one for the numbers
     * that grow with rank, so a fusion's gain can be read off the tooltip.
     */
    private static void grows(EffectSpec raw, Section section, List<Line> out) {
        growth(com.jams.relicforge.core.compose.Scaling.byLevel(raw), 10, "scale.per_level", "scale.grows", section, out);
        growth(com.jams.relicforge.core.compose.Scaling.byTier(raw), 1, "scale.per_tier", "scale.ranks", section, out);
    }

    /** One growth line: each number's step, said per {@code steps} levels or ranks so small steps don't round away. */
    private static void growth(Map<String, Double> per, int steps, String each, String line, Section section, List<Line> out) {
        if (per.isEmpty()) return;
        Object list = null;
        for (Map.Entry<String, Double> e : per.entrySet()) {
            double step = Math.abs(e.getValue()) * steps;
            String k = e.getKey();
            String amount = (e.getValue() > 0 ? "+" : "-") + (SHARES.contains(k) || k.equals("multiplier") ? pct(step) + "%"
                    : num(step) + (java.util.Set.of("seconds", "delay", "window").contains(k) ? "s" : ""));
            Object word = NAMED.contains(e.getKey()) ? Key.of("scale.param." + e.getKey()) : new Literal(e.getKey().replace('_', ' '));
            Key one = Key.of(each, word, amount);
            list = list == null ? one : Key.of("if.list", list, one);
        }
        out.add(Line.of(section, line, list));
    }

    private static List<Line> explainWith(RelicGenome g, AxisPool pool) {
        List<Line> out = new ArrayList<>();
        RoleProfile rp = RoleProfile.of(g, pool);
        boonLines(g, rp, out);
        if (!g.hasDelivery()) {
            // A pure passive: its boon, its price, its boon's own motifs, and the modifiers that change it.
            mapMotifLines(g, out);
            passiveModifierLines(g, pool, out);
            tweakLines(g, out);
            return out;
        }
        CastProfile cp = CastProfile.of(g, pool);
        EffectProfile fx = EffectProfile.of(g, pool);
        reactiveLine(g, rp, out);
        if (g.isActive()) castLine(g, cp, fx, out);
        deliveryLine(g, cp, fx, out);
        shotLines(g, cp, pool, out);
        damageLine(g, cp, out);
        payloadLines(g, cp, fx, out);
        afflictionLines(g, cp, fx, out);
        motifLines(g, cp, fx, out);
        mapMotifLines(g, out);
        resourceLines(g, out);
        modifierLines(g, out);
        tweakLines(g, out);
        return out;
    }

    // --- data resources (rf238) -----------------------------------------------------------------

    /** The data resource {@code id}, or null. */
    private static com.jams.relicforge.core.resource.ResourceSpec resource(String id) {
        AxisPool pool = POOL.get();
        if (pool == null) return null;
        return pool.get(AxisType.RESOURCE, id).map(AxisEntry::resource).filter(r -> !r.isEmpty()).orElse(null);
    }

    /** A data resource's name in a sentence: its lang name, else its own name, else its id made readable (rf253). */
    static Named resourceName(String id) {
        var spec = resource(id);
        return new Named(com.jams.relicforge.core.resource.ResourceSpec.langKey(id),
                (spec == null ? com.jams.relicforge.core.resource.ResourceSpec.NONE : spec).displayName(id));
    }

    /** What each data resource the relic uses is: how much it holds, how it fills and empties. */
    private static void resourceLines(RelicGenome g, List<Line> out) {
        AxisPool pool = POOL.get();
        if (pool == null) return;
        for (String id : com.jams.relicforge.core.resource.ResourceRules.uses(g, pool)) {
            var spec = resource(id);
            if (spec == null) continue;
            List<Key> parts = new ArrayList<>();
            if (spec.perRelic()) parts.add(Key.of("resource.per_relic"));
            if (spec.start() > 0) parts.add(Key.of("resource.start", num(spec.start())));
            for (String ev : List.of("hit", "kill", "struck", "cast")) {
                if (spec.gain(ev) > 0) parts.add(Key.of("resource.gain." + ev, num(spec.gain(ev))));
            }
            if (spec.regen() != 0) {
                String dir = spec.regen() > 0 ? "regen" : "fade";
                if (spec.pips() && spec.regen() > 0 && spec.regen() < 1) parts.add(Key.of("resource.regen.one", num(1 / spec.regen())));
                else parts.add(spec.delay() > 0 ? Key.of("resource." + dir + ".delay", num(Math.abs(spec.regen())), num(spec.delay()))
                        : Key.of("resource." + dir, num(Math.abs(spec.regen()))));
            }
            if (spec.overheat() > 0) parts.add(Key.of("resource.overheat", num(spec.overheat())));
            parts.add(Key.of(spec.keep() ? "resource.keep" : "resource.lost"));
            Object joined = null;
            for (Key k : parts) joined = joined == null ? k : Key.of("resource.and", joined, k);
            out.add(Line.of(Section.CAST, "resource.line", resourceName(id), num(spec.max()), joined));
        }
    }

    // --- roles ---------------------------------------------------------------------------------

    /** A passive relic's boon: what it does, its price, and what its elements add. */
    private static void boonLines(RelicGenome g, RoleProfile rp, List<Line> out) {
        if (!g.isPassive() || rp.boon().isEmpty()) return;
        Key resource = new Key(resourceKey(rp.boonResource()));
        switch (rp.usage()) {
            case ALWAYS -> out.add(Line.of(Section.ROLE, "role.passive.always", pct(rp.reserveShare()), resource));
            case PER_USE -> out.add(Line.of(Section.ROLE, "role.passive.per_use", num(rp.useCost()), resource));
            case SUSTAINED -> out.add(Line.of(Section.ROLE, "role.passive.sustained", num(rp.costPerSecond()), resource));
        }
        String b = rp.boon();
        double m = rp.magnitude();
        if (Boons.isData(b)) {
            dataBoonLines(g, b, m, out);
        } else if (!Boons.ids().contains(b)) {
            out.add(Line.of(Section.ROLE, "boon.generic"));
        } else switch (b) {
            case "double_jump", "lantern" -> out.add(Line.of(Section.ROLE, "boon." + b, String.valueOf((int) m)));
            case "glide", "slow_fall", "swiftness", "quarry", "thorns", "bloodthirst", "evasion" -> out.add(Line.of(Section.ROLE, "boon." + b, pct(m)));
            case "bulwark" -> out.add(Line.of(Section.ROLE, "boon.bulwark", pct(m), num(rp.bulwarkArmor(g.rarity()))));
            case "wall_cling", "dash", "stride", "ore_sense", "life_sense", "magnetism", "long_reach", "truesight", "minimap" -> out.add(Line.of(Section.ROLE, "boon." + b, num(m)));
            case "foresight" -> out.add(Line.of(Section.ROLE, "boon.foresight", secs(5 + m))); // rf125: the perfect window
            case "flight" -> {
                // rf98: how this relic flies (by element), its cruising speed and the price of a wingbeat.
                com.jams.relicforge.core.flight.FlightStyle style = com.jams.relicforge.core.flight.FlightStyle.of(g.elements());
                if (style.winged()) out.add(Line.of(Section.ROLE, "boon.flight." + style.id(), num(m * style.speedShare),
                        num(com.jams.relicforge.core.flight.FlightMotion.BEAT_COST)));
                else out.add(Line.of(Section.ROLE, "boon.flight." + style.id(), num(m * style.speedShare)));
            }
            default -> out.add(Line.of(Section.ROLE, "boon." + b));
        }
        for (String e : g.elements()) {
            if (ElementBook.ownRider(e)) {
                // rf255: a data element's own rider, in the words a data boon's held effects use
                for (EffectSpec fx : ElementBook.spec(e).rider()) {
                    out.add(Line.of(Section.ROLE, "rider.own", elementName(e), heldPhrase(com.jams.relicforge.core.compose.Scaling.resolve(fx, scale(g)))));
                }
            } else if (RIDERS.contains(ElementBook.base(e))) {
                out.add(Line.of(Section.ROLE, "rider." + ElementBook.base(e)));
            }
        }
    }

    /** A boon written as data (rf213): what it keeps up, at its magnitude, and what it does every so often. */
    private static void dataBoonLines(RelicGenome g, String boon, double magnitude, List<Line> out) {
        AxisPool pool = POOL.get();
        AxisEntry entry = pool == null ? null : pool.get(AxisType.BOON, boon).orElse(null);
        if (entry == null) return;
        if (!entry.description().isEmpty()) {
            out.add(Line.of(Section.ROLE, "custom", new Literal(entry.description())));
            return;
        }
        for (EffectSpec raw : entry.effects()) {
            EffectSpec e = com.jams.relicforge.core.compose.Scaling.resolve(com.jams.relicforge.core.role.DataBoons.scaled(raw, magnitude), scale(g));
            Key k = heldPhrase(e);
            out.add(new Line(Section.ROLE, k.key(), k.args()));
        }
        if (entry.rules().isEmpty()) return;
        CastProfile cp = CastProfile.of(g, pool);
        EffectProfile fx = EffectProfile.of(g, pool);
        for (MotifRule r : entry.rules()) {
            Key when = whenPhrase(r);
            for (EffectSpec a : r.actions()) {
                out.add(Line.of(Section.ROLE, "rule", when, actionPhrase(com.jams.relicforge.core.role.DataBoons.scaled(a, magnitude), g, cp, fx)));
            }
        }
    }

    /** What a held effect (a data boon's, or a data element's rider, rf255) keeps up, in words. */
    private static Key heldPhrase(EffectSpec e) {
        boolean all = e.target().equals("allies");
        String allies = num(Primitives.ALLY_RADIUS);
        return switch (e.type()) {
            case "attribute" -> {
                double amount = e.num("amount", 0);
                String size = e.str("operation", "add").equals("add") ? (amount >= 0 ? "+" : "") + num(amount)
                        : (amount >= 0 ? "+" : "-") + pct(Math.abs(amount)) + "%";
                Object name = attributeName(e.str("attribute", "minecraft:generic.armor"));
                yield all ? Key.of("boon.held.attribute.allies", allies, size, name) : Key.of("boon.held.attribute.self", size, name);
            }
            case "resist" -> {
                double share = Math.max(-1, Math.min(1, e.num("share", 1)));
                Object what = either(com.jams.relicforge.core.compose.Conditions.words(e.params().get("damage")), PowerExplainer::damageWord);
                if (what == null) what = Key.of("damage.any");
                if (share >= 1) yield all ? Key.of("boon.held.resist.immune.allies", allies, what) : Key.of("boon.held.resist.immune.self", what);
                String kind = share >= 0 ? "less" : "more";
                yield all ? Key.of("boon.held.resist." + kind + ".allies", allies, pct(Math.abs(share)), what)
                        : Key.of("boon.held.resist." + kind + ".self", pct(Math.abs(share)), what);
            }
            default -> {
                String id = e.str("effect", "minecraft:speed");
                String[] parts = id.contains(":") ? id.split(":", 2) : new String[]{"minecraft", id};
                Key name = new Key("effect." + parts[0] + "." + parts[1]);
                Literal level = new Literal(roman(e.integer("amplifier", 0) + 1));
                // A status effect is renewed long (DataBoons.HELD_STATUS_SECONDS), so it outlasts the relic coming off.
                String linger = String.valueOf(com.jams.relicforge.core.role.DataBoons.HELD_STATUS_SECONDS);
                yield all ? Key.of("boon.held.mob_effect.allies", allies, name, level, linger)
                        : Key.of("boon.held.mob_effect.self", name, level, linger);
            }
        };
    }

    /** Lines for the number changes a relic's own entries carry (rf213): "Its cooldown is 50% longer." */
    private static void tweakLines(RelicGenome g, List<Line> out) {
        AxisPool pool = POOL.get();
        if (pool == null) return;
        java.util.Set<String> tags = com.jams.relicforge.core.compose.RelicTags.of(g, pool);
        for (AxisEntry e : com.jams.relicforge.core.compose.RelicTweaks.entries(g, pool)) {
            for (com.jams.relicforge.core.compose.ProfileModifier raw : e.tweaks()) {
                com.jams.relicforge.core.compose.ProfileModifier t = raw.at(g.rarity().ordinal()); // rf261: grown by rarity
                // The profiles only apply a tweak whose "for" matches the relic, so only those get a line.
                if (!t.scope().matches(tags)) continue;
                Key stat = Key.of("tweak.stat." + t.stat());
                if (t.add() != 0) {
                    String dir = t.add() > 0 ? "up" : "down";
                    double a = Math.abs(t.add());
                    // An add is in the stat's own units: cost and stack duration are shares of 1, the waits are ticks,
                    // reach and radius are blocks, the reserve is a share of the pool.
                    switch (t.stat()) {
                        case "cost", "stack_duration", "reserve" -> out.add(Line.of(Section.MODIFIER, "tweak.add." + dir + ".pct", stat, pct(a)));
                        case "cooldown", "trigger_cooldown" -> out.add(Line.of(Section.MODIFIER, "tweak.add." + dir + ".secs", stat, secs(a)));
                        case "range", "radius" -> out.add(Line.of(Section.MODIFIER, "tweak.add." + dir + ".blocks", stat, num(a)));
                        default -> out.add(Line.of(Section.MODIFIER, "tweak.add." + dir, stat, num(a)));
                    }
                }
                if (t.multiply() != 1) {
                    out.add(Line.of(Section.MODIFIER, t.multiply() > 1 ? "tweak.up" : "tweak.down", stat, pct(Math.abs(t.multiply() - 1))));
                }
            }
        }
    }

    /** Elements with a rider for boons (the line "rider.<element>"). */
    public static final List<String> RIDERS = List.of("water", "fire", "ice", "earth", "corrosive", "force", "psychic",
            "lightning", "blood", "void");

    /** A reactive relic: what sets it off, what it costs and how soon it can go again. */
    private static void reactiveLine(RelicGenome g, RoleProfile rp, List<Line> out) {
        if (!g.isReactive() || rp.trigger().isEmpty()) return;
        Key when = triggerPhrase(Triggers.of(rp.trigger(), POOL.get()));
        out.add(Line.of(Section.ROLE, "role.reactive", when, num(rp.triggerCost()), new Key(resourceKey(rp.triggerResource())),
                secs(rp.triggerCooldownTicks())));
        if (g.isActive()) out.add(Line.of(Section.ROLE, "role.also_cast"));
    }

    /**
     * What sets a reactive relic off and where it goes off, in words: the happening's usual phrase, or (rf241, a trigger
     * written as data aimed elsewhere) the happening and its aim apart; then its chance and conditions.
     */
    static Key triggerPhrase(Triggers.Spec t) {
        if (!Triggers.EVENTS.contains(t.event())) return Key.of("trigger.generic");
        Object[] args = switch (t.event()) {
            case "low_health" -> new Object[] {pct(t.health())};
            case "landing" -> new Object[] {num(t.fall())};
            case "interval" -> new Object[] {secs(t.every())};
            default -> new Object[0];
        };
        boolean usualAim = Triggers.get(t.event()).map(b -> b.aim() == t.aim()).orElse(true);
        Key base = usualAim ? Key.of("trigger." + t.event(), args)
                : Key.of("trigger.aimed", Key.of("trigger.on." + t.event(), args), Key.of("trigger.aim." + t.aim().name().toLowerCase(Locale.ROOT)));
        if (t.conditions().get("chance") instanceof Number c) base = Key.of("when.sometimes", base, pct(c.doubleValue()));
        Key ifs = null;
        for (Map.Entry<String, Object> c : t.conditions().entrySet()) {
            for (Key k : clauses(c.getKey(), c.getValue())) ifs = ifs == null ? k : Key.of("if.and", ifs, k);
        }
        return ifs == null ? base : Key.of("when.if", base, ifs);
    }

    /** A line for each modifier tagged as changing a boon (rf259, Roles.BOON_MODIFIER_TAGS); tweak modifiers explain themselves. */
    private static void passiveModifierLines(RelicGenome g, AxisPool pool, List<Line> out) {
        List<String> seen = new ArrayList<>();
        for (String m : g.activeModifiers()) {
            boolean tagged = pool.get(com.jams.relicforge.core.axis.AxisType.MODIFIER, m)
                    .map(e -> e.provides().stream().anyMatch(com.jams.relicforge.core.role.Roles.BOON_MODIFIER_TAGS::contains)).orElse(false);
            if (seen.contains(m) || !tagged) continue;
            seen.add(m);
            out.add(Line.of(Section.MODIFIER, "modifier.passive." + m));
        }
    }

    // --- casting -----------------------------------------------------------------------------

    private static void castLine(RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        Key resource = new Key("resource.relicforge." + cp.resource().name().toLowerCase(Locale.ROOT));
        String cooldown = secs(cp.cooldownTicks());
        switch (cp.mode()) {
            case INSTANT -> out.add(Line.of(Section.CAST, "cast.instant", num(cp.cost()), resource, cooldown));
            case CHANNEL -> out.add(Line.of(Section.CAST, "cast.channel", num(cp.costPerSecond()), resource, cooldown));
            case TOGGLE -> out.add(Line.of(Section.CAST, "cast.toggle", num(cp.costPerSecond()), resource, cooldown));
        }
        if (fx.overcharge() && cp.mode() == CastMode.INSTANT) {
            out.add(Line.of(Section.CAST, "cast.overcharge", secs(EffectProfile.OVERCHARGE_MAX_TICKS)));
        }
    }

    // --- delivery ----------------------------------------------------------------------------

    private static void deliveryLine(RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        ConjuredSpec spec = ConjuredSpec.of(g, POOL.get());
        if (spec != null) {
            conjuredLines(g, cp, fx, spec, out);
            return;
        }
        String range = num(cp.range());
        String radius = num(cp.radius());
        int shots = 1 + cp.extraTargets();
        double dur = DeliveryRules.durationScale(g);
        String d = g.delivery();
        com.jams.relicforge.core.martial.MartialArt art = com.jams.relicforge.core.martial.MartialArt.byId(d);
        if (art != null) {
            martialLines(g, cp, art, out);
            return;
        }
        switch (d) {
            case "beam" -> out.add(Line.of(Section.DELIVERY, "delivery.beam", range, String.valueOf(shots)));
            case "bolt", "thrown_spear" -> out.add(Line.of(Section.DELIVERY, "delivery." + d,
                    String.valueOf(fx.split() ? 2 : shots), range));
            case "lobbed_flask" -> out.add(Line.of(Section.DELIVERY, "delivery.lobbed_flask", num(3.0), secs(fx.zoneTicks())));
            case "ground_eruption" -> out.add(Line.of(Section.DELIVERY, "delivery.ground_eruption", range, radius));
            case "rain_zone" -> out.add(Line.of(Section.DELIVERY, "delivery.rain_zone", range, radius, secs(fx.zoneTicks())));
            case "aura" -> out.add(Line.of(Section.DELIVERY, "delivery.aura", radius));
            case "domain" -> out.add(Line.of(Section.DELIVERY, "delivery.domain", radius));
            case "orbiting_constructs" -> {
                // rf89: real constructs that hit what they pass through; sneak-cast hurls one.
                com.jams.relicforge.core.conjure.OrbitSpec o = com.jams.relicforge.core.conjure.OrbitSpec.of(
                        com.jams.relicforge.core.conjure.FormSpec.look(POOL.get(), g.form()), g.rarity().ordinal());
                out.add(Line.of(Section.DELIVERY, "delivery.orbiting_constructs." + o.form(), String.valueOf(o.count()), radius,
                        pct(o.hitShare())));
                out.add(Line.of(Section.DELIVERY, "delivery.orbit_loose", num(com.jams.relicforge.core.conjure.OrbitSpec.LOOSE_RANGE),
                        secs(com.jams.relicforge.core.conjure.OrbitSpec.REGROW_TICKS)));
            }
            case "kinesis" -> {
                // rf99: a held mass of real material; let go to hurl it, sneak to shape it; what it takes goes back.
                com.jams.relicforge.core.kinesis.KinesisRules.Material m = com.jams.relicforge.core.kinesis.KinesisRules.material(g.elements());
                int tier = g.rarity().ordinal();
                out.add(Line.of(Section.DELIVERY, "delivery.kinesis." + m.id(), num(com.jams.relicforge.core.kinesis.KinesisRules.capacity(tier)),
                        num(com.jams.relicforge.core.kinesis.KinesisRules.GATHER_RADIUS), pct(com.jams.relicforge.core.kinesis.KinesisRules.contactShare(1))));
                out.add(Line.of(Section.DELIVERY, "delivery.kinesis.hurl", num(com.jams.relicforge.core.kinesis.KinesisRules.HURL_RANGE),
                        pct(com.jams.relicforge.core.kinesis.KinesisRules.hurlShare(1)), pct(com.jams.relicforge.core.kinesis.KinesisRules.hurlShare(0))));
                if (m.solid) out.add(Line.of(Section.DELIVERY, "delivery.kinesis.wall",
                        String.valueOf(2 * com.jams.relicforge.core.kinesis.KinesisRules.wallHalf(1) + 1)));
                else out.add(Line.of(Section.DELIVERY, "delivery.kinesis.whip", num(com.jams.relicforge.core.kinesis.KinesisRules.whipReach(0)),
                        num(com.jams.relicforge.core.kinesis.KinesisRules.whipReach(1)), pct(com.jams.relicforge.core.kinesis.KinesisRules.whipShare(1))));
                if (m != com.jams.relicforge.core.kinesis.KinesisRules.Material.BLOOD) {
                    out.add(Line.of(Section.DELIVERY, "delivery.kinesis.borrow", secs(com.jams.relicforge.core.kinesis.KinesisRules.RETURN_TICKS)));
                }
            }
            case "touch" -> out.add(Line.of(Section.DELIVERY, "delivery.touch",
                    String.valueOf(DeliveryRules.TOUCH_BASE_STRIKES + cp.extraTargets()),
                    secs(DeliveryRules.TOUCH_DURATION_TICKS * dur), pct(DeliveryRules.STRIKE_INTENSITY)));
            case "cone" -> shapeLine(g, cp, fx, "cone", out);
            case "chain" -> shapeLine(g, cp, fx, "chain", out);
            case "self_transform" -> out.add(Line.of(Section.DELIVERY, "delivery.self_transform"));
            case "dash_strike" -> out.add(Line.of(Section.DELIVERY, "delivery.dash_strike", range));
            case "telekinesis" -> out.add(Line.of(Section.DELIVERY, "delivery.telekinesis", range,
                    num(com.jams.relicforge.core.control.TelekinesisRules.throwSpeed(g.rarity().ordinal()) * 20),
                    pct(com.jams.relicforge.core.control.TelekinesisRules.SLAM_SHARE)));
            case "grapple" -> out.add(Line.of(Section.DELIVERY, "delivery.grapple", range, secs(com.jams.relicforge.core.control.ChainRules.GRAPPLE_TICKS)));
            case "blink" -> out.add(Line.of(Section.DELIVERY, "delivery.blink", range, num(cp.radius() * DeliveryRules.BLINK_BURST_SHARE)));
            case "wall", "rampart" -> out.add(Line.of(Section.DELIVERY, "delivery." + d,
                    String.valueOf(2 * (int) Math.round(cp.radius()) + 1), String.valueOf(DeliveryRules.wallHeight(g)), range,
                    fx.permanentTerrain() ? new Key("explain.relicforge.never") : secs(DeliveryRules.TERRAIN_TICKS * dur)));
            case "ground_trap" -> out.add(Line.of(Section.DELIVERY, "delivery.ground_trap", range, radius,
                    secs(DeliveryRules.TRAP_TICKS * dur), String.valueOf(DeliveryRules.MAX_TRAPS)));
            case "sweeping_arc" -> shapeLine(g, cp, fx, "arc", out);
            case "sentinel" -> out.add(Line.of(Section.DELIVERY, "delivery.sentinel", secs(DeliveryRules.SENTINEL_TICKS * dur),
                    num(DeliveryRules.sentinelReach(cp)), String.valueOf(shots), secs(DeliveryRules.SENTINEL_INTERVAL),
                    String.valueOf(DeliveryRules.MAX_SENTINELS)));
            // Rite deliveries (rf58): the signature's rite is what the cast does (its lines follow under the signature).
            case "fold", "pull_strings", "recall", "waygate", "call_storm", "domain_expansion", "stasis_field", "inversion", "fault_line", "tidal_wall", "doppelganger", "familiar", "possession", "siege_engine", "slip_stream", "mimic", "manifest", "covenant", "beseech",
                 "sow_plague", "umbral", "roll_the_bones", "bloodshaping", "release", "deal", "sonar",
                 "atlas", "dreamwalk", "seal", "polarity", "prism", "flash_marks",
                 "box_in", "mind_reach", "muster", "inscribe", "star_call",
                 "hex_doll", "weave", "sculpt", "cultivate", "rigging", "confiscate", "plumb", "cradle", "ballast", "ablative", "refile" -> out.add(Line.of(Section.DELIVERY, "delivery." + d));
            case "sow" -> out.add(Line.of(Section.DELIVERY, "delivery.sow")); // the Grove: the cast plants (rite lines follow)
            case "resize" -> {
                // rf88: grow or shrink by element, to the tier's size; what the size changes.
                int tier = g.rarity().ordinal();
                boolean grows = com.jams.relicforge.core.form.BodyScale.grows(g.elements());
                double s = grows ? com.jams.relicforge.core.form.BodyScale.grown(tier) : com.jams.relicforge.core.form.BodyScale.shrunk(tier);
                out.add(Line.of(Section.DELIVERY, grows ? "delivery.resize.grow" : "delivery.resize.shrink", num(s),
                        signedPct(com.jams.relicforge.core.form.BodyScale.speed(s) - 1), signedPct(com.jams.relicforge.core.form.BodyScale.damage(s) - 1),
                        num(com.jams.relicforge.core.form.BodyScale.reach(s))));
            }
            case "world_shaper" -> {
                // rf112: the model, then how it shapes.
                out.add(Line.of(Section.DELIVERY, "delivery.world_shaper", num(com.jams.relicforge.core.nav.SurveyRules.SHAPER_RADIUS
                        * com.jams.relicforge.core.nav.Sense.rangeScale(com.jams.relicforge.core.nav.Sense.of(g.payloads()))),
                        secs(com.jams.relicforge.core.nav.SurveyRules.SHAPER_TICKS)));
                out.add(Line.of(Section.DELIVERY, "delivery.world_shaper.shape", num(com.jams.relicforge.core.nav.SurveyRules.SHAPE_STEP),
                        num(com.jams.relicforge.core.nav.SurveyRules.SHAPE_COST)));
            }
            case "waymark" -> {
                // rf107: the thread, then the stake.
                out.add(Line.of(Section.DELIVERY, "delivery.waymark", num(com.jams.relicforge.core.nav.Trail.REACH
                        * com.jams.relicforge.core.nav.Sense.rangeScale(com.jams.relicforge.core.nav.Sense.of(g.payloads())))));
                out.add(Line.of(Section.DELIVERY, "delivery.waymark.mark"));
            }
            case "survey" -> {
                // rf101: what the map covers, then the waymark.
                out.add(Line.of(Section.DELIVERY, "delivery.survey", num(com.jams.relicforge.core.nav.SurveyRules.radius(g.rarity())
                        * com.jams.relicforge.core.nav.Sense.rangeScale(com.jams.relicforge.core.nav.Sense.of(g.payloads())))));
                out.add(Line.of(Section.DELIVERY, "delivery.survey.slice"));
            }
            case "metamorph" -> {
                // rf122: the shapes, devouring, and (Mythic) the full body.
                out.add(Line.of(Section.DELIVERY, "delivery.metamorph"));
                out.add(Line.of(Section.DELIVERY, "delivery.metamorph.consume", num(com.jams.relicforge.core.shape.ShapeRules.CONSUME_FLAT), num(12)));
                if (com.jams.relicforge.core.shape.ShapeRoll.hasApex(g)) {
                    out.add(Line.of(Section.DELIVERY, "delivery.metamorph.apex", num(com.jams.relicforge.core.shape.ShapeRules.APEX_BIOMASS),
                            secs(com.jams.relicforge.core.shape.ShapeRules.APEX_TICKS),
                            num(com.jams.relicforge.core.shape.ShapeRules.devastatorDamage(cp.damage())),
                            secs(com.jams.relicforge.core.shape.ShapeRules.APEX_BURNOUT)));
                }
            }
            // rf100: hidden until you strike; creatures closer than this still notice you (stealth.Vanish.NOTICE).
            case "vanish" -> out.add(Line.of(Section.DELIVERY, "delivery.vanish", num(2.5)));
            case "veil" -> {
                // rf87: a parry: the form its element picks and for how long, what still hurts it, and the riposte.
                com.jams.relicforge.core.form.VeilForm form = com.jams.relicforge.core.form.VeilForm.of(g.elements());
                out.add(Line.of(Section.DELIVERY, "delivery.veil." + form.id(), secs(com.jams.relicforge.core.form.VeilForm.parryTicks(g.rarity()))));
                out.add(Line.of(Section.DELIVERY, "delivery.veil.ends", secs(com.jams.relicforge.core.form.VeilForm.PARRY_COOLDOWN)));
                double share = POOL.get() == null ? EffectProfile.hitShare(g.payloads()) : EffectProfile.hitShare(g.payloads(), POOL.get(), scale(g));
                if (share > 0) out.add(Line.of(Section.DELIVERY, "delivery.veil.touch"));
            }
            case "raise_dead" -> out.add(Line.of(Section.DELIVERY, "delivery.raise_dead", range, num(DeliveryRules.RAISE_RADIUS)));
            default -> {
                if (firesShots(g, POOL.get())) {
                    // rf201: a shot delivery (a datapack's too): how many fly and how hard each lands; shotLines says the rest.
                    ProjectileSpec shot = ProjectileSpec.of(g, POOL.get());
                    // Same count as RelicProjectile.launch: a split doubles the shot count and drops the extra targets.
                    int n = fx.split() ? shot.count() * 2 : shot.count() + cp.extraTargets();
                    double share = shot.share() * (fx.split() ? 0.5 : 1);
                    if (share < 0.999) out.add(Line.of(Section.DELIVERY, "delivery.missile.share", String.valueOf(n), range, pct(share)));
                    else out.add(Line.of(Section.DELIVERY, "delivery.missile", String.valueOf(n), range));
                } else if (!settings(g).shape().isEmpty()) {
                    shapeLine(g, cp, fx, settings(g).shape(), out);
                    // rf257: a meteor waits to land.
                    if (settings(g).look().equals("meteor")) out.add(Line.of(Section.DELIVERY, "delivery.look.meteor",
                            secs(DeliveryRules.METEOR_TICKS)));
                    // rf282: a lane rope hauls what it strings in together.
                    if (settings(g).look().equals("rope")) out.add(Line.of(Section.DELIVERY, "delivery.look.rope"));
                    // rf282: a ram raid throws what it hits aside.
                    if (settings(g).look().equals("ram")) out.add(Line.of(Section.DELIVERY, "delivery.look.ram"));
                    // rf289: Room Service goes door to door.
                    if (settings(g).look().equals("door")) out.add(Line.of(Section.DELIVERY, "delivery.look.door"));
                    // Withheld Index S1: a line from above, a falling weight.
                    if (settings(g).look().equals("flyline")) out.add(Line.of(Section.DELIVERY, "delivery.look.flyline"));
                    if (settings(g).look().equals("sandbag")) out.add(Line.of(Section.DELIVERY, "delivery.look.sandbag"));
                } else {
                    out.add(Line.of(Section.DELIVERY, "delivery.generic", range));
                }
            }
        }
    }

    /** A delivery's settings (rf240, core.cast.DeliverySpec), or NONE. */
    private static DeliverySpec settings(RelicGenome g) {
        AxisPool pool = POOL.get();
        return pool == null ? DeliverySpec.NONE : pool.get(AxisType.DELIVERY, g.delivery()).map(AxisEntry::settings).orElse(DeliverySpec.NONE);
    }

    /** rf240: what a delivery of {@code shape} does, with its settings' angle, hop and reach (a datapack's delivery's too). */
    private static void shapeLine(RelicGenome g, CastProfile cp, EffectProfile fx, String shape, List<Line> out) {
        DeliverySpec set = settings(g);
        int tier = g.rarity().ordinal();
        String range = num(cp.range());
        String radius = num(cp.radius());
        int shots = 1 + cp.extraTargets();
        double dur = DeliveryRules.durationScale(g);
        switch (shape) {
            case "ray" -> {
                // rf257: a ray with extra targets strikes that many in a line (a railshot), not only the first.
                if (shots > 1) out.add(Line.of(Section.DELIVERY, "delivery.shape.ray.line", String.valueOf(shots), range));
                else out.add(Line.of(Section.DELIVERY, "delivery.shape.ray", range));
            }
            case "beam" -> out.add(Line.of(Section.DELIVERY, "delivery.beam", range, String.valueOf(shots)));
            case "chain" -> out.add(Line.of(Section.DELIVERY, "delivery.chain", range, String.valueOf(shots - 1),
                    num(cp.hop() > 0 ? cp.hop() : DeliveryRules.CHAIN_HOP)));
            case "cone" -> {
                // rf257: the profile's reach and width (settings, then tweaks).
                String reach = num(cp.range());
                if (set.has("angle") || Math.abs(cp.angle() - DeliverySpec.CONE_ANGLE) > 0.5) {
                    out.add(Line.of(Section.DELIVERY, "delivery.shape.cone", num(cp.angle()), reach));
                } else {
                    out.add(Line.of(Section.DELIVERY, "delivery.cone", reach));
                }
            }
            case "area" -> {
                // rf282: a conveyor's area stamps down at the end of its belt.
                double belt = set.num("belt", tier, 0);
                if (belt >= 1) out.add(Line.of(Section.DELIVERY, "delivery.shape.area.belt",
                        String.valueOf((int) Math.min(DeliverySpec.BELT_LENGTH, Math.round(cp.range()) + 1)), secs(belt * 20), radius));
                else out.add(Line.of(Section.DELIVERY, "delivery.shape.area", range, radius));
            }
            case "around" -> out.add(Line.of(Section.DELIVERY, "delivery.shape.around", radius));
            case "arc" -> {
                if (set.has("angle") || Math.abs(cp.angle() - DeliverySpec.ARC_ANGLE) > 0.5) {
                    out.add(Line.of(Section.DELIVERY, "delivery.shape.arc", num(cp.angle()), radius));
                } else {
                    out.add(Line.of(Section.DELIVERY, "delivery.sweeping_arc", radius));
                }
            }
            case "touch" -> out.add(Line.of(Section.DELIVERY, "delivery.touch", String.valueOf(DeliveryRules.TOUCH_BASE_STRIKES + cp.extraTargets()),
                    secs(DeliveryRules.TOUCH_DURATION_TICKS * dur), pct(DeliveryRules.STRIKE_INTENSITY)));
            case "dash" -> out.add(Line.of(Section.DELIVERY, "delivery.dash_strike", range));
            case "blink" -> {
                // rf279: a blink that steps through walls says how thick a wall it takes.
                double through = settings(g).num("through", g.rarity().ordinal(), 0);
                if (through >= 1) out.add(Line.of(Section.DELIVERY, "delivery.blink.through", range, String.valueOf((int) through),
                        num(cp.radius() * DeliveryRules.BLINK_BURST_SHARE)));
                else out.add(Line.of(Section.DELIVERY, "delivery.blink", range, num(cp.radius() * DeliveryRules.BLINK_BURST_SHARE)));
            }
            case "self" -> out.add(Line.of(Section.DELIVERY, "delivery.self_transform"));
            case "trap" -> out.add(Line.of(Section.DELIVERY, "delivery.ground_trap", range, radius,
                    secs(DeliveryRules.TRAP_TICKS * dur), String.valueOf(DeliveryRules.MAX_TRAPS)));
            case "wall" -> out.add(Line.of(Section.DELIVERY, "delivery.wall", String.valueOf(2 * (int) Math.round(cp.radius()) + 1),
                    String.valueOf(DeliveryRules.wallHeight(g)), range,
                    fx.permanentTerrain() ? new Key("explain.relicforge.never") : secs(DeliveryRules.TERRAIN_TICKS * dur)));
            case "sentinel" -> {
                out.add(Line.of(Section.DELIVERY, "delivery.sentinel", secs(DeliveryRules.SENTINEL_TICKS * dur),
                        num(DeliveryRules.sentinelReach(cp)), String.valueOf(shots), secs(DeliveryRules.SENTINEL_INTERVAL),
                        String.valueOf(DeliveryRules.MAX_SENTINELS)));
                // rf289: the Mall's Window Display stands a shop mannequin there instead.
                if (set.look().equals("mannequin")) out.add(Line.of(Section.DELIVERY, "delivery.look.mannequin"));
            }
            default -> out.add(Line.of(Section.DELIVERY, "delivery.generic", range));
        }
    }

    /** True when the relic's casts (or its conjured weapon) fire real shots: its delivery or form is a missile (rf201). */
    public static boolean firesShots(RelicGenome g, AxisPool pool) {
        if (pool == null) return false;
        if (pool.get(AxisType.DELIVERY, g.delivery()).map(e -> e.provides().contains("missile")).orElse(false)) return true;
        return g.hasForm() && pool.get(AxisType.FORM, g.form()).map(e -> e.provides().contains("missile")).orElse(false);
    }

    /**
     * What a relic's shot does in the air (rf201, core.cast.ProjectileSpec): passing through, glancing off, coming home,
     * clinging, bursting and splitting. Written from the spec, so a datapack's shot explains itself too. The four
     * pre-rf201 shots (bolt, flask, spear, grenade) say nothing more here unless something changed them.
     */
    private static void shotLines(RelicGenome g, CastProfile cp, AxisPool pool, List<Line> out) {
        if (!firesShots(g, pool)) return;
        ProjectileSpec s = ProjectileSpec.of(g, pool);
        if (s.pierce() > 0) {
            if (s.pierce() >= 16) out.add(Line.of(Section.DELIVERY, "shot.pierce_all", pct(1 - s.falloff())));
            else out.add(Line.of(Section.DELIVERY, "shot.pierce", String.valueOf(s.pierce()), pct(1 - s.falloff())));
        }
        if (s.bounces() > 0) out.add(Line.of(Section.DELIVERY, "shot.bounce", String.valueOf(s.bounces())));
        if (s.returns()) out.add(Line.of(Section.DELIVERY, "shot.returns", num(cp.range())));
        if (s.drops()) {
            // rf257: a falling volley; the patch widens with how many fall (RelicProjectile.rain).
            int n = s.count() + cp.extraTargets();
            out.add(Line.of(Section.DELIVERY, "shot.drop", num(s.drop()), num(2 * ProjectileSpec.dropPatch(n))));
        }
        if (s.trips()) {
            // rf257: a mine.
            out.add(Line.of(Section.DELIVERY, "shot.trip", secs(ProjectileSpec.ARMING_TICKS), num(s.trip()), secs(s.fuseTicks()),
                    num(s.splash())));
        } else if (s.clings()) {
            // Without a splash the burst hits only what it clung to (RelicProjectile.burst).
            if (s.splash() > 0) out.add(Line.of(Section.DELIVERY, "shot.cling", secs(s.fuseTicks()), num(s.splash())));
            else out.add(Line.of(Section.DELIVERY, "shot.cling.single", secs(s.fuseTicks())));
        } else if (s.splash() > 0 && !lobbedPreset(g)) {
            out.add(Line.of(Section.DELIVERY, "shot.splash", num(s.splash())));
        }
        if (s.fragments() > 0) out.add(Line.of(Section.DELIVERY, "shot.fragments", String.valueOf(s.fragments()), pct(s.fragmentShare())));
        if (s.homing() > 0 && !g.activeModifiers().contains("homing")) out.add(Line.of(Section.DELIVERY, "shot.homing"));
        if (s.carom() > 0 && s.bounces() > 0) out.add(Line.of(Section.DELIVERY, "shot.carom", pct(s.carom())));
    }

    /** rf257: the motifs that change how a relic's shots fly, with their numbers from their tweaks. */
    private static void shotMotifLines(RelicGenome g, List<Line> out) {
        AxisPool pool = POOL.get();
        if (pool == null || !firesShots(g, pool)) return;
        for (String m : g.activeMotifs()) {
            ProjectileSpec.Tweak t = pool.get(AxisType.MOTIF, m).map(AxisEntry::projectile).orElse(ProjectileSpec.Tweak.NONE);
            switch (m) {
                case "velocity" -> out.add(Line.of(Section.MOTIF, "motif.velocity", pct(t.times().getOrDefault("speed", 1.0) - 1),
                        pct(1 - t.times().getOrDefault("gravity", 1.0))));
                case "hail" -> out.add(Line.of(Section.MOTIF, "motif.hail", num(t.add().getOrDefault("count", 0.0)),
                        pct(t.times().getOrDefault("share", 1.0))));
                case "carom" -> out.add(Line.of(Section.MOTIF, "motif.carom", num(t.add().getOrDefault("bounces", 0.0)),
                        pct(t.add().getOrDefault("carom", 0.0))));
                default -> { }
            }
        }
    }

    /** Flasks and grenades say how wide they burst in their own lines. */
    private static boolean lobbedPreset(RelicGenome g) {
        String look = look(g);
        return g.delivery().equals("lobbed_flask") || look.equals("flask") || look.equals("grenade");
    }

    /** The built-in form {@code g}'s form works like (rf242: a data form goes by the one it's made like). */
    private static String look(RelicGenome g) {
        return g.hasForm() ? com.jams.relicforge.core.conjure.FormSpec.look(POOL.get(), g.form()) : g.form();
    }

    /**
     * Martial arts (cast.martial): what the art does, then how it uses the weapon in hand, then what a favoured weapon
     * adds. The numbers come from {@link com.jams.relicforge.core.martial.MartialRules}, the same ones the arts use.
     */
    private static void martialLines(RelicGenome g, CastProfile cp, com.jams.relicforge.core.martial.MartialArt art, List<Line> out) {
        String radius = num(cp.radius());
        double rangeScale = cp.range() / 24.0;
        String key = "delivery." + art.id;
        switch (art) {
            case SWEEPING_ARC -> out.add(Line.of(Section.DELIVERY, key, radius));
            case HEAVY_BLOW -> out.add(Line.of(Section.DELIVERY, key, num(com.jams.relicforge.core.martial.MartialRules.heavyWeapon(2)),
                    secs(EffectProfile.OVERCHARGE_MAX_TICKS), secs(com.jams.relicforge.core.martial.MartialRules.HEAVY_STUN_TICKS)));
            case FLURRY -> out.add(Line.of(Section.DELIVERY, key, String.valueOf(com.jams.relicforge.core.martial.MartialRules.FLURRY_HITS)));
            case CRESCENT_WAVE -> out.add(Line.of(Section.DELIVERY, key,
                    num(com.jams.relicforge.core.martial.MartialRules.waveRange(cp.range(), false)),
                    num(2 * com.jams.relicforge.core.martial.MartialRules.waveHalfWidth(cp.radius(), false))));
            case SHOVE -> out.add(Line.of(Section.DELIVERY, key, pct(com.jams.relicforge.core.martial.MartialRules.SLAM_SHARE)));
            case WHIRLWIND -> out.add(Line.of(Section.DELIVERY, key));
            case LAUNCHER -> out.add(Line.of(Section.DELIVERY, key, secs(com.jams.relicforge.core.martial.MartialRules.FOLLOW_WINDOW),
                    pct(com.jams.relicforge.core.martial.MartialRules.AIRBORNE_BONUS)));
            case REND -> out.add(Line.of(Section.DELIVERY, key, String.valueOf(com.jams.relicforge.core.martial.MartialRules.REND_CHARGES),
                    secs(com.jams.relicforge.core.martial.MartialRules.REND_TICKS)));
            case WEAPON_THROW -> out.add(Line.of(Section.DELIVERY, key, num(com.jams.relicforge.core.martial.MartialRules.THROW_RANGE * rangeScale),
                    pct(com.jams.relicforge.core.martial.MartialRules.RECALL_SHARE), secs(com.jams.relicforge.core.martial.MartialRules.THROW_HOLD_TICKS)));
            case IMPALE -> out.add(Line.of(Section.DELIVERY, key, num(com.jams.relicforge.core.martial.MartialRules.IMPALE_LUNGE * rangeScale)));
            case LEAP_SLAM -> out.add(Line.of(Section.DELIVERY, key, num(com.jams.relicforge.core.martial.MartialRules.LEAP_RANGE * rangeScale), radius));
            case GRAB -> out.add(Line.of(Section.DELIVERY, key, secs(com.jams.relicforge.core.martial.MartialRules.GRAB_MAX_TICKS)));
            case WARCRY -> out.add(Line.of(Section.DELIVERY, key, num(com.jams.relicforge.core.martial.MartialRules.WARCRY_RADIUS * cp.radius() / 4.0),
                    secs(com.jams.relicforge.core.martial.MartialRules.WARCRY_EDGE_TICKS * DeliveryRules.durationScale(g)),
                    new Key(!g.elements().isEmpty() && com.jams.relicforge.core.martial.MartialRules.frightens(g.elements().get(0))
                            ? "explain.relicforge.delivery.warcry.fear" : "explain.relicforge.delivery.warcry.taunt")));
            case EXECUTE -> out.add(Line.of(Section.DELIVERY, key, num(com.jams.relicforge.core.martial.MartialRules.executeScale(0.9))));
            case RIPOSTE -> out.add(Line.of(Section.DELIVERY, key, secs(com.jams.relicforge.core.martial.MartialRules.GUARD_TICKS)));
            case BLADE_DANCE -> out.add(Line.of(Section.DELIVERY, key,
                    String.valueOf(com.jams.relicforge.core.martial.MartialRules.DANCE_TARGETS + cp.extraTargets() - 2),
                    num(com.jams.relicforge.core.martial.MartialRules.DANCE_REACH)));
            case SEVERANCE -> out.add(Line.of(Section.DELIVERY, key, num(com.jams.relicforge.core.martial.MartialRules.severLength(cp.range()))));
            case LURCH -> out.add(Line.of(Section.DELIVERY, key));
            case SHOULDER_SHOVE -> out.add(Line.of(Section.DELIVERY, key));
            case THOUSAND_CUTS -> out.add(Line.of(Section.DELIVERY, key,
                    num(com.jams.relicforge.core.martial.MartialRules.CUTS_RADIUS * cp.radius() / 4.0),
                    secs(com.jams.relicforge.core.martial.MartialRules.CUTS_TICKS)));
        }
        if (art.weapon > 0) out.add(Line.of(Section.DELIVERY, "delivery.martial.swing", num(art.weapon), pct(art.relic)));
        else out.add(Line.of(Section.DELIVERY, "delivery.martial.no_swing", pct(art.relic)));
        if (!art.affinity.isEmpty()) out.add(Line.of(Section.DELIVERY, "delivery.martial.favoured." + art.id,
                pct(com.jams.relicforge.core.martial.MartialRules.AFFINITY_BONUS)));
    }

    /** Conjured relics: what the cast hands you, then what its form does. */
    private static void conjuredLines(RelicGenome g, CastProfile cp, EffectProfile fx, ConjuredSpec spec, List<Line> out) {
        // rf242: a form written as data goes by its own name, made like a built-in one (core.conjure.FormSpec).
        boolean own = com.jams.relicforge.core.conjure.FormSpec.own(POOL.get(), g.form());
        Key look = new Key("relicforge.form." + spec.form());
        Object form = own && !g.form().equals(spec.form()) ? formName(g.form()) : look;
        String life = secs(spec.lifetimeTicks());
        String charges = String.valueOf(spec.charges());
        switch (spec.kind()) {
            case WIELDED -> out.add(Line.of(Section.DELIVERY, "conjured.wielded", form, life));
            case THROWABLE -> out.add(Line.of(Section.DELIVERY, "conjured.throwable", charges, form, life));
            case TRAP -> out.add(Line.of(Section.DELIVERY, "conjured.trap", charges, form, life, String.valueOf(spec.maxDevices())));
            case PLACEABLE -> {
                if (fx.permanentTerrain()) out.add(Line.of(Section.DELIVERY, "conjured.placeable.permanent", charges, form, life));
                else out.add(Line.of(Section.DELIVERY, "conjured.placeable", charges, form, life, secs(spec.deviceTicks())));
            }
        }
        if (spec.shared()) out.add(Line.of(Section.DELIVERY, "conjured.shared"));
        else out.add(Line.of(Section.DELIVERY, "conjured.bound"));

        String dmg = num(spec.weaponDamage() + 1);
        String speed = num(spec.attackSpeed());
        double widen = cp.radius() / 2.5;
        if (own) {
            if (!g.form().equals(spec.form())) out.add(Line.of(Section.DELIVERY, "form.like", form, look));
            if (spec.kind() == ConjuredSpec.Kind.WIELDED && !OWN_HANDLING.contains(spec.form())) {
                if (spec.reachBonus() > 0) out.add(Line.of(Section.DELIVERY, "form.data.numbers", dmg, speed, num(spec.reachBonus())));
                else out.add(Line.of(Section.DELIVERY, "form.data.numbers.arm", dmg, speed));
                trickLine(spec, out);
                return;
            }
        }
        switch (spec.form()) {
            case "blade" -> out.add(Line.of(Section.DELIVERY, "form.blade", dmg, speed, String.valueOf(ConjuredSpec.FLURRY_EVERY),
                    num(ConjuredSpec.FLURRY_RADIUS), pct(ConjuredSpec.FLURRY_SHARE)));
            case "greataxe" -> out.add(Line.of(Section.DELIVERY, "form.greataxe", dmg, speed, num(ConjuredSpec.CLEAVE_RADIUS + spec.reachBonus()),
                    pct(ConjuredSpec.CLEAVE_SHARE)));
            case "hammer" -> out.add(Line.of(Section.DELIVERY, "form.hammer", dmg, speed, num(ConjuredSpec.SHOCKWAVE_RADIUS),
                    pct(ConjuredSpec.SHOCKWAVE_SHARE)));
            case "spear" -> out.add(Line.of(Section.DELIVERY, "form.spear", dmg, speed, num(spec.reachBonus())));
            case "bow" -> out.add(Line.of(Section.DELIVERY, "form.bow", secs(ConjuredSpec.BOW_DRAW_TICKS)));
            case "chakram" -> out.add(Line.of(Section.DELIVERY, "form.chakram", dmg, speed,
                    num(ConjuredSpec.CHAKRAM_RANGE * cp.range() / 24.0), secs(ConjuredSpec.CHAKRAM_COOLDOWN)));
            case "shield" -> out.add(Line.of(Section.DELIVERY, "form.shield", dmg, pct(ConjuredSpec.BASH_SHARE)));
            case "gauntlet" -> out.add(Line.of(Section.DELIVERY, "form.gauntlet", dmg, speed, String.valueOf(ConjuredSpec.COMBO_HITS),
                    num(ConjuredSpec.COMBO_MULTIPLIER)));
            case "dagger" -> out.add(Line.of(Section.DELIVERY, "form.dagger", dmg, speed, num(ConjuredSpec.BACKSTAB_MULTIPLIER)));
            case "greatsword" -> out.add(Line.of(Section.DELIVERY, "form.greatsword", dmg, speed, num(ConjuredSpec.RIFT_LENGTH),
                    pct(ConjuredSpec.RIFT_SHARE)));
            case "katana" -> out.add(Line.of(Section.DELIVERY, "form.katana", dmg, speed, secs(ConjuredSpec.SHEATHE_TICKS),
                    num(ConjuredSpec.DRAW_MULTIPLIER), num(ConjuredSpec.DRAW_THROUGH)));
            case "rapier" -> out.add(Line.of(Section.DELIVERY, "form.rapier", dmg, speed, String.valueOf(ConjuredSpec.THRUST_EVERY),
                    num(ConjuredSpec.THRUST_MULTIPLIER)));
            case "scythe" -> out.add(Line.of(Section.DELIVERY, "form.scythe", dmg, speed, num(ConjuredSpec.REAP_RADIUS),
                    pct(ConjuredSpec.REAP_SHARE), num(ConjuredSpec.REAP_HEAL / 2.0)));
            case "mace" -> out.add(Line.of(Section.DELIVERY, "form.mace", dmg, speed, secs(ConjuredSpec.CRUSH_STUN_TICKS)));
            case "halberd" -> out.add(Line.of(Section.DELIVERY, "form.halberd", dmg, speed, num(spec.reachBonus()),
                    num(ConjuredSpec.BRACE_MULTIPLIER)));
            case "staff" -> out.add(Line.of(Section.DELIVERY, "form.staff", dmg, speed, pct(ConjuredSpec.FOCUS_SHARE),
                    secs(ConjuredSpec.FOCUS_COOLDOWN)));
            case "claws" -> out.add(Line.of(Section.DELIVERY, "form.claws", dmg, speed, num(ConjuredSpec.POUNCE_RANGE),
                    secs(ConjuredSpec.POUNCE_COOLDOWN)));
            case "javelin" -> out.add(Line.of(Section.DELIVERY, "form.javelin", secs(ConjuredSpec.THROW_CHARGE_TICKS)));
            case "harpoon" -> out.add(Line.of(Section.DELIVERY, "form.harpoon", secs(ConjuredSpec.THROW_CHARGE_TICKS)));
            case "flask" -> out.add(Line.of(Section.DELIVERY, "form.flask", num(ConjuredSpec.FLASK_RADIUS), secs(fx.zoneTicks())));
            case "grenade" -> out.add(Line.of(Section.DELIVERY, "form.grenade", num(ConjuredSpec.GRENADE_RADIUS)));
            case "glyph" -> out.add(Line.of(Section.DELIVERY, "form.glyph", num(cp.radius()), secs(spec.deviceTicks())));
            case "mine" -> {
                // rf252: a mine with a share of its own (the minefield's) doesn't hit at a mine's 130%.
                if (Math.abs(spec.hitIntensity() - ConjuredSpec.MINE_SHARE) > 1e-9) {
                    out.add(Line.of(Section.DELIVERY, "form.mine.share", num(ConjuredSpec.MINE_RADIUS * widen), pct(spec.hitIntensity()),
                            secs(spec.deviceTicks())));
                } else {
                    out.add(Line.of(Section.DELIVERY, "form.mine", num(ConjuredSpec.MINE_RADIUS * widen), secs(spec.deviceTicks())));
                }
            }
            case "totem" -> out.add(Line.of(Section.DELIVERY, "form.totem", num(ConjuredSpec.TOTEM_RADIUS * widen),
                    secs(g.activeMotifs().contains("resonance") ? ConjuredSpec.TOTEM_INTERVAL / 2.0 : ConjuredSpec.TOTEM_INTERVAL),
                    secs(spec.deviceTicks())));
            case "snare" -> {
                // rf252: jaws hold one creature instead (trickLine says how long).
                if (spec.trick().equals("jaws")) out.add(Line.of(Section.DELIVERY, "form.snare.jaws", num(1.5 * widen), secs(spec.deviceTicks())));
                else out.add(Line.of(Section.DELIVERY, "form.snare", num(1.5 * widen), secs(ConjuredSpec.SNARE_ROOT_TICKS), secs(spec.deviceTicks())));
            }
            case "pillar" -> out.add(Line.of(Section.DELIVERY, "form.pillar",
                    String.valueOf(ConjuredSpec.PILLAR_HEIGHT + (g.activeModifiers().contains("widened") ? 1 : 0))));
            case "barricade" -> out.add(Line.of(Section.DELIVERY, "form.barricade",
                    String.valueOf(5 + (g.activeModifiers().contains("widened") ? 2 : 0)), String.valueOf(DeliveryRules.wallHeight(g))));
            case "bridge" -> out.add(Line.of(Section.DELIVERY, "form.bridge",
                    String.valueOf(ConjuredSpec.BRIDGE_LENGTH + (g.activeModifiers().contains("extended_range") ? 4 : 0))));
            case "dome" -> out.add(Line.of(Section.DELIVERY, "form.dome",
                    String.valueOf(ConjuredSpec.DOME_RADIUS + (g.activeModifiers().contains("widened") ? 1 : 0))));
            default -> {}
        }
        // A data form made like a shield, staff or claws keeps that weapon's right-click and may still carry a trick.
        if (own && OWN_HANDLING.contains(spec.form())) trickLine(spec, out);
        // rf252: so may a trap.
        if (own && (spec.kind() == ConjuredSpec.Kind.TRAP || spec.kind() == ConjuredSpec.Kind.THROWABLE)) trickLine(spec, out);
    }

    /** Weapons whose right-click is their own: a form made like one is explained as that weapon. */
    private static final java.util.Set<String> OWN_HANDLING = java.util.Set.of("bow", "chakram", "shield", "staff", "claws");

    /** A form's name: its first word (a datapack form has no name of its own in the lang file). */
    private static Object formName(String form) {
        AxisPool pool = POOL.get();
        List<String> words = pool == null ? List.of() : pool.get(AxisType.FORM, form).map(AxisEntry::words).orElse(List.of());
        return words.isEmpty() ? form : words.get(0);
    }

    /** rf242: what a weapon's trick does, apart from the weapon it comes from. */
    private static void trickLine(ConjuredSpec spec, List<Line> out) {
        switch (spec.trick()) {
            case "flurry" -> out.add(Line.of(Section.DELIVERY, "form.trick.flurry", String.valueOf(ConjuredSpec.FLURRY_EVERY),
                    num(ConjuredSpec.FLURRY_RADIUS), pct(ConjuredSpec.FLURRY_SHARE)));
            case "cleave" -> out.add(Line.of(Section.DELIVERY, "form.trick.cleave", num(ConjuredSpec.CLEAVE_RADIUS + spec.reachBonus()),
                    pct(ConjuredSpec.CLEAVE_SHARE)));
            case "shockwave" -> out.add(Line.of(Section.DELIVERY, "form.trick.shockwave", num(ConjuredSpec.SHOCKWAVE_RADIUS),
                    pct(ConjuredSpec.SHOCKWAVE_SHARE)));
            case "combo" -> out.add(Line.of(Section.DELIVERY, "form.trick.combo", String.valueOf(ConjuredSpec.COMBO_HITS),
                    num(ConjuredSpec.COMBO_MULTIPLIER)));
            case "backstab" -> out.add(Line.of(Section.DELIVERY, "form.trick.backstab", num(ConjuredSpec.BACKSTAB_MULTIPLIER)));
            case "rift" -> out.add(Line.of(Section.DELIVERY, "form.trick.rift", num(ConjuredSpec.RIFT_LENGTH), pct(ConjuredSpec.RIFT_SHARE)));
            case "draw_cut" -> out.add(Line.of(Section.DELIVERY, "form.trick.draw_cut", secs(ConjuredSpec.SHEATHE_TICKS),
                    num(ConjuredSpec.DRAW_MULTIPLIER), num(ConjuredSpec.DRAW_THROUGH)));
            case "thrust" -> out.add(Line.of(Section.DELIVERY, "form.trick.thrust", String.valueOf(ConjuredSpec.THRUST_EVERY),
                    num(ConjuredSpec.THRUST_MULTIPLIER)));
            case "reap" -> out.add(Line.of(Section.DELIVERY, "form.trick.reap", num(ConjuredSpec.REAP_RADIUS), pct(ConjuredSpec.REAP_SHARE),
                    num(ConjuredSpec.REAP_HEAL / 2.0)));
            case "crush" -> out.add(Line.of(Section.DELIVERY, "form.trick.crush", secs(ConjuredSpec.CRUSH_STUN_TICKS)));
            case "brace" -> out.add(Line.of(Section.DELIVERY, "form.trick.brace", num(ConjuredSpec.BRACE_MULTIPLIER)));
            // rf252: tricks of the forms written as data.
            case "hook" -> out.add(Line.of(Section.DELIVERY, "form.trick.hook", num(ConjuredSpec.HOOK_STOP), secs(ConjuredSpec.HOOK_SLOW_TICKS),
                    secs(ConjuredSpec.HOOK_COOLDOWN)));
            case "pin" -> out.add(Line.of(Section.DELIVERY, "form.trick.pin", String.valueOf(ConjuredSpec.PIN_EVERY),
                    num(ConjuredSpec.PIN_MULTIPLIER), secs(ConjuredSpec.PIN_TICKS)));
            case "hobble" -> out.add(Line.of(Section.DELIVERY, "form.trick.hobble", secs(ConjuredSpec.HOBBLE_TICKS)));
            case "jaws" -> out.add(Line.of(Section.DELIVERY, "form.trick.jaws", secs(ConjuredSpec.JAWS_TICKS)));
            case "gather" -> out.add(Line.of(Section.DELIVERY, "form.trick.gather"));
            default -> {}
        }
    }

    // --- damage ------------------------------------------------------------------------------

    private static void damageLine(RelicGenome g, CastProfile cp, List<Line> out) {
        String own = POOL.get() == null ? "" : EffectProfile.hitType(g.payloads(), POOL.get()); // rf282: a payload's own damage type
        Key type = new Key("explain.relicforge.damage_type." + (own.isEmpty() ? damageType(g.elements().isEmpty() ? "" : g.elements().get(0)) : own));
        double share = POOL.get() == null ? EffectProfile.hitShare(g.payloads()) : EffectProfile.hitShare(g.payloads(), POOL.get(), scale(g));
        if (share <= 0) {
            if (!g.delivery().equals("self_transform") && !g.delivery().equals("veil")) {
                out.add(Line.of(Section.DAMAGE, "damage.none"));
                hitLines(g, cp, out); // what it strikes still takes its element's hit
            }
            return;
        }
        double perHit = cp.damage() * share;
        ConjuredSpec spec = ConjuredSpec.of(g, POOL.get());
        if (spec != null) {
            String key = switch (spec.kind()) {
                case WIELDED -> switch (spec.form()) {
                    case "bow" -> "damage.per_shot";
                    case "chakram" -> "damage.per_pass";
                    default -> "damage.per_weapon_hit";
                };
                case THROWABLE -> "damage.per_throw";
                case TRAP -> spec.form().equals("totem") ? "damage.per_pulse" : "damage.per_trigger";
                case PLACEABLE -> spec.form().equals("pillar") || spec.form().equals("barricade") ? "damage.per_rise" : null;
            };
            if (key != null) out.add(Line.of(Section.DAMAGE, key, num(perHit * spec.hitIntensity()), type));
            hitLines(g, cp, out);
            return;
        }
        if (g.delivery().equals("touch")) perHit *= DeliveryRules.STRIKE_INTENSITY;
        if (cp.sustained()) {
            // Pulses carry their share of a second (intensity = pulse length in seconds).
            out.add(Line.of(Section.DAMAGE, "damage.per_second", num(perHit), type));
        } else {
            out.add(Line.of(Section.DAMAGE, g.delivery().equals("touch") ? "damage.per_strike" : "damage.per_hit", num(perHit), type));
        }
        if (ElementBook.any(g.elements(), "verdant")) {
            // rf96: vines root what it hits; things grow where it strikes the ground.
            out.add(Line.of(Section.EFFECT, "element.verdant", secs(com.jams.relicforge.core.effect.VerdantRules.rootTicks(1, false)),
                    secs(com.jams.relicforge.core.effect.VerdantRules.IMMUNE_TICKS),
                    String.valueOf(com.jams.relicforge.core.effect.VerdantRules.GROW_LIMIT),
                    num(com.jams.relicforge.core.effect.VerdantRules.GROW_RADIUS)));
        }
        hitLines(g, cp, out);
    }

    /** rf255: what a data element's hits do besides their damage, and how long a creature is spared after. */
    private static void hitLines(RelicGenome g, CastProfile cp, List<Line> out) {
        EffectProfile fx = null;
        for (String e : g.elements()) {
            com.jams.relicforge.core.element.ElementSpec.Hit hit = ElementBook.hit(e);
            if (hit.isEmpty()) continue;
            if (fx == null) fx = EffectProfile.of(g, POOL.get() != null ? POOL.get() : com.jams.relicforge.core.axis.DefaultAxisPool.create());
            List<Key> phrases = new ArrayList<>();
            for (EffectSpec a : hit.effects()) phrases.add(effectPhrase(a, g, cp, fx));
            String spared = secs(hit.spared() * 20);
            if (phrases.size() == 1) out.add(Line.of(Section.EFFECT, "element.hit", elementName(e), phrases.get(0), spared));
            else {
                out.add(Line.of(Section.EFFECT, "element.hit.two", elementName(e), phrases.get(0), phrases.get(1), spared));
                for (Key more : phrases.subList(2, phrases.size())) out.add(Line.of(Section.EFFECT, "element.hit.more", elementName(e), more));
            }
        }
    }

    /** An element's name: a lang key for the mod's own data elements (bare ids), else its name as written. */
    private static Object elementName(String element) {
        if (element.indexOf(':') < 0 && !ElementBook.builtIn(element)) return new Key("relicforge.element." + element);
        return new Literal(ElementBook.name(element));
    }

    /** The damage type each element deals (see ElementStyle in the runtime; a datapack element may choose, rf206). */
    public static String damageType(String element) {
        return com.jams.relicforge.core.element.ElementBook.damageType(element);
    }

    // --- payloads ----------------------------------------------------------------------------

    private static void payloadLines(RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        String control = secs(cp.sustained() ? 30 : 80);
        String selfBuff = secs(cp.sustained() ? 40 : 100);
        for (String p : g.payloads()) {
            AxisEntry entry = POOL.get() == null ? null : POOL.get().get(AxisType.PAYLOAD, p).orElse(null);
            if (entry != null && entry.composed()) {
                composedPayloadLines(entry, g, cp, fx, out);
                continue;
            }
            switch (p) {
                case "damage_over_time" -> out.add(Line.of(Section.EFFECT, "payload.damage_over_time",
                        num(cp.damage() * fx.dotDpsFraction()), secs(fx.dotDurationTicks())));
                case "ignite" -> out.add(Line.of(Section.EFFECT, "payload.ignite", "4"));
                case "slow", "freeze", "blind" -> out.add(Line.of(Section.EFFECT, "payload." + p, control));
                case "knockback", "pull" -> out.add(Line.of(Section.EFFECT, "payload." + p));
                case "drain_mana", "drain_stamina" -> out.add(Line.of(Section.EFFECT, "payload." + p, num(cp.damage() * 0.3)));
                case "terrain_spikes" -> out.add(Line.of(Section.EFFECT, "payload.terrain_spikes", String.valueOf(fx.spikeCount()),
                        num(cp.damage() * DeliveryRules.SKEWER_SHARE), secs(DeliveryRules.SKEWER_TICKS),
                        fx.permanentTerrain() ? new Key("explain.relicforge.never") : secs(DeliveryRules.TERRAIN_TICKS)));
                case "barrier" -> out.add(Line.of(Section.EFFECT, "payload.barrier",
                        num(com.jams.relicforge.core.support.SupportRules.barrierPoints(cp.damage(), 1, 1, cp.sustained(), 0)),
                        secs(cp.sustained() ? com.jams.relicforge.core.support.SupportRules.SUSTAINED_BARRIER_TICKS
                                : com.jams.relicforge.core.support.SupportRules.BARRIER_TICKS)));
                case "heal" -> out.add(Line.of(Section.EFFECT, "payload.heal", num(cp.damage() * com.jams.relicforge.core.support.SupportRules.HEAL_SHARE)));
                case "haste", "invisibility" -> out.add(Line.of(Section.EFFECT, "payload." + p, selfBuff));
                // rf87: a parry: a moment in the veil's form (picked by element), however the relic is cast.
                case "phase" -> out.add(Line.of(Section.EFFECT, "payload.phase." + com.jams.relicforge.core.form.VeilForm.of(g.elements()).id(),
                        secs(com.jams.relicforge.core.form.VeilForm.parryTicks(g.rarity()))));
                case "usurp" -> out.add(Line.of(Section.EFFECT, "payload.usurp", secs(com.jams.relicforge.core.rank.RankRules.USURP_TICKS),
                        secs(com.jams.relicforge.core.rank.RankRules.USURP_REST)));
                case "read" -> out.add(Line.of(Section.EFFECT, "payload.read", String.valueOf(com.jams.relicforge.core.mimicry.MimicryRules.READ_WEIGHT),
                        secs(com.jams.relicforge.core.mimicry.MimicryRules.READ_TICKS))); // rf443
                default -> {} // burst_damage and stacking_affliction are covered by the damage and affliction lines
            }
        }
        if (supports(g)) out.add(Line.of(Section.EFFECT, "support.aim", num(com.jams.relicforge.core.support.SupportRules.FOCUS_RANGE)));
    }

    /** Payloads that help rather than harm, which can be handed to an ally by looking at them. */
    static final java.util.Set<String> SUPPORT_PAYLOADS = java.util.Set.of("heal", "haste", "barrier", "ward", "rally", "cleanse",
            "bolster", "invigorate");

    static boolean supports(RelicGenome g) {
        for (String p : g.payloads()) if (SUPPORT_PAYLOADS.contains(p)) return true;
        return false;
    }

    // --- composed payloads and motifs (written as data) --------------------------------------

    private static void composedPayloadLines(AxisEntry entry, RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        if (!entry.description().isEmpty()) {
            out.add(Line.of(Section.EFFECT, "custom", new Literal(entry.description())));
            return;
        }
        // rf251: only the moves that can be pressed. A toggle's or channel's pulses are plain taps, so its kit, holds,
        // sneak moves and aim never go off; a sneak move something else always takes sneak-cast from never does.
        boolean pulses = cp.sustained();
        var clash = com.jams.relicforge.core.cast.PressRules.sneakClash(g.delivery(), fx.secondary());
        int steps = com.jams.relicforge.core.cast.PressRules.steps(entry.effects());
        if (steps > 1 && !pulses) out.add(Line.of(Section.EFFECT, "kit", String.valueOf(steps),
                num(com.jams.relicforge.core.cast.PressRules.COMBO_WINDOW_TICKS / 20.0)));
        for (EffectSpec e : entry.effects()) {
            // in the damage line (2026-10-23: one that grows with the moment says how, below it)
            if (e.type().equals("damage") && e.target().equals("target") && !DamageScales.scaled(e)) continue;
            if (e.type().equals("prop")) continue; // P7b: only drawn

            if (pulses && (e.type().equals("aim") || !com.jams.relicforge.core.cast.PressRules.fires(e, com.jams.relicforge.core.cast.PressRules.Press.PLAIN))) continue;
            boolean sneak = com.jams.relicforge.core.cast.PressRules.SNEAK.equals(e.params().get("input"));
            if (sneak && clash == com.jams.relicforge.core.cast.PressRules.SneakClash.ALWAYS) continue;
            Key k = gated(e, effectPhrase(e, g, cp, fx), clash == com.jams.relicforge.core.cast.PressRules.SneakClash.SOMETIMES);
            out.add(new Line(Section.EFFECT, k.key(), k.args()));
            grows(e, Section.EFFECT, out);
        }
    }

    private static void ruleLines(RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        AxisPool pool = POOL.get();
        if (pool == null) return;
        for (String m : g.activeMotifs()) entryRuleLines(pool.get(AxisType.MOTIF, m).orElse(null), Section.MOTIF, g, cp, fx, out);
        // rf243: a modifier written as data may carry rules too.
        for (String m : g.activeModifiers()) {
            AxisEntry entry = pool.get(AxisType.MODIFIER, m).orElse(null);
            if (entry != null && !entry.rules().isEmpty()) entryRuleLines(entry, Section.MODIFIER, g, cp, fx, out);
        }
    }

    private static void entryRuleLines(AxisEntry entry, Section section, RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        if (entry == null || !entry.composed()) return;
        if (!entry.description().isEmpty()) {
            out.add(Line.of(section, "custom", new Literal(entry.description())));
            return;
        }
        for (MotifRule raw : entry.rules()) {
            // rf261: a chance (or any condition) that grows with rarity reads as this relic has it
            MotifRule r = new MotifRule(raw.when(), com.jams.relicforge.core.compose.Scaling.resolveConditions(raw.conditions(), scale(g)),
                    raw.actions(), raw.scope());
            Key when = whenPhrase(r);
            for (EffectSpec a : r.actions()) {
                out.add(Line.of(section, "rule", when, actionPhrase(a, g, cp, fx)));
                grows(a, section, out);
            }
        }
    }

    /**
     * Rules from outside a relic (artifact affixes, set bonuses) in plain words, with the numbers a
     * given relic would deal them at: one line per action.
     */
    public static List<Line> ruleLines(List<MotifRule> rules, RelicGenome g, AxisPool pool) {
        List<Line> out = new ArrayList<>();
        if (rules.isEmpty()) return out;
        CastProfile cp = CastProfile.of(g, pool);
        EffectProfile fx = EffectProfile.of(g, pool);
        for (MotifRule r : rules) {
            Key when = whenPhrase(r);
            for (EffectSpec a : r.actions()) out.add(Line.of(Section.MOTIF, "rule", when, actionPhrase(a, g, cp, fx)));
        }
        return out;
    }

    /** When a rule fires, in words: its trigger, then whatever else its conditions ask (rf203). */
    static Key whenPhrase(MotifRule r) {
        String w = Primitives.WHEN.contains(r.when()) ? r.when() : "cast";
        java.util.Set<String> said = new java.util.HashSet<>(java.util.Set.of("stacks", "seconds", "cooldown"));
        Key base;
        if (w.equals("interval")) base = Key.of("when.interval.every", secs(r.cond("seconds", 5) * 20));
        else if (w.equals("stacks_reached")) base = Key.of("when.stacks_reached", String.valueOf(r.threshold()));
        else if (w.equals("stacks_applied") && r.has("stacks")) base = Key.of("when.stacks_applied.at_least", String.valueOf((int) Math.round(r.cond("stacks", 1))));
        else if (w.equals("cast") && r.has("every")) base = said(said, "every", Key.of("when.cast.every", String.valueOf((int) Math.round(r.cond("every", 1)))));
        else if (w.equals("cast") && r.has("health_below")) base = said(said, "health_below", Key.of("when.cast.health_below", pct(r.cond("health_below", 1))));
        else if (w.equals("cast") && r.has("still_for")) base = said(said, "still_for", Key.of("when.cast.still_for", secs(r.cond("still_for", 0))));
        else if (w.equals("cast") && r.has("idle_for")) base = said(said, "idle_for", Key.of("when.cast.idle_for", secs(r.cond("idle_for", 0) * 20)));
        else if (r.has("chance")) base = said(said, "chance", Key.of("when." + w + ".chance", pct(r.cond("chance", 1))));
        else base = Key.of("when." + w);
        if (r.has("chance") && !said.contains("chance")) base = said(said, "chance", Key.of("when.sometimes", base, pct(r.cond("chance", 1))));
        Key clauses = null;
        for (Map.Entry<String, Object> c : r.conditions().entrySet()) {
            if (said.contains(c.getKey())) continue;
            for (Key k : clauses(c.getKey(), c.getValue())) clauses = clauses == null ? k : Key.of("if.and", clauses, k);
        }
        return clauses == null ? base : Key.of("when.if", base, clauses);
    }

    private static Key said(java.util.Set<String> said, String key, Key phrase) {
        said.add(key);
        return phrase;
    }

    /** One condition in words (a word list with exclusions makes two: "is undead" and "isn't a boss"). */
    private static List<Key> clauses(String key, Object v) {
        List<Key> out = new ArrayList<>();
        List<String> yes = Conditions.plain(v), no = Conditions.excluded(v);
        switch (key) {
            case "every" -> out.add(Key.of("if.every", String.valueOf((int) Math.round(number(v)))));
            case "health_below", "health_above", "target_health_below", "target_health_above" -> out.add(Key.of("if." + key, pct(number(v))));
            case "still_for" -> out.add(Key.of("if.still_for", secs(number(v))));
            case "idle_for" -> out.add(Key.of("if.idle_for", secs(number(v) * 20)));
            case "target_stacks" -> out.add(Key.of("if.target_stacks", String.valueOf((int) Math.round(number(v)))));
            case "distance_below", "distance_above", "light_below", "light_above", "y_below", "y_above", "foes_within", "depth_above", "crew_odd" -> out.add(Key.of("if." + key, num(number(v))));
            case "target", "self" -> {
                if (!yes.isEmpty()) out.add(Key.of("if." + key, either(yes, PowerExplainer::creatureWord)));
                if (!no.isEmpty()) out.add(Key.of("if." + key + "_not", either(no, PowerExplainer::creatureWord)));
            }
            case "target_effect", "self_effect" -> {
                if (!yes.isEmpty()) out.add(Key.of("if." + key, either(yes, PowerExplainer::effectName)));
                if (!no.isEmpty()) out.add(Key.of("if." + key + "_not", either(no, PowerExplainer::effectName)));
            }
            case "world" -> {
                if (!yes.isEmpty()) out.add((Key) either(yes, x -> Key.of("world." + x)));
                if (!no.isEmpty()) out.add((Key) either(no, x -> Key.of("world.not." + x)));
            }
            case "resource_above", "resource_below" -> {
                if (v instanceof Map<?, ?> m) for (Map.Entry<?, ?> r : m.entrySet()) {
                    out.add(Key.of("if." + key, num(number(r.getValue())), resourceName(String.valueOf(r.getKey()))));
                }
            }
            case "biome", "dimension" -> {
                if (!yes.isEmpty()) out.add(Key.of("if.in", either(yes, key.equals("biome") ? PowerExplainer::biomeName : PowerExplainer::dimensionName)));
                if (!no.isEmpty()) out.add(Key.of("if.not_in", either(no, key.equals("biome") ? PowerExplainer::biomeName : PowerExplainer::dimensionName)));
            }
            default -> {} // an unknown key: the loader already refused the rule
        }
        return out;
    }

    private static double number(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        return com.jams.relicforge.core.compose.Scaling.scaled(v)
                ? com.jams.relicforge.core.compose.Scaling.value((Map<?, ?>) v, com.jams.relicforge.core.compose.Scaling.Scale.BASE) : 0;
    }

    /** Words as a list ending in "or": "undead", "undead or a boss", "rain, snow or a storm". */
    private static Object either(List<String> words, java.util.function.Function<String, Object> phrase) {
        Object out = null;
        for (int i = 0; i < words.size(); i++) {
            Object w = phrase.apply(words.get(i));
            out = out == null ? w : Key.of(i == words.size() - 1 ? "if.or" : "if.list", out, w);
        }
        return out;
    }

    /** A kind or state ("undead", "in the air"), an entity id ("a Zombie") or an entity tag ("one of the skeletons"). */
    private static Object creatureWord(String w) {
        if (w.startsWith("#")) return Key.of("word.tag", new Literal(humane(w.substring(1))));
        if (w.contains(":")) return Key.of("word.entity", new Key("entity." + w.replace(':', '.')));
        return Key.of("word." + w);
    }

    private static Object effectName(String id) {
        String[] parts = id.contains(":") ? id.split(":", 2) : new String[]{"minecraft", id};
        return new Key("effect." + parts[0] + "." + parts[1]);
    }

    private static Object biomeName(String w) {
        if (w.startsWith("#")) return Key.of("word.biome_tag", new Literal(humane(w.substring(1)).replaceFirst("^is ", "")));
        return new Key("biome." + w.replace(':', '.'));
    }

    private static Object dimensionName(String w) {
        String name = humane(w);
        return new Literal(name.startsWith("the ") ? name : "the " + name);
    }

    /** "minecraft:the_nether" as "the nether". */
    private static String humane(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return path.replace('/', ' ').replace('_', ' ');
    }

    private static Key actionPhrase(EffectSpec a, RelicGenome g, CastProfile cp, EffectProfile fx) {
        a = com.jams.relicforge.core.compose.Scaling.resolve(a, scale(g)); // rf239: numbers that grow
        return switch (a.type()) {
            case "power" -> Key.of("do.power", pct(a.num("multiplier", 1) - 1));
            case "hit_power" -> Key.of("do.hit_power", num(a.num("multiplier", 1)));
            case "crescendo" -> Key.of("do.crescendo", secs(a.num("window", 80)), pct(a.num("per", 0.15)), pct(a.num("max", 0.6)));
            case "cost_to_health" -> Key.of("do.cost_to_health", pct(a.num("share", 0.05)),
                    new Key("resource.relicforge." + cp.resource().name().toLowerCase(Locale.ROOT)));
            case "refund" -> Key.of("do.refund", pct(a.num("share", 0.5)));
            case "cycle_element" -> Key.of("do.cycle_element", new Literal(String.join(" > ", g.elements())));
            case "afterimage" -> Key.of("do.afterimage", secs(a.num("delay", 30)), pct(a.num("power", 0.6)));
            case "rewind" -> Key.of("do.rewind", secs(a.num("delay", 60)));
            case "sacrifice_thrall" -> Key.of("do.sacrifice_thrall", pct(a.num("power", 1.5) - 1));
            case "quiet" -> Key.of("do.quiet", secs(a.num("ticks", 40)));   // rf291
            // Strange side step 3.
            case "wraparound" -> Key.of("do.wraparound");
            case "misfile" -> Key.of("do.misfile");
            case "house_rule" -> Key.of("do.house_rule", secs(a.num("seconds", 60) * 20), pct(a.num("max", 0.5)), secs(a.num("lockout", 10) * 20));
            case "unread" -> Key.of("do.unread", String.valueOf(a.integer("casts", 25)));
            default -> effectPhrase(a, g, cp, fx);
        };
    }

    /** rf236: an effect that fires only on one kind of press, or one step of a kit, says so first. */
    private static Key gated(EffectSpec e, Key phrase, boolean sneakShared) {
        Object input = e.params().get("input");
        String gate = sneakShared && com.jams.relicforge.core.cast.PressRules.SNEAK.equals(input) ? "sneak_shared" : String.valueOf(input);
        Key k = input != null && com.jams.relicforge.core.cast.PressRules.INPUTS.contains(String.valueOf(input))
                ? Key.of("gate." + gate, phrase) : phrase;
        return e.params().containsKey("step") ? Key.of("gate.step", String.valueOf(e.integer("step", 1)), k) : k;
    }

    /** A hit that grows with the moment (2026-10-23, core.compose.DamageScales): its floor, its ceiling and what it reads. */
    private static Key scaledDamage(EffectSpec e, CastProfile cp) {
        String by = e.str("scale_by", "");
        String low = num(cp.damage() * e.num("share", 0)), high = num(cp.damage() * DamageScales.ceiling(e));
        return switch (by) {
            case "isolation" -> Key.of("effect.damage_scale.isolation", low, high, num(e.num("radius", DamageScales.ISOLATION_RADIUS)));
            case "since_last_cast" -> Key.of("effect.damage_scale.since_last_cast", low, high, secs(e.num("full", DamageScales.FULL_SECONDS) * 20));
            case "same_target_streak" -> Key.of("effect.damage_scale.same_target_streak", low, high, secs(DamageScales.STREAK_WINDOW_SECONDS * 20));
            case "missing_health", "unaware", "target_size", "statuses" -> Key.of("effect.damage_scale." + by, low, high);
            default -> Key.of("effect.damage_scale.other", low, high);
        };
    }

    /** One effect primitive in plain words. */
    static Key effectPhrase(EffectSpec e, RelicGenome g, CastProfile cp, EffectProfile fx) {
        e = com.jams.relicforge.core.compose.Scaling.resolve(e, scale(g)); // rf239: numbers that grow
        boolean sus = cp.sustained();
        String t = e.target();
        String allies = num(Primitives.ALLY_RADIUS);
        return switch (e.type()) {
            case "damage" -> DamageScales.scaled(e) ? scaledDamage(e, cp)
                    : Key.of("effect.damage", num(cp.damage() * e.num("share", 0)), new Key("explain.relicforge.damage_type."
                    + (e.str("type", "").isEmpty() ? damageType(g.elements().isEmpty() ? "" : g.elements().get(0)) : e.str("type", ""))));
            case "mob_effect" -> {
                String id = e.str("effect", "minecraft:slowness");
                String[] parts = id.contains(":") ? id.split(":", 2) : new String[]{"minecraft", id};
                Key name = new Key("effect." + parts[0] + "." + parts[1]);
                Literal level = new Literal(roman(e.integer("amplifier", 0) + 1));
                String dur = secs(Primitives.seconds(e, 5, sus) * 20);
                yield switch (t) {
                    case "self" -> Key.of("effect.mob_effect.self", name, level, dur);
                    case "allies" -> Key.of("effect.mob_effect.allies", allies, name, level, dur);
                    default -> Key.of("effect.mob_effect", name, level, dur);
                };
            }
            case "knockback", "pull", "launch", "swap" -> Key.of("effect." + e.type());
            case "ignite" -> Key.of("effect.ignite", secs(Primitives.seconds(e, 4, sus) * 20));
            case "heal" -> {
                String amount = num(cp.damage() * e.num("share", 0.2));
                yield t.equals("self") ? Key.of("effect.heal.self", amount)
                        : t.equals("allies") ? Key.of("effect.heal.allies", allies, amount) : Key.of("effect.heal", amount);
            }
            // rf236: aim then confirm.
            case "aim" -> Key.of(com.jams.relicforge.core.cast.PressRules.sneakClash(g.delivery(), fx.secondary())
                    == com.jams.relicforge.core.cast.PressRules.SneakClash.ALWAYS ? "effect.aim_kept" : "effect.aim",
                    num(e.num("range", 32)), num(e.num("window", 5)));
            // rf238: data resources.
            case "spend" -> {
                Named name = resourceName(e.str("resource", ""));
                String amount = num(e.num("amount", 1));
                if (!com.jams.relicforge.core.resource.ResourceRules.all(e)) yield Key.of("effect.spend", amount, name);
                double per = e.num("power_per", 0);
                if (per >= 0.05) { // rf260: a few points at a time (combo points, souls, charges): each one counts
                    yield Key.of("effect.spend.all.power_each", name, amount, pct(per), num(com.jams.relicforge.core.resource.ResourceRules.MAX_POWER));
                }
                yield per > 0 ? Key.of("effect.spend.all.power", name, amount, pct(per * 10), num(com.jams.relicforge.core.resource.ResourceRules.MAX_POWER))
                        : Key.of("effect.spend.all", name, amount);
            }
            case "gain" -> Key.of(t.equals("target") ? "effect.gain" : "effect.gain.self", num(e.num("amount", 1)), resourceName(e.str("resource", "")));
            // rf226: healing over time and coming back.
            case "mend" -> {
                String amount = num(cp.damage() * e.num("share", 0.4)), secs = num(e.num("seconds", 8));
                String who = t.equals("self") ? "self" : t.equals("allies") ? "allies" : "target";
                String key = "effect.mend." + who + (Boolean.TRUE.equals(e.params().get("interrupt")) ? ".interrupt" : "");
                yield who.equals("allies") ? Key.of(key, allies, amount, secs) : Key.of(key, amount, secs);
            }
            case "undying" -> {
                String secs = num(e.num("seconds", 10)), hp = pct(Math.max(0, Math.min(1, e.num("health", 0.3))));
                yield t.equals("self") ? Key.of("effect.undying.self", secs, hp)
                        : t.equals("allies") ? Key.of("effect.undying.allies", secs, allies, hp) : Key.of("effect.undying", secs, hp);
            }
            case "revive" -> Key.of(t.equals("self") ? "effect.revive.self" : "effect.revive", num(e.num("radius", 4)),
                    num(e.num("window", 60)), pct(Math.max(0, Math.min(1, e.num("health", 0.5)))));
            case "ward" -> t.equals("allies")
                    ? Key.of("effect.ward.allies", allies, num(cp.damage() * e.num("share", 0.3)), secs(Primitives.seconds(e, 10, sus) * 20))
                    : Key.of("effect.ward.self", num(cp.damage() * e.num("share", 0.3)), secs(Primitives.seconds(e, 10, sus) * 20));
            case "cleanse" -> t.equals("allies") ? Key.of("effect.cleanse.allies", allies)
                    : t.equals("self") ? Key.of("effect.cleanse.self") : Key.of("effect.cleanse");
            case "drain", "restore" -> t.equals("allies") && e.type().equals("restore")
                    ? Key.of("effect.restore.allies", allies, num(cp.damage() * e.num("share", 0.3)),
                            new Key("resource.relicforge." + e.str("resource", "mana")))
                    : Key.of("effect." + e.type(), num(cp.damage() * e.num("share", 0.3)),
                            new Key("resource.relicforge." + e.str("resource", "mana")));
            case "root", "fear", "confuse", "disarm", "time_slow", "puppet", "mark", "silence" ->
                    Key.of("effect." + e.type(), secs(Primitives.seconds(e, 4, sus) * 20));
            case "stun" -> Key.of("effect.stun", secs(Primitives.seconds(e, 1.5, sus) * 20));
            case "vulnerable" -> Key.of("effect.vulnerable", secs(Primitives.seconds(e, 6, sus) * 20),
                    pct(0.25 * (e.integer("amplifier", 0) + 1)));
            case "shred" -> Key.of("effect.shred", pct(Math.min(1, 0.25 * (e.integer("amplifier", 0) + 1))),
                    secs(Primitives.seconds(e, 8, sus) * 20));
            case "gravity_well" -> Key.of(e.num("drown", 0) > 0 ? "effect.gravity_well.drown" : "effect.gravity_well",
                    num(e.num("radius", 5)), secs(e.num("seconds", 3) * 20));
            case "area" -> {
                List<EffectSpec> kids = e.children();
                Key first = kids.isEmpty() ? Key.of("effect.nothing") : effectPhrase(kids.get(0), g, cp, fx);
                yield Key.of(t.equals("self") ? "effect.area.self" : "effect.area", num(e.num("radius", 3)), first);
            }
            // rf282: a wait, then its effects; a haze left lying that keeps putting its effects on what stands in it.
            case "later" -> {
                List<EffectSpec> kids = e.children();
                Key first = kids.isEmpty() ? Key.of("effect.nothing") : effectPhrase(kids.get(0), g, cp, fx);
                yield e.num("stay", 0) > 0 ? Key.of("effect.later.stay", secs(Primitives.seconds(e, 5, sus) * 20), num(e.num("stay", 0)), first)
                        : Key.of("effect.later", secs(Primitives.seconds(e, 5, sus) * 20), first);
            }
            case "cloud" -> {
                List<EffectSpec> kids = e.children();
                Key first = kids.isEmpty() ? Key.of("effect.nothing") : effectPhrase(kids.get(0), g, cp, fx);
                yield Key.of(t.equals("self") ? "effect.cloud.self" : "effect.cloud", num(e.num("radius", 2.5)),
                        secs(Primitives.seconds(e, 3, sus) * 20), first);
            }
            case "self_damage" -> Key.of("effect.self_damage", pct(e.num("share", 0.05)));
            // The damage payloads' wounds (2026-10-23, core.compose.WoundRules).
            case "rupture" -> Key.of("effect.rupture", secs(e.num("seconds", WoundRules.RUPTURE_FUSE_SECONDS) * 20),
                    num(cp.damage() * e.num("share", WoundRules.RUPTURE_SHARE)), num(cp.damage() * e.num("add", WoundRules.RUPTURE_ADD)));
            case "impact" -> Key.of("effect.impact", num(cp.damage() * e.num("share", WoundRules.IMPACT_SHARE)),
                    num(cp.damage() * e.num("splash", WoundRules.IMPACT_SPLASH)));
            case "barbs" -> Key.of("effect.barbs", String.valueOf(e.integer("max", WoundRules.BARB_MAX)),
                    secs(e.num("seconds", WoundRules.BARB_SECONDS) * 20), num(cp.damage() * e.num("share", WoundRules.BARB_SHARE)));
            case "lacerate" -> Key.of("effect.lacerate", secs(Primitives.seconds(e, WoundRules.LACERATE_SECONDS, sus) * 20),
                    num(cp.damage() * e.num("still", WoundRules.LACERATE_STILL)), num(cp.damage() * e.num("moving", WoundRules.LACERATE_MOVING)));
            case "shrapnel" -> Key.of("effect.shrapnel", num(cp.damage() * e.num("share", WoundRules.SHRAPNEL_SHARE)),
                    num(e.num("range", WoundRules.SHRAPNEL_RANGE)));
            case "spillover" -> Key.of("effect.spillover", num(e.num("range", WoundRules.SPILL_RANGE)),
                    String.valueOf(e.integer("jumps", WoundRules.SPILL_JUMPS)), pct(e.num("keep", WoundRules.SPILL_KEEP)));
            case "breach" -> Key.of("effect.breach", num(e.num("multiplier", WoundRules.BREACH_MULTIPLIER)), pct(e.num("strip", WoundRules.BREACH_STRIP)));
            case "grievous" -> Key.of("effect.grievous", secs(Primitives.seconds(e, WoundRules.GRIEVOUS_SECONDS, sus) * 20),
                    secs(e.num("player_seconds", WoundRules.GRIEVOUS_PLAYER_SECONDS) * 20));
            case "aftershock" -> Key.of("effect.aftershock", secs(e.num("seconds", WoundRules.AFTERSHOCK_DELAY_SECONDS) * 20),
                    num(cp.damage() * e.num("share", WoundRules.AFTERSHOCK_SHARE)), num(e.num("radius", WoundRules.AFTERSHOCK_RADIUS)));
            case "consume_status" -> Key.of("effect.consume_status");
            case "in_sync" -> Key.of("effect.in_sync", pct(e.num("share", 0.5)), secs(com.jams.relicforge.core.manifest.StandRules.SYNC_WINDOW));
            case "add_stacks" -> Key.of("effect.add_stacks", String.valueOf(e.integer("amount", 1)), new Literal(fx.stackName()));
            case "consume_stacks" -> Key.of("effect.consume_stacks", new Literal(fx.stackName()));
            case "cascade" -> Key.of("effect.cascade", num(e.num("base", 3)), String.valueOf(e.integer("extra_stacks", 2)));
            case "freeze" -> Key.of("effect.freeze", secs(e.num("seconds", 6) * 20), num(e.num("thaw", 50)));
            case "burst" -> Key.of("effect.burst", num(cp.damage() * e.num("share", 1.5)), num(e.num("radius", 3)));
            case "amplify" -> Key.of("effect.amplify", pct(e.num("multiplier", 1.5) - 1), secs(e.num("seconds", 8) * 20));
            case "cast_relic" -> Key.of("effect.cast_relic", pct(e.num("power", 1)));
            case "raise_thrall", "command_thralls", "infect", "draw_card" -> Key.of("effect." + e.type());
            case "grave_mark", "banish", "trial_mark", "offering_mark" -> Key.of("effect." + e.type(), secs(e.num("seconds", 3) * 20));
            case "invoke_patron" -> Key.of("effect.invoke_patron", num(cp.damage() * e.num("share", 0.6)), num(com.jams.relicforge.core.patron.PatronSpec.SMITE_COST));
            case "string_up" -> Key.of("effect.string_up", secs(Primitives.seconds(e, 8, sus) * 20));
            case "plant_seed" -> Key.of("effect.plant_seed", secs(e.num("seconds", 8) * 20));
            case "tend_grove" -> Key.of("effect.tend_grove", num(e.num("radius", 16)), pct(e.num("share", 0.04)));
            case "jinx" -> Key.of("effect.jinx", secs(e.num("seconds", 8) * 20), pct(e.num("strength", 0.25)));
            // rf454: hemomancy's companions.
            case "exsanguinate" -> Key.of("effect.exsanguinate", num(cp.damage() * e.num("share", 0.25)));
            case "blood_burst" -> Key.of("effect.blood_burst", num(e.num("radius", 3)), pct(e.num("share", 0.5)));
            // Release (2026-10-19): marks for a released blade, and its echo on other relics' hits.
            case "spirit_cut" -> Key.of("effect.spirit_cut", secs(e.num("seconds", 8) * 20),
                    pct(com.jams.relicforge.core.release.ReleaseRules.CUT_BONUS));
            case "resonate" -> Key.of("effect.resonate", pct(e.num("share", 0.2)));
            case "infest" -> Key.of("effect.infest", secs(e.num("seconds", 6) * 20), String.valueOf(e.integer("motes", 4)));
            case "reflect" -> Key.of("effect.reflect", secs(e.num("seconds", 4) * 20));
            // Strange side step 3: the Off-Plan floors' odd payloads.
            case "redact" -> Key.of("effect.redact", secs(e.num("seconds", 6) * 20));
            case "fall_up" -> Key.of("effect.fall_up", secs(e.num("seconds", 2.5) * 20));
            case "impound" -> Key.of("effect.impound", secs(e.num("seconds", 10) * 20));
            case "dispossess" -> Key.of("effect.dispossess");
            case "out_of_service" -> Key.of("effect.out_of_service", secs(e.num("seconds", 4) * 20));
            case "finders_keepers" -> Key.of("effect.finders_keepers");
            case "unattended" -> Key.of("effect.unattended");
            case "wall_flat" -> Key.of("effect.wall_flat", secs(e.num("seconds", 3) * 20));
            case "corner" -> Key.of("effect.corner", num(e.num("radius", 6)));
            case "paper_cuts" -> Key.of("effect.paper_cuts", num(cp.damage() * e.num("share", 0.6)));
            case "close_quarters" -> Key.of("effect.close_quarters", num(cp.damage() * e.num("share", 0.5)));
            case "unfiled" -> Key.of("effect.unfiled");
            case "transpose" -> Key.of("effect.transpose", num(e.num("radius", 12)));
            case "wrong_room" -> Key.of("effect.wrong_room", secs(e.num("seconds", 4) * 20));
            case "cross_reference" -> Key.of("effect.cross_reference", num(cp.damage() * e.num("share", 0.5)));
            case "file_away" -> Key.of("effect.file_away", secs(e.num("seconds", 3) * 20));
            case "filed_under" -> Key.of("effect.filed_under", num(cp.damage() * e.num("share", 0.4)));
            case "rivet" -> Key.of("effect.rivet", secs(e.num("seconds", 2) * 20));
            case "strip" -> Key.of("effect.strip", secs(e.num("seconds", 6) * 20));
            case "scrap_plate" -> Key.of("effect.scrap_plate");
            case "last_plate" -> Key.of("effect.last_plate", num(cp.damage() * e.num("share", 0.5)));
            case "heavy" -> Key.of("effect.heavy", secs(e.num("seconds", 5) * 20));
            case "buoy" -> Key.of("effect.buoy", num(e.num("height", 4)));
            case "the_bends" -> Key.of("effect.the_bends", secs(e.num("seconds", 4) * 20), num(cp.damage() * e.num("share", 0.3)));
            case "overburden" -> Key.of("effect.overburden", num(cp.damage() * e.num("share", 0.6)));
            case "thrum" -> Key.of("effect.thrum", secs(e.num("seconds", 1) * 20), num(e.num("radius", 1.5)));
            case "tension" -> Key.of("effect.tension", num(e.num("radius", 8)), num(cp.damage() * e.num("share", 0.3)));
            case "unravel" -> Key.of("effect.unravel", secs(e.num("seconds", 4) * 20));
            case "tied_off" -> Key.of("effect.tied_off", num(e.num("radius", 5)), secs(e.num("seconds", 6) * 20));
            case "drawn_string" -> Key.of("effect.drawn_string", num(cp.damage() * e.num("share", 0.4)));
            case "resonant_span" -> Key.of("effect.resonant_span", num(cp.damage() * e.num("share", 0.25)));
            case "backflow" -> Key.of("effect.backflow", secs(e.num("seconds", 3) * 20));
            case "pressure_drop" -> Key.of("effect.pressure_drop", num(e.num("radius", 4)), num(cp.damage() * e.num("share", 0.25)));
            case "lockout" -> Key.of("effect.lockout", secs(e.num("seconds", 2) * 20));
            case "water_hammer" -> Key.of("effect.water_hammer", num(cp.damage() * e.num("share", 0.4)));
            case "hoist" -> Key.of("effect.hoist", num(e.num("height", 6)), secs(e.num("seconds", 2) * 20));
            case "tangle" -> Key.of("effect.tangle", secs(e.num("seconds", 4) * 20));
            case "flown_out" -> Key.of("effect.flown_out", num(e.num("distance", 10)));
            case "dead_weight" -> Key.of("effect.dead_weight", secs(e.num("seconds", 5) * 20));
            case "counterweight" -> Key.of("effect.counterweight", pct(e.num("share", 0.5)));
            case "wrong_number" -> Key.of("effect.wrong_number", num(cp.damage() * e.num("share", 0.6)));
            case "head_count" -> Key.of("effect.head_count", secs(e.num("seconds", 10) * 20));
            case "fold_over" -> Key.of("effect.fold_over");
            case "quicksand" -> Key.of("effect.quicksand", num(e.num("radius", 3)), secs(Primitives.seconds(e, 6, sus) * 20),
                    String.valueOf(com.jams.relicforge.core.control.QuicksandRules.depth(g.activeMotifs().contains("deep"))));
            case "duel" -> Key.of("effect.duel", secs(e.num("seconds", 60) * 20));
            case "deconstruct" -> Key.of("effect.deconstruct", pct(e.num("share", 0.1)));
            // Cornerstones 24-30 (2026-10-24).
            case "chart" -> Key.of("effect.chart", secs(e.num("seconds", 30) * 20));
            case "chart_echo" -> Key.of("effect.chart_echo", pct(e.num("power", 0.6)));
            case "drowse" -> Key.of("effect.drowse", secs(e.num("seconds", 6) * 20));
            case "nightmare" -> Key.of("effect.nightmare", pct(e.num("power", 0.5)), num(com.jams.relicforge.core.dream.DreamSpec.NIGHTMARE_REACH));
            case "seal_mark" -> Key.of("effect.seal_mark", secs(e.num("seconds", 20) * 20), num(com.jams.relicforge.core.seal.SealSpec.MARK_REACH));
            case "trap_seal" -> Key.of("effect.trap_seal", pct(e.num("power", 0.6)), com.jams.relicforge.core.seal.SealSpec.TRAP_SECONDS);
            case "polarize" -> Key.of("effect.polarize", secs(e.num("seconds", 8) * 20));
            case "attraction" -> Key.of("effect.attraction", secs(e.num("seconds", 3) * 20));
            case "glare" -> Key.of("effect.glare", secs(e.num("seconds", 8) * 20));
            case "prismatic" -> Key.of("effect.prismatic", pct(e.num("power", 0.4)));
            case "flash_mark" -> Key.of("effect.flash_mark", (int) e.num("every", 3));
            case "flash_image" -> Key.of("effect.flash_image", pct(e.num("power", 0.5)));
            case "flare" -> Key.of("effect.flare", secs(Primitives.seconds(e, 20, sus) * 20));
            case "shadow_bind" -> Key.of("effect.shadow_bind", secs(e.num("seconds", 3) * 20));
            case "nightfall" -> Key.of("effect.nightfall", num(e.num("radius", 2.5)), secs(e.num("seconds", 6) * 20));
            case "take_lock" -> Key.of("effect.take_lock");
            case "fate_knot" -> Key.of("effect.fate_knot", pct(e.num("share", 0.4)), secs(e.num("seconds", 8) * 20));
            case "clay_seed" -> Key.of("effect.clay_seed", pct(e.num("share", 0.5)), secs(e.num("seconds", 4) * 20));
            case "qi_strike" -> Key.of("effect.qi_strike", pct(e.num("share", 0.25)),
                    pct(com.jams.relicforge.core.rite.CultivationRite.QI_STRIKE_PER_REALM));
            case "sense" -> {
                // rf109: what it shows on a survey and where it leads a waymark.
                String kind = e.str("kind", "quarry");
                yield switch (kind) {
                    case "quarry" -> Key.of("effect.sense.quarry", secs(com.jams.relicforge.core.nav.Sense.GLOW_TICKS),
                            num(com.jams.relicforge.core.nav.Sense.SEEK_REACH));
                    case "kin" -> Key.of("effect.sense.kin", secs(com.jams.relicforge.core.nav.Sense.GLOW_TICKS),
                            num(com.jams.relicforge.core.nav.Sense.KIN_REACH));
                    case "prospect" -> Key.of("effect.sense.prospect", num(com.jams.relicforge.core.nav.Sense.ORE_SCAN),
                            num(com.jams.relicforge.core.nav.Sense.ORE_REACH));
                    case "cache" -> Key.of("effect.sense.cache", num(com.jams.relicforge.core.nav.Sense.SEEK_REACH));
                    default -> Key.of("effect.sense." + kind);
                };
            }
            case "nullify" -> Key.of("effect.nullify", num(e.num("radius", 4)), secs(e.num("seconds", 5) * 20));
            case "chain" -> Key.of("effect.chain", String.valueOf(com.jams.relicforge.core.control.ChainRules.chains(e.integer("count", 2),
                    g.rarity().ordinal())), secs(e.num("seconds", 6) * 20));
            // rf204: the world primitives.
            case "summon" -> {
                int count = Math.max(1, Math.min(6, e.integer("count", 1)));
                String id = e.str("entity", "minecraft:wolf");
                if (id.equals("minecraft:lightning_bolt")) yield Key.of(t.equals("self") ? "effect.summon.lightning.self" : "effect.summon.lightning",
                        String.valueOf(count));
                if (Primitives.NOT_CREATURES.contains(id)) yield Key.of(t.equals("self") ? "effect.summon.thing.self" : "effect.summon.thing",
                        entityName(id), String.valueOf(count));
                Key base = Key.of(t.equals("self") ? "effect.summon.self" : "effect.summon", entityName(e.str("entity", "minecraft:wolf")),
                        String.valueOf(count), secs(Primitives.seconds(e, 20, sus) * 20));
                yield Boolean.TRUE.equals(e.params().get("taunt")) || e.num("taunt", 0) > 0 ? Key.of("effect.summon.taunt", base) : base;
            }
            case "set_block" -> {
                List<String> replace = Conditions.words(e.params().get("replace"));
                Key where = Key.of(t.equals("self") ? "where.self" : "where.point");
                Object block = blockName(e.str("block", "element"));
                Key shape = shapePhrase(e);
                String dur = secs(Primitives.seconds(e, 10, sus) * 20);
                yield replace.isEmpty() || replace.equals(List.of("air"))
                        ? Key.of("effect.set_block", shape, block, where, dur)
                        : Key.of("effect.set_block.over", either(replace, PowerExplainer::replaceName), block, shape, where, dur);
            }
            case "attribute" -> {
                double amount = e.num("amount", 0);
                String op = e.str("operation", "add");
                String size = op.equals("add") ? (amount >= 0 ? "+" : "") + num(amount) : (amount >= 0 ? "+" : "-") + pct(Math.abs(amount)) + "%";
                Object name = attributeName(e.str("attribute", "minecraft:generic.armor"));
                String dur = secs(Primitives.seconds(e, 10, sus) * 20);
                yield switch (t) {
                    case "self" -> Key.of("effect.attribute.self", size, name, dur);
                    case "allies" -> Key.of("effect.attribute.allies", allies, size, name, dur);
                    default -> Key.of("effect.attribute", size, name, dur);
                };
            }
            case "teleport" -> Key.of("effect.teleport." + (Primitives.TELEPORT_TO.contains(e.str("to", "point")) ? e.str("to", "point") : "point"));
            case "recall" -> Key.of("effect.recall", secs(Primitives.seconds(e, 30, sus) * 20));
            // rf225: senses and illusions.
            case "reveal" -> {
                String what = com.jams.relicforge.core.compose.IllusionRules.what(e);
                String secs = num(e.num("seconds", 10)), r = num(com.jams.relicforge.core.compose.IllusionRules.radius(e));
                if (!what.equals("blocks")) {
                    yield Key.of("effect.reveal." + (com.jams.relicforge.core.compose.IllusionRules.REVEAL.contains(what) ? what : "creatures"), secs, r);
                }
                List<String> blocks = com.jams.relicforge.core.compose.IllusionRules.blocks(e);
                if (blocks.isEmpty()) yield Key.of("effect.reveal.creatures", secs, r);
                String first = blocks.get(0);
                Object name = first.startsWith("#") ? Key.of("word.reveal_tag", new Literal(humane(first.substring(1))))
                        : Key.of("word.reveal_block", blockName(first));
                yield blocks.size() == 1 ? Key.of("effect.reveal.blocks", secs, name, r)
                        : Key.of("effect.reveal.blocks_many", secs, name, String.valueOf(blocks.size() - 1), r);
            }
            case "scry" -> Key.of("effect.scry", num(e.num("seconds", 6)));
            case "decoy" -> {
                String where = e.target().equals("self") ? "self" : "point";
                int hits = Math.max(1, e.integer("hits", 1));
                String secs = num(e.num("seconds", 8)), r = num(e.num("radius", 10));
                int count = Math.max(1, Math.min(com.jams.relicforge.core.compose.IllusionRules.MAX_DECOY_COUNT, e.integer("count", 1)));
                if (count > 1) { // rf260: a ring of doubles (hall_of_mirrors)
                    String n = String.valueOf(count);
                    yield hits == 1 ? Key.of("effect.decoy.ring." + where, n, secs, r) : Key.of("effect.decoy.ring." + where + ".hits", n, secs, r, String.valueOf(hits));
                }
                yield hits == 1 ? Key.of("effect.decoy." + where, secs, r) : Key.of("effect.decoy." + where + ".hits", secs, r, String.valueOf(hits));
            }
            case "images" -> {
                int count = Math.max(1, e.integer("count", 3));
                yield Key.of(count == 1 ? "effect.images.one" : "effect.images", String.valueOf(count), num(e.num("seconds", 20)));
            }
            // rf223: mob control and shapes.
            case "taunt" -> Key.of("effect.taunt", secs(Primitives.seconds(e, 6, sus) * 20));
            case "pacify" -> Key.of("effect.pacify", secs(Primitives.seconds(e, 30, sus) * 20));
            case "borrow" -> Key.of("effect.borrow", secs(Primitives.seconds(e, 60, sus) * 20));
            case "tame" -> {
                double chance = Math.max(0, Math.min(1, e.num("chance", 1)));
                yield chance < 1 ? Key.of("effect.tame.chance", pct(chance)) : Key.of("effect.tame");
            }
            case "shape" -> {
                Object shape = entityName(com.jams.relicforge.core.compose.MobRules.full(e.str("entity", "minecraft:wolf")));
                List<String> words = com.jams.relicforge.core.compose.Conditions.words(e.params().get("ignored_by"));
                String secs = num(e.num("seconds", 60));
                if (words.isEmpty()) yield Key.of("effect.shape", shape, secs);
                List<String> ignored = com.jams.relicforge.core.compose.MobRules.ignoredBy(e);
                String first = ignored.get(0);
                Object who = first.startsWith("#") ? Key.of("word.entity_tag", new Literal(humane(first.substring(1)))) : entityName(first);
                yield ignored.size() == 1 ? Key.of("effect.shape.ignored", shape, secs, who)
                        : Key.of("effect.shape.ignored_many", shape, secs, who, String.valueOf(ignored.size() - 1));
            }
            // rf220: items.
            case "steal" -> {
                boolean pick = e.str("mode", "held").equals("pickpocket");
                double chance = Math.max(0, Math.min(1, e.num("chance", 1)));
                String k = pick ? "effect.steal.pickpocket" : "effect.steal.held";
                yield chance < 1 ? Key.of(k + ".chance", pct(chance)) : Key.of(k);
            }
            case "transmute" -> {
                String r = num(e.num("radius", 3));
                boolean hand = Boolean.TRUE.equals(e.params().get("hand"));
                String where = e.num("radius", 3) <= 0 ? ".hand" : hand ? ".and_hand" : "";
                if (Boolean.TRUE.equals(e.params().get("smelt"))) yield Key.of("effect.transmute.smelt" + where, r);
                java.util.Map<String, String> into = com.jams.relicforge.core.compose.ItemRules.into(e);
                if (into.isEmpty()) yield Key.of("effect.transmute.smelt" + where, r);
                java.util.Map.Entry<String, String> first = into.entrySet().iterator().next();
                Object from = first.getKey().startsWith("#") ? Key.of("word.item_tag", new Literal(humane(first.getKey().substring(1))))
                        : new ItemName(com.jams.relicforge.core.compose.ItemRules.full(first.getKey()));
                Object to = new ItemName(com.jams.relicforge.core.compose.ItemRules.full(first.getValue()));
                Key turns = into.size() == 1 ? Key.of("effect.transmute.into" + where, r, from, to)
                        : Key.of("effect.transmute.many" + where, r, from, to, String.valueOf(into.size() - 1));
                // rf259: turning things into other things has an allowance (smelting doesn't).
                yield Key.of("effect.transmute.budget", turns, String.valueOf(com.jams.relicforge.core.compose.ItemRules.TRANSMUTE_BUDGET),
                        secs(com.jams.relicforge.core.compose.ItemRules.TRANSMUTE_WINDOW_SECONDS * 20));
            }
            case "enchant" -> {
                String id = com.jams.relicforge.core.compose.ItemRules.full(e.str("enchantment", "minecraft:sharpness"));
                String[] parts = id.split(":", 2);
                Key name = new Key("enchantment." + parts[0] + "." + parts[1]);
                Literal level = new Literal(roman(Math.max(1, e.integer("level", 1))));
                String secs = secs(Primitives.seconds(e, 20, sus) * 20);
                yield Key.of(e.str("slot", "hand").equals("armor") ? "effect.enchant.armor" : "effect.enchant.hand", name, level, secs);
            }
            case "repair" -> {
                String slot = com.jams.relicforge.core.compose.ItemRules.SLOTS.contains(e.str("slot", "hand")) ? e.str("slot", "hand") : "hand";
                String share = pct(Math.max(0, Math.min(1, e.num("share", 0.1))));
                yield t.equals("allies") ? Key.of("effect.repair." + slot + ".allies", share, allies) : Key.of("effect.repair." + slot, share);
            }
            // rf259: a give tops you up (unless "top_up" is false), once in a while.
            case "give" -> Key.of(Boolean.FALSE.equals(e.params().get("top_up")) ? "effect.give" : "effect.give.top_up",
                    String.valueOf(Math.max(1, Math.min(com.jams.relicforge.core.compose.ItemRules.MAX_GIVE, e.integer("count", 1)))),
                    new ItemName(com.jams.relicforge.core.compose.ItemRules.full(e.str("item", "minecraft:stick"))),
                    secs(com.jams.relicforge.core.compose.ItemRules.GIVE_GAP_SECONDS * 20));
            case "weather" -> Key.of("effect.weather." + (com.jams.relicforge.core.compose.SkyRules.WEATHER.contains(e.str("to", ""))
                    ? e.str("to", "") : "clear"), num(e.num("seconds", 120)));
            case "time" -> {
                String to = e.str("to", "");
                boolean word = com.jams.relicforge.core.compose.SkyRules.TIMES.containsKey(to);
                Object when = word ? Key.of("time." + to) : Key.of(e.num("hours", 0) >= 0 ? "time.later" : "time.earlier",
                        num(Math.abs(e.num("hours", 0))));
                double hold = e.num("seconds", 0);
                yield hold > 0 ? Key.of("effect.time.hold", when, num(hold)) : Key.of("effect.time.shift", when);
            }
            case "resist" -> {
                double share = Math.max(-1, Math.min(1, e.num("share", 1)));
                Object what = either(com.jams.relicforge.core.compose.Conditions.words(e.params().get("damage")), PowerExplainer::damageWord);
                if (what == null) what = Key.of("damage.any");
                String dur = secs(Primitives.seconds(e, 10, sus) * 20);
                String kind = share >= 1 ? "immune" : share >= 0 ? "less" : "more";
                String size = pct(Math.abs(share));
                yield switch (t) {
                    case "self" -> kind.equals("immune") ? Key.of("effect.resist.immune.self", what, dur)
                            : Key.of("effect.resist." + kind + ".self", size, what, dur);
                    case "allies" -> kind.equals("immune") ? Key.of("effect.resist.immune.allies", allies, what, dur)
                            : Key.of("effect.resist." + kind + ".allies", allies, size, what, dur);
                    default -> kind.equals("immune") ? Key.of("effect.resist.immune", what, dur)
                            : Key.of("effect.resist." + kind, size, what, dur);
                };
            }
            case "guard" -> t.equals("allies")
                    ? Key.of("effect.guard.allies", allies, pct(e.num("share", 0.5)), secs(Primitives.seconds(e, 10, sus) * 20))
                    : Key.of("effect.guard", pct(e.num("share", 0.5)), secs(Primitives.seconds(e, 10, sus) * 20));
            case "link" -> Key.of(e.str("mode", "split").equals("echo") ? "effect.link.echo" : "effect.link.split",
                    pct(e.num("share", 0.4)), secs(Primitives.seconds(e, 10, sus) * 20));
            // Cornerstones 32-40 (ideas file 4).
            case "cinder" -> Key.of("effect.cinder", secs(e.num("seconds", 5) * 20), pct(e.num("share", 0.08)));
            case "encase" -> Key.of("effect.encase", secs(e.num("seconds", 1.5) * 20));
            case "intrude" -> Key.of("effect.intrude", secs(e.num("seconds", 5) * 20));
            case "call_to_arms" -> Key.of("effect.call_to_arms", num(e.num("radius", 10)));
            case "devour" -> Key.of("effect.devour", pct(e.num("below", 0.2)));
            case "anoint" -> Key.of("effect.anoint", secs(e.num("seconds", 60) * 20));
            case "starmark" -> Key.of("effect.starmark", secs(e.num("seconds", 10) * 20), pct(0.5));
            // The Bloom's (core.axis.BloomEntries).
            case "bloom" -> switch (e.str("move", "")) {
                case "spore", "bite" -> Key.of("effect.bloom." + e.str("move", ""));
                case "call" -> Key.of("effect.bloom.call", num(e.num("radius", 16)), secs(e.num("seconds", 6) * 20));
                case "puddle" -> Key.of("effect.bloom.puddle", num(e.num("radius", 2.5)), secs(e.num("seconds", 6) * 20));
                case "mend" -> Key.of("effect.bloom.mend", secs(e.num("seconds", 10) * 20));
                case "lockjaw" -> Key.of("effect.bloom.lockjaw", secs(e.num("seconds", 3) * 20), secs(e.num("boss_seconds", 1) * 20));
                case "knock" -> Key.of("effect.bloom.knock", num(e.num("radius", 32)), secs(e.num("seconds", 5) * 20));
                case "last_breath" -> Key.of("effect.bloom.last_breath", num(e.num("radius", 4)), secs(e.num("seconds", 8) * 20));
                case "vent" -> Key.of("effect.bloom.vent", num(e.num("radius", 3)), secs(e.num("seconds", 4) * 20));
                case "host_rising" -> Key.of("effect.bloom.host_rising", secs(e.num("seconds", 30) * 20));
                default -> Key.of("effect.unknown", new Literal(e.type()));
            };
            default -> Key.of("effect.unknown", new Literal(e.type()));
        };
    }

    /** A kind of damage a resist names: "fire damage", "slashing damage", "cactus damage", "one of the is fire damage". */
    private static Object damageWord(String w) {
        if (w.startsWith("#")) return Key.of("damage.tag", new Literal(humane(w.substring(1))));
        if (w.contains(":")) return Key.of("damage.id", new Literal(humane(w)));
        return Key.of("damage." + w);
    }

    /** A creature type by its own name ("Wolf"), from the game's lang. */
    private static Object entityName(String id) {
        String[] p = id.contains(":") ? id.split(":", 2) : new String[]{"minecraft", id};
        return new Key("entity." + p[0] + "." + p[1].replace('/', '.'));
    }

    /** What set_block lays: the relic's own masonry or crystal, or a block by its own name. */
    private static Object blockName(String id) {
        if (id.equals("element") || id.equals("crystal")) return Key.of("block_kind." + id);
        String[] p = id.contains(":") ? id.split(":", 2) : new String[]{"minecraft", id};
        return new Key("block." + p[0] + "." + p[1].replace('/', '.'));
    }

    private static Object replaceName(String w) {
        if (Primitives.REPLACE_WORDS.contains(w)) return Key.of("replace." + w);
        if (w.startsWith("#")) return Key.of("word.block_tag", new Literal(humane(w.substring(1))));
        return blockName(w);
    }

    /** Vanilla attributes by the game's own name ("Armor"); modded ones by their id, in words. */
    private static Object attributeName(String id) {
        String[] p = id.contains(":") ? id.split(":", 2) : new String[]{"minecraft", id};
        if (p[0].equals("minecraft")) return new Key("attribute.name." + p[1]);
        // rf261: the mod's own attributes and Forge's step height have names of their own.
        if (p[0].equals("relicforge") || id.equals("forge:step_height_addition")) return new Key("attribute.name." + p[0] + "." + p[1]);
        return new Literal(humane(p[1]).replace('.', ' '));
    }

    private static Key shapePhrase(EffectSpec e) {
        String shape = e.str("shape", "spot");
        double r = Math.min(com.jams.relicforge.core.compose.BlockShapes.MAX_RADIUS, Math.max(0.5, e.num("radius", 2)));
        int w = Math.max(1, Math.min(com.jams.relicforge.core.compose.BlockShapes.MAX_WIDTH, e.integer("width", 5)));
        int h = Math.max(1, Math.min(com.jams.relicforge.core.compose.BlockShapes.MAX_HEIGHT, e.integer("height", 3)));
        String across = String.valueOf((int) Math.round(r * 2 + 1));
        return switch (shape) {
            case "pillar" -> Key.of("shape.pillar", String.valueOf(h));
            case "wall" -> Key.of("shape.wall", String.valueOf(w), String.valueOf(h));
            case "floor" -> Key.of("shape.floor", across);
            case "ring" -> Key.of("shape.ring", across, String.valueOf(h));
            case "dome" -> Key.of("shape.dome", across);
            case "line" -> Key.of("shape.line", String.valueOf(w));
            default -> Key.of("shape.spot");
        };
    }

    static String roman(int n) {
        return switch (n) {
            case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    // --- afflictions -------------------------------------------------------------------------

    private static void afflictionLines(RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        if (!fx.stacking()) return;
        Literal name = new Literal(fx.stackName());
        out.add(Line.of(Section.AFFLICTION, "affliction.stacks", name, num(cp.damage() * fx.stackDpsFraction()),
                String.valueOf(fx.maxStacks()), secs(fx.stackDurationTicks())));
        if (cp.sustained()) out.add(Line.of(Section.AFFLICTION, "affliction.exposure", secs(fx.exposureTicksPerStack())));
        if (fx.hasPayoff()) payoffLines(g, cp, fx, out);
    }

    /**
     * The payoff, read from its rules. The four classic recipes keep their own sentences (the payoff's
     * signature action decides which); anything else a pack writes is described action by action.
     */
    private static void payoffLines(RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        Literal payoff = new Literal(fx.payoffName());
        String at = String.valueOf(fx.threshold());
        for (MotifRule r : fx.payoffRules()) {
            EffectSpec signature = null;
            for (EffectSpec a : r.actions()) {
                if (java.util.Set.of("cascade", "freeze", "burst", "amplify").contains(a.type())) {
                    signature = a;
                    break;
                }
            }
            if (signature != null) {
                switch (signature.type()) {
                    case "cascade" -> {
                        if (Math.abs(signature.num("base", 3) - 3) < 1e-9) {
                            out.add(Line.of(Section.AFFLICTION, "payoff.cascade", at, payoff, String.valueOf(fx.maxStacks())));
                        } else {
                            out.add(Line.of(Section.AFFLICTION, "rule", Key.of("when.stacks_reached", at), actionPhrase(signature, g, cp, fx)));
                        }
                    }
                    case "freeze" -> out.add(Line.of(Section.AFFLICTION, "payoff.prison", at, payoff,
                            secs(signature.num("seconds", 6) * 20), num(signature.num("thaw", 50))));
                    case "burst" -> out.add(Line.of(Section.AFFLICTION, "payoff.rupture", at, payoff,
                            num(cp.damage() * signature.num("share", 1.5)), num(signature.num("radius", 3))));
                    case "amplify" -> out.add(Line.of(Section.AFFLICTION, "payoff.sunder", at, payoff,
                            pct(signature.num("multiplier", 1.5) - 1), secs(signature.num("seconds", 8) * 20)));
                    default -> { }
                }
                continue;
            }
            Key when = Key.of("when.stacks_reached", at);
            for (EffectSpec a : r.actions()) out.add(Line.of(Section.AFFLICTION, "rule", when, actionPhrase(a, g, cp, fx)));
        }
    }

    // --- motifs ------------------------------------------------------------------------------

    /** rf386: what each of the minimap's motifs adds to the map (core.nav.MapMotif), with its numbers. */
    private static void mapMotifLines(RelicGenome g, List<Line> out) {
        for (com.jams.relicforge.core.nav.MapMotif m : com.jams.relicforge.core.nav.MapMotif.of(g.activeMotifs())) {
            switch (m) {
                case LODES -> out.add(Line.of(Section.MOTIF, "motif." + m.id, num(com.jams.relicforge.core.nav.Sense.ORE_REACH),
                        num(com.jams.relicforge.core.nav.Sense.ORE_DEPTH)));
                case CAGES -> out.add(Line.of(Section.MOTIF, "motif." + m.id, num(com.jams.relicforge.core.nav.MinimapRules.SPAWNER_RANGE)));
                case WARNING -> out.add(Line.of(Section.MOTIF, "motif." + m.id, num(com.jams.relicforge.core.nav.MinimapRules.BEHIND_REACH)));
                case CONTOURS -> out.add(Line.of(Section.MOTIF, "motif." + m.id, num(com.jams.relicforge.core.nav.MinimapRules.CONTOUR_STEP)));
                default -> out.add(Line.of(Section.MOTIF, "motif." + m.id));
            }
        }
    }

    private static void motifLines(RelicGenome g, CastProfile cp, EffectProfile fx, List<Line> out) {
        if (fx.secondary() == SecondaryKind.CONVERT) {
            out.add(Line.of(Section.MOTIF, "motif.secondary.convert", secs(EffectProfile.SECONDARY_WINDOW_TICKS),
                    pct(EffectProfile.HEALING_SHARE), num(DeliveryRules.ALLY_HEAL_RADIUS), secs(DeliveryRules.SECONDARY_COOLDOWN_TICKS)));
        } else if (fx.secondary() == SecondaryKind.DETONATE) {
            out.add(Line.of(Section.MOTIF, "motif.secondary.detonate", num(DeliveryRules.SECONDARY_RADIUS),
                    num(cp.damage() * 0.4), secs(DeliveryRules.SECONDARY_COOLDOWN_TICKS)));
        }
        if (fx.split()) out.add(Line.of(Section.MOTIF, "motif.split_cast"));
        if (fx.damageToHealing()) out.add(Line.of(Section.MOTIF, "motif.damage_to_healing", pct(EffectProfile.HEALING_SHARE),
                num(DeliveryRules.ALLY_HEAL_RADIUS)));
        if (fx.chainReaction()) out.add(Line.of(Section.MOTIF, "motif.chain_reaction", num(3.5)));
        if (fx.delayedDetonation()) out.add(Line.of(Section.MOTIF, "motif.delayed_detonation",
                secs(EffectProfile.DETONATION_DELAY_TICKS), num(cp.damage() * 0.6), num(2.5)));
        if (fx.residue()) out.add(Line.of(Section.MOTIF, "motif.lingering_residue", secs(fx.residueTicks()), "15"));
        if (fx.execute()) out.add(Line.of(Section.MOTIF, "motif.execute_threshold", pct(EffectProfile.EXECUTE_HEALTH_FRACTION)));
        if (fx.echo()) out.add(Line.of(Section.MOTIF, "motif.echo_recast", secs(EffectProfile.ECHO_DELAY_TICKS), pct(EffectProfile.ECHO_POWER)));
        if (fx.shatter()) out.add(Line.of(Section.MOTIF, "motif.on_shatter_trigger", num(Math.max(25, cp.damage() * 0.3)), num(3)));
        if (g.activeMotifs().contains("deep")) out.add(Line.of(Section.MOTIF, "motif.deep"));
        if (g.activeMotifs().contains("remote")) out.add(Line.of(Section.MOTIF, "motif.remote"));
        if (g.activeMotifs().contains("conduit")) out.add(Line.of(Section.MOTIF, "motif.conduit",
                pct(com.jams.relicforge.core.rank.RankRules.CONDUIT_POWER), secs(com.jams.relicforge.core.rank.RankRules.CONDUIT_STEP)));
        if (g.activeMotifs().contains(com.jams.relicforge.core.rank.ForgeHeart.ID)) out.add(Line.of(Section.MOTIF, "motif.forge_heart",
                String.valueOf(com.jams.relicforge.core.rank.ForgeHeart.CAP))); // rf126
        if (g.activeMotifs().contains("counterfeit")) out.add(Line.of(Section.MOTIF, "motif.counterfeit", pct(0.1))); // rf443
        if (g.activeMotifs().contains("inheritance")) out.add(Line.of(Section.MOTIF, "motif.inheritance")); // rf447
        if (g.activeMotifs().contains(com.jams.relicforge.core.grove.GroveSpec.SLOW_GROWING)) out.add(Line.of(Section.MOTIF, // rf512
                "motif.slow_growing", num(com.jams.relicforge.core.grove.GroveSpec.SLOW_GROW), num(com.jams.relicforge.core.grove.GroveSpec.SLOW_COOLDOWN)));
        if (g.activeMotifs().contains("double_or_nothing")) out.add(Line.of(Section.MOTIF, "motif.double_or_nothing", // rf453
                pct(g.activeModifiers().contains(com.jams.relicforge.core.rite.FortuneRite.LOADED_DICE) ? 0.6 : 0.5)));
        cornerstoneMotifLines(g, out);
        formMotifLines(g, out);
        shotMotifLines(g, out);
        ruleLines(g, cp, fx, out);
    }

    /** The motifs of cornerstones 32-40 (ideas file 4). */
    private static void cornerstoneMotifLines(RelicGenome g, List<Line> out) {
        List<String> motifs = g.activeMotifs();
        if (motifs.contains("last_flame")) out.add(Line.of(Section.MOTIF, "motif.last_flame",
                pct(com.jams.relicforge.core.phoenix.PhoenixRules.LAST_FLAME_LOW), pct(com.jams.relicforge.core.phoenix.PhoenixRules.LAST_FLAME_HOT - 1),
                pct(com.jams.relicforge.core.phoenix.PhoenixRules.LAST_FLAME_LOWER), pct(com.jams.relicforge.core.phoenix.PhoenixRules.LAST_FLAME_HOTTER - 1)));
        if (motifs.contains("crush")) out.add(Line.of(Section.MOTIF, "motif.crush"));
        if (motifs.contains("shared_pain")) out.add(Line.of(Section.MOTIF, "motif.shared_pain", pct(0.35)));
        if (motifs.contains("battle_standard")) out.add(Line.of(Section.MOTIF, "motif.battle_standard",
                pct(com.jams.relicforge.core.warband.WarbandSpec.STANDARD_BONUS)));
        if (motifs.contains("glut")) out.add(Line.of(Section.MOTIF, "motif.glut", pct(com.jams.relicforge.core.ravenous.RavenousSpec.GLUT_HIT),
                pct(com.jams.relicforge.core.ravenous.RavenousSpec.GLUT_SLOW)));
        if (motifs.contains("vigil")) out.add(Line.of(Section.MOTIF, "motif.vigil", pct(com.jams.relicforge.core.ritual.RitualSpec.VIGIL_BONUS)));
        if (motifs.contains("alignment")) out.add(Line.of(Section.MOTIF, "motif.alignment", pct(com.jams.relicforge.core.star.StarSpec.ALIGNED)));
    }

    /** The motifs only conjured forms roll. */
    private static void formMotifLines(RelicGenome g, List<Line> out) {
        List<String> motifs = g.activeMotifs();
        if (motifs.contains("momentum")) out.add(Line.of(Section.MOTIF, "motif.momentum", pct(ConjuredSpec.MOMENTUM_STEP),
                pct(ConjuredSpec.MOMENTUM_MAX), secs(ConjuredSpec.STREAK_WINDOW)));
        if (motifs.contains("riposte")) out.add(Line.of(Section.MOTIF, "motif.riposte"));
        if (motifs.contains("ricochet")) out.add(Line.of(Section.MOTIF, "motif.ricochet", num(ConjuredSpec.RICOCHET_HOP),
                pct(ConjuredSpec.RICOCHET_SHARE)));
        if (motifs.contains("volley")) out.add(Line.of(Section.MOTIF, "motif.volley", String.valueOf(ConjuredSpec.VOLLEY_ARROWS)));
        if (motifs.contains("aftershock")) out.add(Line.of(Section.MOTIF, "motif.aftershock", secs(ConjuredSpec.AFTERSHOCK_DELAY),
                num(ConjuredSpec.AFTERSHOCK_RADIUS), pct(ConjuredSpec.AFTERSHOCK_SHARE)));
        if (motifs.contains("tether")) {
            if (look(g).equals("snare")) out.add(Line.of(Section.MOTIF, "motif.tether.snare", num(2.5)));
            else out.add(Line.of(Section.MOTIF, "motif.tether", secs(ConjuredSpec.TETHER_TICKS)));
        }
        if (motifs.contains("resonance")) {
            if (look(g).equals("totem")) out.add(Line.of(Section.MOTIF, "motif.resonance.totem"));
            else out.add(Line.of(Section.MOTIF, "motif.resonance", secs(ConjuredSpec.RESONANCE_INTERVAL), pct(ConjuredSpec.RESONANCE_SHARE)));
        }
        if (motifs.contains("last_rites")) out.add(Line.of(Section.MOTIF, "motif.last_rites", num(ConjuredSpec.LAST_RITES_RADIUS)));
        if (motifs.contains("tripwire")) out.add(Line.of(Section.MOTIF, "motif.tripwire", num(ConjuredSpec.TRIPWIRE_RADIUS)));
    }

    // --- modifiers ---------------------------------------------------------------------------

    private static final List<String> EXPLAINED_MODIFIERS = List.of("nimble_fingers", "armor_piercing", "enemies_only", "permanent_terrain",
            "touch_stat_check", "costly_amplify", "reduced_cost", "extended_range", "extended_duration", "extra_target",
            "homing", "widened", "quick_cast", "lifesteal", "shared_conjuring", "stockpiled", "honed",
            // rf253: the shot, tweak and rule modifiers get a flavour line too; their numbers follow in the shot, tweak and rule lines.
            "piercing", "rebounding", "splintering", "overcharged", "featherweight", "broadened", "smouldering", "thrifty", "staggering",
            // rf261: the player-side pass's modifiers.
            "barrage", "far_reaching", "lingering_hex", "hair_trigger", "frugal_boon", "chain_reacting", "frostbitten", "vampiric_echo",
            "stacking_hex", "overflow", "soul_harvest", "rattling", "bloodletting", "rallying_howl", "second_wind",
            "faithful",   // cornerstone 16: the Patron
            "perfect_pitch",   // the Sonance cornerstone
            "fine_nib", "lucid", "iron_seal", "field_strength", "wide_lens", "many_marks",   // cornerstones 24-30
            // cornerstones 32-40 (ideas file 4)
            "slow_ash", "true_edge", "wide_web", "drillmaster", "picky_eater", "quick_rite", "cloudless",
            "strong_link", "long_thread", "fine_clay", "steady_heart");   // cornerstones 42, 43, 45, 49

    private static void modifierLines(RelicGenome g, List<Line> out) {
        List<String> seen = new ArrayList<>();
        for (String m : g.activeModifiers()) {
            if (seen.contains(m) || !EXPLAINED_MODIFIERS.contains(m)) continue;
            seen.add(m);
            out.add(Line.of(Section.MODIFIER, "modifier." + m));
        }
    }

    // --- formatting --------------------------------------------------------------------------

    static String num(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, "%.1f", v);
    }

    static String secs(double ticks) {
        return num(ticks / 20.0);
    }

    /** "+38%" or "-21%". */
    static String signedPct(double fraction) {
        long p = Math.round(fraction * 100);
        return (p >= 0 ? "+" : "") + p + "%";
    }

    static String pct(double fraction) {
        return String.valueOf(Math.round(fraction * 100));
    }

    /** Resource names, for callers that need them. */
    public static String resourceKey(ResourceKind kind) {
        return "resource.relicforge." + kind.name().toLowerCase(Locale.ROOT);
    }

    /** True when a payoff spends its stacks (its rules consume them). */
    public static boolean consumes(EffectProfile fx) {
        for (MotifRule r : fx.payoffRules()) for (EffectSpec a : r.actions()) if (a.type().equals("consume_stacks")) return true;
        return false;
    }
}
