package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.puppet.PuppetSpec;
import com.jams.relicforge.core.puppet.Rigs;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Puppetry, a cornerstone rite (cornerstone idea 7): marionettes built from what you kill, worked on strings, up to
 * one per finger. Where necromancy raises the dead for a while and lets them fight on their own, a puppeteer
 * <b>builds</b> each puppet once on the relic's workbench (core.puppet.Troupe), spending the frames its kills left,
 * fits it with a rig (blades, a launcher, a poison tank, a shield, a grapnel), names it, and keeps it: a puppet
 * never crumbles. It breaks, and is mended with string. It does nothing on its own either: it strikes what you
 * point at, what hits you and what you hit, holds a spot you send it to, and the strings drag it back if you walk
 * off.
 *
 * <p>Triggers: cast (the {@code pull_strings} delivery, or any relic bound by the {@code string} payload: press to
 * unfurl the troupe, then to send it at what you aim at; sneak-cast pulls it back to guard you, and again folds it
 * into the relic) or hit (an affinity relic with another delivery: its hits unfurl the troupe and send it at what
 * they hit).
 *
 * <p>Parameters: fingers (puppets kept), power (share of the frame's health and attack), range (string length),
 * workshop (frames kept), parts (grafts per puppet), rank (rarity ordinal: which rigs), boss (Mythic: a puppet of
 * a fallen boss), hidden_blade (the motif: every puppet hides a second blade).
 */
public final class PuppetryRite implements RiteKind {
    public static final String ID = "puppetry";

    /** Cast actions (CastBindings): unfurl the troupe, send it at what you aim at, pull it back. */
    public static final String UNFURL = "puppetry.unfurl", STRIKE = "puppetry.strike", RECALL = "puppetry.recall";

    /** Puppets kept by rarity (one per finger: two hands' worth at Mythic). */
    static final int[] FINGERS = {0, 0, 2, 5, 10};
    static final int[] WORKSHOP = {0, 0, 4, 6, 10};
    static final int[] PARTS = {0, 0, 1, 2, 3};
    static final int[] RANGE = {0, 0, 12, 16, 20};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs a cast to steer, or hits to steer by. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("psychic")) w += 3;
        if (ctx.hasElement("force")) w += 1;
        if (ctx.hasElement("spatial")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.min(ctx.tier(), FINGERS.length - 1);
        boolean alone = ctx.standsAlone();
        String trigger = ctx.castsAs(ID) ? Rite.CAST : Rite.HIT;
        int fingers = Math.min(PuppetSpec.MAX_FINGERS, FINGERS[t] + (ctx.has("nimble_fingers") ? 1 : 0) + (alone ? 1 : 0));
        double power = Math.min(PuppetSpec.MAX_POWER, 0.35 + 0.1 * (t - 1) + (alone ? 0.1 : 0) + rng.fork("power").nextDouble(-0.04, 0.04));
        double range = RANGE[t] * (ctx.has("nimble_fingers") ? 1.25 : 1);
        int workshop = WORKSHOP[t] + (trigger.equals(Rite.CAST) ? 2 : 0);
        int parts = PARTS[t] + (alone ? 1 : 0);
        boolean boss = ctx.rarity().atLeast(Rarity.MYTHIC);
        // A hit rite steers by the relic's own blows, every one of them.
        return Rite.of(ID, trigger, "fingers", fingers, "power", round(power), "range", round(range), "workshop", workshop,
                "parts", parts, "rank", ctx.tier(), "boss", boss, "hidden_blade", ctx.has("hidden_blade"),
                "chance", 1.0);
    }

    /**
     * What a cast could do right now (CastBindings): with nothing out, cast unfurls the troupe; with it out, cast
     * sends it at what you aim at and sneak-cast pulls it back (and, when it's already at your side, folds it away).
     */
    public static List<Action> actions(boolean out, boolean any) {
        if (!out) return any ? List.of(Action.of(UNFURL, 4, Input.CAST, Input.SNEAK_CAST)) : List.of();
        return List.of(Action.of(STRIKE, 4, Input.CAST), Action.of(RECALL, 4, Input.SNEAK_CAST));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        PuppetSpec s = PuppetSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + (rite.trigger().equals(Rite.CAST) ? ".cast" : ".hit"), s.fingers()));
        out.add(SignatureText.Line.rite(ID + ".body", SignatureText.percent(s.power()), (int) Math.round(s.range())));
        out.add(SignatureText.Line.rite(ID + ".workshop", s.workshop(), s.parts()));
        out.add(SignatureText.Line.rite(ID + ".rigs", String.join(", ", Rigs.namesFor(s.rank()))));
        out.add(SignatureText.Line.rite(ID + ".mend"));
        if (s.boss()) out.add(SignatureText.Line.rite(ID + ".boss"));
        if (s.hiddenBlade()) out.add(SignatureText.Line.rite(ID + ".hidden_blade", SignatureText.percent(Rigs.HIDDEN_BLADE)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Dreaming", "Whispering", "Mesmer"),
            "force", List.of("Taut", "Tugging", "Strung"),
            "spatial", List.of("Folded", "Wandering", "Distant"),
            "necrotic", List.of("Hollow", "Stitched", "Gravewood"),
            "blood", List.of("Crimson", "Sinew", "Red-Strung"),
            "void", List.of("Silent", "Lightless", "Faceless"));

    private static final List<String> NOUN = List.of("Troupe", "Marionettes", "Strings", "Theatre", "Playhouse", "Company");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Painted", "Gilded", "Wooden"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
