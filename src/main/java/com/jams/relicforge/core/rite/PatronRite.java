package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.patron.PatronKind;
import com.jams.relicforge.core.patron.PatronSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * The Patron (cornerstone idea 16): something is bound to the relic and lends power for favour. Each relic's patron
 * is rolled from its elements (a drowned god, a starved saint, the Archivist's own echo...) with its own name, likes
 * and gifts ({@link PatronKind}). It is fed by kills of the kinds it likes and by offerings from your hands, and from
 * Fabled it asks for deeds; each one done grants one of its gifts for good. Mythic patrons can be called onto the
 * field for a moment. The pact itself is saved on the relic's stack (core.patron.Pact).
 *
 * <p>Triggers: cast (the {@code beseech} delivery: a boon for favour; sneak-cast petitions it for a deed, or at
 * Mythic calls it), kill (a relic kill may draw a boon by chance) or fatal (a pure passive's patron saves you from a
 * killing blow for favour).
 *
 * <p>Parameters: patron, name, boon_cost, boon_seconds, boon_boost, gain, decay, gifts, requests, call_cost,
 * call_seconds, chance, save_cost, cooldown. Standing alone, it asks less for a boon, which lasts longer, it's
 * given more for everything, and it grants one more gift.
 */
public final class PatronRite implements RiteKind {
    public static final String ID = "patron";
    /** The modifier that slows its fading and sweetens what it's given. */
    public static final String FAITHFUL = "faithful";

    static final double[] BOON_COST = {30, 30, 25, 20, 15};
    static final int[] BOON_SECONDS = {10, 10, 12, 15, 18};
    static final int[] GIFTS = {0, 0, 0, 2, 4};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    @Override
    public boolean fits(RiteContext ctx) {
        return true;
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("radiance")) w += 3;
        if (ctx.hasElement("psychic")) w += 2;
        if (ctx.hasElement("shadow")) w += 2;
        if (ctx.hasElement("blood")) w += 1;
        if (ctx.hasElement("water")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone();
        boolean faithful = ctx.has(FAITHFUL);
        String trigger = ctx.castsAs(ID) ? Rite.CAST : ctx.hasDelivery() ? Rite.KILL : Rite.FATAL;
        PatronKind patron = patron(ctx, rng.fork("patron"));
        String name = PatronNames.of(rng.fork("name"));
        double cost = BOON_COST[t] * (alone ? 0.8 : 1);
        int seconds = (int) Math.round(BOON_SECONDS[t] * (alone ? 1.5 : 1));
        int boost = ctx.rarity() == Rarity.MYTHIC ? 1 : 0;
        double gain = (alone ? 1.25 : 1) + (faithful ? 0.25 : 0);
        double decay = faithful ? 6 : 12;
        int gifts = GIFTS[t] == 0 ? 0 : Math.min(patron.gifts().size(), GIFTS[t] + (alone ? 1 : 0));
        boolean requests = ctx.rarity().atLeast(Rarity.FABLED);
        boolean call = ctx.rarity() == Rarity.MYTHIC;
        double chance = Math.min(0.5, 0.2 + 0.05 * t + (alone ? 0.1 : 0));
        return Rite.of(ID, trigger, "patron", patron.id(), "name", name, "boon_cost", round(cost), "boon_seconds", seconds,
                "boon_boost", boost, "gain", round(gain), "decay", decay, "gifts", gifts, "requests", requests,
                "call_cost", call ? 70.0 : 0.0, "call_seconds", call ? (alone ? 20 : 15) : 0, "chance", round(chance),
                "save_cost", round(cost * 2), "cooldown", trigger.equals(Rite.FATAL) ? 300 : trigger.equals(Rite.KILL) ? 20 : 0);
    }

    /** Which patron a relic draws: weighted by how its elements lean, and any of them when none do. */
    static PatronKind patron(RiteContext ctx, SeededRandom rng) {
        List<PatronKind> drawn = new ArrayList<>();
        for (PatronKind k : PatronKind.ALL) if (k.pull(ctx.elements()) > 0) drawn.add(k);
        if (drawn.isEmpty()) return rng.pick(PatronKind.ALL);
        return rng.pickWeighted(drawn, k -> k.pull(ctx.elements()));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        PatronSpec s = PatronSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".bound", s.fullName()));
        switch (rite.trigger()) {
            case Rite.CAST -> out.add(SignatureText.Line.rite(ID + ".cast", num(s.boonCost()), s.boonSeconds()));
            case Rite.FATAL -> out.add(SignatureText.Line.rite(ID + ".fatal", num(s.saveCost()), rite.integer("cooldown", 300)));
            default -> out.add(SignatureText.Line.rite(ID + ".kill", SignatureText.percent(s.chance()), num(s.boonCost()), s.boonSeconds()));
        }
        out.add(SignatureText.Line.rite(ID + ".favour", num(s.decay())));
        if (s.gain() > 1.001) out.add(SignatureText.Line.rite(ID + ".gain", SignatureText.percent(s.gain() - 1)));
        if (s.requests()) out.add(SignatureText.Line.rite(ID + ".requests", s.gifts()));
        if (s.callable()) out.add(SignatureText.Line.rite(ID + ".call", num(s.callCost()), s.callSeconds()));
        return out;
    }

    /** What a press does: cast beseeches a boon; sneak-cast calls the patron when it can come, else petitions it. */
    public static final String BOON = "boon", CALL = "call", PETITION = "petition";

    /**
     * A beseech relic's actions now (core.cast.CastBindings).
     *
     * @param canCall  Mythic, with the favour to call it, and it isn't out already
     * @param requests it asks for deeds (Fabled and up)
     */
    public static List<com.jams.relicforge.core.cast.CastBindings.Action> actions(boolean canCall, boolean requests) {
        var cast = com.jams.relicforge.core.cast.CastBindings.Input.CAST;
        var sneak = com.jams.relicforge.core.cast.CastBindings.Input.SNEAK_CAST;
        List<com.jams.relicforge.core.cast.CastBindings.Action> out = new ArrayList<>();
        out.add(com.jams.relicforge.core.cast.CastBindings.Action.of(BOON, 3, cast));
        if (canCall) out.add(com.jams.relicforge.core.cast.CastBindings.Action.of(CALL, 4, sneak));
        else if (requests) out.add(com.jams.relicforge.core.cast.CastBindings.Action.of(PETITION, 3, sneak));
        return out;
    }

    private static final List<String> PACT = List.of("Pact", "Covenant", "Oath", "Tithe", "Bargain", "Vigil");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(PACT) + " of " + PatronKind.of(rite.str("patron", "")).title();
    }

    private static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10.0);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    /** Patrons' own names, grown from syllables so every relic's is its own. */
    static final class PatronNames {
        private static final List<String> HEAD = List.of("Ul", "Ves", "Mor", "Ash", "Ith", "Cael", "Oth", "Sar", "Neh", "Bel",
                "Var", "Quel", "Hes", "Yr", "Dra", "Tam");
        private static final List<String> MID = List.of("ma", "ka", "o", "re", "tha", "li", "u", "an", "ze", "ro", "");
        private static final List<String> TAIL = List.of("rrow", "th", "goth", "nis", "mael", "vex", "dur", "ane", "oc", "is", "ul", "esh");

        static String of(SeededRandom rng) {
            return rng.pick(HEAD) + rng.pick(MID) + rng.pick(TAIL);
        }
    }
}
