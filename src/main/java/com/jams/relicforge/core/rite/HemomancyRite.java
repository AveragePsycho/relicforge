package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.hemo.BloodForm;
import com.jams.relicforge.core.hemo.HemoSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Hemomancy (rf444): you spend blood instead of Mana. Blood spilled near you stays on the ground as pools for a
 * minute, and a cast draws from a pool before anything else; the relic keeps a reservoir of what it has drunk (kills,
 * pools you stand in, the {@code exsanguinate} payload), by blood type, and spends that before your own health.
 *
 * <p>Two shapes. Bound to the {@code bloodshaping} delivery (trigger cast) it is the whole cast: your blood becomes a
 * weapon picked on the panel page (Lash and Lance from Rare; Shards and Ward and a sneak-cast blood grip from Fabled),
 * and the blood you spend gives it a rider ({@link com.jams.relicforge.core.hemo.BloodType}). Rolled by affinity on any
 * other relic (trigger kill) it only pays that relic's casts in blood and drinks what it kills.
 *
 * <p>Mythic changes the rules: every other relic in your core may pay the Mana it lacks in blood (sovereign), and a
 * full reservoir can raise a Blood Moon. Standing alone it holds half again as much, costs a quarter less and grips
 * longer. Numbers in {@link HemoSpec}; the world half is {@code hemo.Hemomancy}.
 */
public final class HemomancyRite implements RiteKind {
    public static final String ID = "hemomancy";
    /** Bloodletting's actions (core.cast.CastBindings): a form, and from Fabled a grip on what you look at. */
    public static final String FORM = "blood_form", GRIP = "blood_grip";
    public static final int GRIP_PRIORITY = 6;

    static final int[] CAPACITY = {6, 8, 10, 15, 20};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It pays for casts, so it needs something to cast. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("blood")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(CAPACITY.length - 1, ctx.tier()));
        boolean forms = ctx.castsAs(ID), alone = ctx.standsAlone();
        double capacity = CAPACITY[t] * (alone ? 1.5 : 1);
        double ratio = (0.5 + rng.fork("ratio").nextDouble(-0.05, 0.05)) * (alone ? 0.75 : 1);
        double drink = Math.min(0.45, 0.19 + 0.03 * t + rng.fork("drink").nextDouble(0, 0.04));
        double power = 1 + 0.08 * Math.max(0, t - 2) + (alone ? 0.15 : 0);
        double grip = forms && t >= 3 ? 2 + 0.5 * (t - 3) + (alone ? 1 : 0) : 0;
        double moon = t >= 4 ? 20 + rng.fork("moon").nextInt(0, 8) + (alone ? 6 : 0) : 0;
        double clot = ctx.has("clotting") ? 0.6 : 0;
        return Rite.of(ID, forms ? Rite.CAST : Rite.KILL, "forms", forms, "tier", t, "capacity", round(capacity), "ratio", round(ratio),
                "drink", round(drink), "power", round(power), "grip", round(grip), "moon", moon, "sovereign", t >= 4, "clot", clot);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        HemoSpec s = HemoSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        if (s.forms()) {
            out.add(SignatureText.Line.rite(ID + ".cast", BloodForm.unlocked(rite.integer("tier", 2)).size()));
        }
        out.add(SignatureText.Line.rite(ID + ".pays", num(s.ratio() * 10), num(HemoSpec.POOL_REACH)));
        out.add(SignatureText.Line.rite(ID + ".pools", HemoSpec.POOL_TICKS / 20));
        out.add(SignatureText.Line.rite(ID + ".reservoir", num(s.capacity()), SignatureText.percent(s.drink())));
        if (s.forms()) out.add(SignatureText.Line.rite(ID + ".types"));
        if (s.grip() > 0) out.add(SignatureText.Line.rite(ID + ".grip", num(s.grip())));
        if (s.clot() > 0) out.add(SignatureText.Line.rite(ID + ".clot", SignatureText.percent(s.clot()), HemoSpec.CLOT_SECONDS));
        if (s.sovereign()) out.add(SignatureText.Line.rite(ID + ".sovereign"));
        if (s.moon() > 0) out.add(SignatureText.Line.rite(ID + ".moon", num(s.moon()), HemoSpec.MOON_REST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "blood", List.of("Crimson", "Sanguine", "Veinbound"),
            "necrotic", List.of("Clotted", "Black", "Grave"),
            "fire", List.of("Boiling", "Scalding", "Searing"),
            "ice", List.of("Frozen", "Rimed", "Still"),
            "void", List.of("Hollow", "Bled-Out", "Drained"));

    private static final List<String> NOUN = List.of("Tithe", "Covenant", "Vein", "Chalice", "Wellspring", "Communion");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Crimson", "Red", "Bleeding"))) + " " + rng.pick(NOUN);
    }

    private static String num(double v) {
        return com.jams.relicforge.core.ui.panel.Txt.number(Math.round(v * 10) / 10.0);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
