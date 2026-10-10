package com.jams.relicforge.core.signature;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.role.Roles;

import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.RiteKind;
import com.jams.relicforge.core.rite.Rites;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Composes a relic's {@link Signature} from its seed, rarity, roles and elements. Pure and
 * deterministic: the same relic always gets the same signature, on client and server, and it doesn't
 * depend on datapacks, so a reloaded pool never changes one.
 *
 * <p>Depth grows with rarity: Common has one stack effect; Uncommon adds a consume rule; Rare unlocks
 * scalings other than steady; Fabled has two stack effects; Mythic adds a twist. Since rf58 a signature
 * may also carry a {@link Rite}, a complex effect (a pocket realm, necromancy...), which takes a share of
 * the budget ({@link RiteKind#cost}) and usually names the whole signature. Since rf63 a rite may also
 * stand alone ({@link Rites#rollForSignature}): the signature is then the rite and nothing else, with
 * the whole budget going to the rite. Since rf119 a relic without a rite may roll a {@link Tenet} instead
 * of stacks (a brand, vow, bond, legacy, imprint or aura, {@link Tenets#pickKind}), and a relic that already builds
 * stacks of its own (the stacking payload or the payoff motif) never rolls stacks here.
 */
public final class SignatureGenerator {
    private SignatureGenerator() {}

    /** Bump when generation changes; saved signatures keep the version that made them. */
    public static final int VERSION = 5; // 4 (rf71): more facets, consume rules and triggers; 5 (rf119): tenets, sleeping Commons

    /** Chance a relic with a delivery rolls a blessing instead of an affliction (passive hybrids: half). */
    public static final double CAST_BLESSING_CHANCE = 0.3;

    public static Signature generate(long seed, Rarity rarity, List<String> roles, List<String> elements, boolean hasDelivery) {
        return generate(seed, rarity, roles, elements, hasDelivery ? "?" : "", List.of());
    }

    /**
     * @param delivery   the relic's delivery id ("" for none): a rite delivery (fold, raise_dead) makes its rite certain
     * @param components every axis entry id on the relic: entries tagged {@code rite:<kind>} bind that rite (rf58)
     */
    public static Signature generate(long seed, Rarity rarity, List<String> roles, List<String> elements, String delivery,
                                     Collection<String> components) {
        boolean hasDelivery = !delivery.isEmpty();
        SeededRandom root = new SeededRandom(Seeds.combine(seed, Seeds.ofString("signature")));
        // A datapack element signs like the built-in element it is like (rf206).
        String element = elements.isEmpty() ? "" : ElementBook.base(elements.get(0));
        ToIntFunction<String> weight = part -> SignatureParts.favours(element, part) ? SignatureParts.FAVOUR_MULTIPLIER : 1;
        int tier = rarity.ordinal();

        Signature.Side side;
        if (!hasDelivery) side = Signature.Side.BLESSING;
        else if (roles.contains(Roles.PASSIVE)) side = root.fork("side").chance(0.5) ? Signature.Side.BLESSING : Signature.Side.AFFLICTION;
        else side = root.fork("side").chance(CAST_BLESSING_CHANCE) ? Signature.Side.BLESSING : Signature.Side.AFFLICTION;
        boolean aff = side == Signature.Side.AFFLICTION;

        String trigger = root.fork("trigger").pickWeighted(aff ? SignatureParts.AFFLICTION_TRIGGERS : SignatureParts.BLESSING_TRIGGERS, weight);

        int facetCount = rarity.atLeast(Rarity.FABLED) ? 2 : 1;
        List<String> kinds = new ArrayList<>(aff ? SignatureParts.AFFLICTION_FACETS : SignatureParts.BLESSING_FACETS);
        List<String> chosen = new ArrayList<>();
        SeededRandom facetRng = root.fork("facets");
        for (int i = 0; i < facetCount; i++) {
            String k = facetRng.pickWeighted(kinds, weight);
            chosen.add(k);
            kinds.remove(k);
        }

        String consume = rarity.atLeast(Rarity.UNCOMMON)
                ? root.fork("consume").pickWeighted(aff ? SignatureParts.AFFLICTION_CONSUMES : SignatureParts.BLESSING_CONSUMES, weight)
                : "";

        String scaling = !rarity.atLeast(Rarity.RARE) ? SignatureParts.STEADY
                : root.fork("scaling").pickWeighted(SignatureParts.SCALINGS, s -> switch (s) {
                    case SignatureParts.STEADY -> 3;
                    case SignatureParts.DORMANT -> 1;
                    default -> 2;
                });
        String decay = root.fork("decay").chance(0.35) ? SignatureParts.DRIP : SignatureParts.FADE;
        int maxStacks = root.fork("stacks").nextInt(SignatureParts.MIN_STACKS[tier], SignatureParts.MAX_STACKS[tier]);
        int duration = aff ? root.fork("duration").nextInt(120, 200) : root.fork("duration").nextInt(240, 400);
        if (decay.equals(SignatureParts.DRIP)) duration = (int) Math.round(duration * 0.6);
        String twist = rarity == Rarity.MYTHIC ? root.fork("twist").pick(SignatureParts.TWISTS) : "";

        // A complex effect at its heart (rf58): its own stream, so a relic without one rolls exactly as before.
        RiteContext riteCtx = Rites.context(seed, rarity, roles, elements, side, delivery, components);
        Rites.Rolled rolled = Rites.rollForSignature(riteCtx, root.fork("rite"), SignatureParts.BUDGET[tier]);
        Rite rite = rolled.rite();
        // One stack system per relic (rf119): a relic that already builds stacks never rolls them here.
        boolean stackSystem = components.stream().anyMatch(Tenets.STACK_SYSTEMS::contains);
        if (rolled.alone() || (!rite.none() && stackSystem)) return alone(side, element, rite, riteCtx, root);
        if (rite.none()) {
            String kind = Tenets.pickKind(root.fork("kind"), element, roles, delivery, stackSystem);
            if (!kind.equals(Tenets.STACKED)) {
                SeededRandom t = root.fork("tenet");
                Tenet tenet = Tenets.compose(kind, t, rarity, roles, element, hasDelivery);
                return Signature.of(VERSION, Tenets.name(tenet, element, t.fork("name")), element, tenet);
            }
        }

        // The budget, shared between facets, consume rule, twist and rite.
        double budget = SignatureParts.BUDGET[tier] * SignatureParts.TRIGGER_RATE.getOrDefault(trigger, 1.0);
        if (!twist.isEmpty()) budget *= 1 - SignatureParts.TWIST_COST;
        budget *= 1 - riteCost(rite);
        double consumeBudget = consume.isEmpty() ? 0 : budget * SignatureParts.CONSUME_SHARE;
        double facetBudget = (budget - consumeBudget) * (facetCount == 2 ? SignatureParts.PAIR_SHARE : 1);
        double weightOfScaling = SignatureParts.scalingWeight(scaling, maxStacks);

        List<Signature.Facet> facets = new ArrayList<>();
        for (String k : chosen) {
            double v = SignatureParts.FACET_REFERENCE.get(k) * facetBudget / weightOfScaling;
            facets.add(new Signature.Facet(k, round(Math.min(SignatureParts.FACET_CAP.get(k), v))));
        }
        double consumePower = consume.isEmpty() ? 0
                : round(Math.min(SignatureParts.CONSUME_CAP.get(consume), SignatureParts.CONSUME_REFERENCE.get(consume) * consumeBudget));

        String name = SignatureNames.name(side, element, facets, consume, root.fork("name"));
        if (!rite.none()) {
            String riteName = Rites.get(rite.kind()).map(k -> k.name(rite, riteCtx, root.fork("rite-name"))).orElse(null);
            if (riteName != null && !riteName.isBlank()) name = Character.toUpperCase(riteName.charAt(0)) + riteName.substring(1);
        }
        return new Signature(VERSION, name, side, element, trigger, facets, consume, consumePower, scaling, decay, maxStacks,
                duration, twist, rite);
    }

    /** A signature that is its rite and nothing else (rf63): no stacks, named for the rite. */
    private static Signature alone(Signature.Side side, String element, Rite rite, RiteContext ctx, SeededRandom root) {
        String name = Rites.get(rite.kind()).map(k -> k.name(rite, ctx, root.fork("rite-name"))).orElse(null);
        if (name == null || name.isBlank()) name = SignatureNames.riteName(element, root.fork("name"));
        name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        return new Signature(VERSION, name, side, element, "", List.of(), "", 0, SignatureParts.STEADY, SignatureParts.FADE, 1, 20,
                "", rite);
    }

    /** The share of the budget a rite takes (0 for none, or a kind no longer registered). */
    public static double riteCost(Rite rite) {
        return rite.none() ? 0 : Rites.get(rite.kind()).map(RiteKind::cost).orElse(0.0);
    }

    private static double round(double v) {
        return Math.floor(v * 100000) / 100000.0; // down, so rounding never lifts a value over its budget
    }

    /**
     * How much of its budget a signature spends, as a share: 1 when nothing hit a cap, less when caps
     * trimmed it. Facets count at their scaling-weighted value, so scalings compare fairly.
     */
    public static double budgetUsed(Signature s, Rarity rarity) {
        if (s.riteOnly() || s.hasTenet()) return 1; // a lone rite or a tenet has the whole budget
        double budget = SignatureParts.BUDGET[rarity.ordinal()] * SignatureParts.TRIGGER_RATE.getOrDefault(s.trigger(), 1.0);
        if (!s.twist().isEmpty()) budget *= 1 - SignatureParts.TWIST_COST;
        budget *= 1 - riteCost(s.rite());
        double used = 0;
        double w = SignatureParts.scalingWeight(s.scaling(), s.maxStacks());
        double facets = 0;
        for (Signature.Facet f : s.facets()) facets += f.atFull() * w / SignatureParts.FACET_REFERENCE.get(f.kind());
        used += s.facets().size() == 2 ? facets / (2 * SignatureParts.PAIR_SHARE) : facets;
        if (s.hasConsume()) used += s.consumePower() / SignatureParts.CONSUME_REFERENCE.get(s.consume());
        return used / budget;
    }
}
