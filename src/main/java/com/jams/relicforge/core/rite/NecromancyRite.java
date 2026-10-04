package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.summon.ThrallSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Raises the dead as Facsimile thralls: bodies that imitate what died (or, for a Facsimile, its own
 * body), fighting for the relic's owner for a while. What died leaves its remains in the relic's
 * ossuary, and from Rare up a thrall can be customized by grafting parts from other remains onto it
 * ({@code core.summon.Grafting}). Numbers are in {@link ThrallSpec}.
 *
 * <p>Triggers: cast (the raise_dead delivery: raise from the ossuary or fresh corpses where you
 * aim), kill (some of what the relic kills rises) or marked (afflictions: what dies carrying full
 * stacks rises).
 *
 * <p>Parameters: thralls (at once), power (share of the original's health and attack), seconds
 * (how long one stays), chance (kill trigger), ossuary (remains kept), grafts (parts a thrall can
 * take from other remains), perk ("" or tithe, kin, frenzy) and its strength perk_power. Standing
 * alone (rf62) it raises one more thrall, a little stronger and for longer.
 */
public final class NecromancyRite implements RiteKind {
    public static final String ID = "necromancy";

    static final int[] THRALLS = {1, 1, 2, 3, 4};
    static final int[] OSSUARY = {0, 2, 3, 5, 8};
    static final int[] GRAFTS = {0, 0, 1, 2, 3};
    public static final List<String> PERKS = List.of("tithe", "kin", "frenzy");
    static final Map<String, Double> PERK_POWER = Map.of("tithe", 0.08, "kin", 1.0, "frenzy", 0.3);

    @Override
    public String id() {
        return ID;
    }

    /** It needs something that kills or a cast that raises: a pure passive can't. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("necrotic")) w += 4;
        if (ctx.hasElement("blood")) w += 1;
        if (ctx.hasElement("void")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        String trigger = ctx.castsAs(ID) ? Rite.CAST
                : ctx.marks() && rng.fork("trigger").chance(0.4) ? Rite.MARKED : Rite.KILL;
        boolean alone = ctx.standsAlone();
        int thralls = THRALLS[t] + (ctx.has("mass_grave") ? 1 : 0) + (alone ? 1 : 0);
        double power = Math.min(ThrallSpec.MAX_POWER, 0.35 + 0.1 * t + (alone ? 0.1 : 0) + rng.fork("power").nextDouble(-0.05, 0.05));
        int seconds = 30 + 15 * t + (alone ? 15 : 0) + rng.fork("seconds").nextInt(0, 10);
        double chance = trigger.equals(Rite.KILL) ? Math.min(0.6, 0.25 + 0.07 * t) : 1.0;
        int ossuary = OSSUARY[t] + (trigger.equals(Rite.CAST) ? 2 : 0);
        int grafts = GRAFTS[t];
        String perk = ctx.rarity().atLeast(Rarity.FABLED) ? rng.fork("perk").pick(PERKS) : "";
        // A cast raises on demand, so each thrall is a little weaker than one that rises by chance.
        if (trigger.equals(Rite.CAST)) power *= 0.9;
        return Rite.of(ID, trigger, "thralls", thralls, "power", round(power), "seconds", seconds, "chance", round(chance),
                "ossuary", ossuary, "grafts", grafts, "perk", perk, "perk_power", perk.isEmpty() ? 0.0 : PERK_POWER.get(perk));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        ThrallSpec s = ThrallSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        switch (rite.trigger()) {
            case Rite.CAST -> out.add(SignatureText.Line.rite(ID + ".cast", s.thralls()));
            case Rite.MARKED -> out.add(SignatureText.Line.rite(ID + ".marked", signatureName));
            default -> out.add(SignatureText.Line.rite(ID + ".kill", SignatureText.percent(s.chance())));
        }
        out.add(SignatureText.Line.rite(ID + ".body", SignatureText.percent(s.power()), s.seconds(), s.thralls()));
        if (s.ossuary() > 0) out.add(SignatureText.Line.rite(ID + ".ossuary", s.ossuary()));
        if (s.grafts() > 0) out.add(SignatureText.Line.rite(ID + ".grafts", s.grafts()));
        if (!s.perk().isEmpty()) {
            Object arg = s.perk().equals("kin") ? signatureName : SignatureText.percent(s.perkPower());
            out.add(SignatureText.Line.rite(ID + ".perk." + s.perk(), arg));
        }
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "necrotic", List.of("Gravebound", "Restless", "Unburied"),
            "blood", List.of("Crimson", "Bled", "Kindred"),
            "void", List.of("Hollow", "Silent", "Lightless"),
            "psychic", List.of("Dreaming", "Puppet", "Whispering"),
            "ice", List.of("Frozen", "Rimed", "Wintered"));

    private static final List<String> NOUN = List.of("Host", "Wake", "Procession", "Rising", "Ossuary", "Choir");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Restless", "Borrowed", "Second"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
