package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.plague.PlagueRules;
import com.jams.relicforge.core.plague.Strain;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Contagion, a cornerstone rite (idea 20, 2026-10-19): a plague of the relic's own. Infect a creature with your strain and
 * it spreads from creature to creature on its own, wearing them down. Every new host earns the strain points; from Fabled
 * up you spend them on the relic panel (G) to evolve it, a symptom (rot, fever, madness, wasting, lethargy) or a way to
 * spread (air, touch, water, blood) a tier at a time ({@link Strain}, {@link PlagueRules}). Mythic strains can be turned
 * into a pandemic and back. Never players or villagers unless the {@code relicforgeContagionPeople} game rule allows it;
 * Blightward cures it. Runs in plague.ContagionService.
 *
 * <p>Triggers: cast (the {@code sow_plague} delivery: infect what you aim at; sneak-cast flares up your hosts, Fabled up),
 * hit (a share of hits infect), kill (what it kills bursts and infects what's around), marked and consume (afflictions:
 * full stacks pass it on). The {@code patient_zero} payload infects whatever the relic hits and binds the rite.
 *
 * <p>Parameters: hosts (at once), seconds (a host carries it), symptoms and vectors (where the strain starts, as
 * {@code rot:1,fever:1}), evolve (Fabled up), pandemic (Mythic), points (earned per host), power (symptom strength),
 * chance and cooldown (hit and kill), outbreak (motif), dormant (modifier: seconds it sleeps). Standing alone it holds half
 * again as many hosts for ten seconds longer, starts with one more symptom and a stronger way to spread, and earns half
 * again the points.
 */
public final class ContagionRite implements RiteKind {
    public static final String ID = "contagion";
    /** The delivery whose cast sows it. */
    public static final String DELIVERY = "sow_plague";
    /** Seconds the dormant modifier keeps a new infection asleep. */
    public static final int DORMANT_SECONDS = 8;

    /** Cast actions (core.cast.CastBindings): sow on a plain cast; a flare-up of your hosts on sneak-cast (Fabled up). */
    public static final String SOW = "contagion.sow", FLARE = "contagion.flare";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs something to infect with: a cast that sows, or hits and kills that pass it on. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("corrosive")) w += 4;
        if (ctx.hasElement("verdant")) w += 2;
        if (ctx.hasElement("necrotic")) w += 2;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone();
        String trigger;
        if (ctx.castsAs(ID)) trigger = Rite.CAST;
        else if (ctx.marks() && rng.fork("trigger").chance(0.3)) trigger = Rite.MARKED;
        else trigger = rng.fork("trigger2").chance(0.7) ? Rite.HIT : Rite.KILL;
        double chance = trigger.equals(Rite.HIT) ? round(0.18 + 0.03 * Math.max(0, t - 2) + (alone ? 0.05 : 0)) : 1.0;
        double cooldown = trigger.equals(Rite.HIT) ? 4 : trigger.equals(Rite.KILL) ? 2 : 0;
        Strain base = roll(ctx, rng.fork("strain"));
        double power = round(rng.fork("power").nextDouble(0.9, 1.1) + (alone ? 0.1 : 0));
        return Rite.of(ID, trigger, "hosts", PlagueRules.hosts(t, alone), "seconds", PlagueRules.seconds(t, alone),
                "symptoms", Strain.tiers(base.symptoms()), "vectors", Strain.tiers(base.vectors()),
                "evolve", ctx.rarity().atLeast(Rarity.FABLED) ? 1 : 0, "pandemic", ctx.rarity() == Rarity.MYTHIC ? 1 : 0,
                "points", alone ? 1.5 : 1.0, "power", power, "chance", chance, "cooldown", cooldown,
                "outbreak", ctx.has("outbreak") ? 1 : 0, "dormant", ctx.has("dormant") ? DORMANT_SECONDS : 0);
    }

    /** Where the strain starts: its symptoms and ways to spread lean on the relic's elements, so every strain differs. */
    static Strain roll(RiteContext ctx, SeededRandom rng) {
        boolean alone = ctx.standsAlone(), mythic = ctx.rarity() == Rarity.MYTHIC;
        int symptoms = 1 + (alone ? 1 : 0) + (mythic ? 1 : 0);
        int vectors = mythic ? 2 : 1;
        Map<String, Integer> s = new LinkedHashMap<>(), v = new LinkedHashMap<>();
        List<String> pool = new ArrayList<>(PlagueRules.SYMPTOMS);
        for (int i = 0; i < symptoms && !pool.isEmpty(); i++) {
            String id = rng.fork("symptom" + i).pickWeighted(pool, x -> lean(ctx, x));
            pool.remove(id);
            s.put(id, i == 0 && mythic ? 2 : 1);
        }
        List<String> ways = new ArrayList<>(PlagueRules.VECTORS);
        for (int i = 0; i < vectors && !ways.isEmpty(); i++) {
            String id = rng.fork("vector" + i).pickWeighted(ways, x -> lean(ctx, x));
            ways.remove(id);
            v.put(id, i == 0 && alone ? 2 : 1);
        }
        return new Strain(s, v, 0, 0, false);
    }

    /** How strongly the relic's elements pull toward a symptom or a way to spread (never below 1). */
    static int lean(RiteContext ctx, String id) {
        int w = switch (id) {
            case PlagueRules.ROT -> 2 + (ctx.hasElement("corrosive") ? 3 : 0) + (ctx.hasElement("necrotic") ? 3 : 0) + (ctx.hasElement("verdant") ? 1 : 0);
            case PlagueRules.FEVER -> 1 + (ctx.hasElement("fire") ? 3 : 0) + (ctx.hasElement("lightning") ? 1 : 0);
            case PlagueRules.MADNESS -> 1 + (ctx.hasElement("psychic") ? 3 : 0) + (ctx.hasElement("sound") ? 2 : 0) + (ctx.hasElement("shadow") ? 1 : 0);
            case PlagueRules.WASTING -> 1 + (ctx.hasElement("blood") ? 3 : 0) + (ctx.hasElement("necrotic") ? 1 : 0) + (ctx.hasElement("void") ? 1 : 0);
            case PlagueRules.LETHARGY -> 1 + (ctx.hasElement("ice") ? 3 : 0) + (ctx.hasElement("verdant") ? 2 : 0) + (ctx.hasElement("water") ? 1 : 0);
            case PlagueRules.AIR -> 2 + (ctx.hasElement("wind") ? 3 : 0) + (ctx.hasElement("verdant") ? 2 : 0);
            case PlagueRules.TOUCH -> 2 + (ctx.hasElement("force") ? 1 : 0) + (ctx.hasElement("earth") ? 1 : 0);
            case PlagueRules.WATER -> 1 + (ctx.hasElement("water") ? 3 : 0) + (ctx.hasElement("ice") ? 1 : 0);
            case PlagueRules.BLOOD -> 1 + (ctx.hasElement("blood") ? 3 : 0) + (ctx.hasElement("necrotic") ? 1 : 0);
            default -> 1;
        };
        return Math.max(1, w);
    }

    /** The strain a rite starts with. */
    public static Strain base(Rite rite) {
        return Strain.base(rite.str("symptoms", ""), rite.str("vectors", ""));
    }

    /**
     * What a press of a sow_plague relic could do (core.cast.CastBindings): sow always takes the plain cast; a Fabled or
     * Mythic strain's flare-up takes sneak-cast while you have hosts.
     */
    public static List<com.jams.relicforge.core.cast.CastBindings.Action> actions(boolean evolves, boolean hosts) {
        var cast = com.jams.relicforge.core.cast.CastBindings.Input.CAST;
        var sneak = com.jams.relicforge.core.cast.CastBindings.Input.SNEAK_CAST;
        List<com.jams.relicforge.core.cast.CastBindings.Action> out = new ArrayList<>();
        out.add(com.jams.relicforge.core.cast.CastBindings.Action.of(SOW, 10, cast));
        if (evolves && hosts) out.add(com.jams.relicforge.core.cast.CastBindings.Action.of(FLARE, 9, sneak));
        return out;
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        switch (rite.trigger()) {
            case Rite.CAST -> out.add(SignatureText.Line.rite(ID + ".cast", num(PlagueRules.SOW_RANGE)));
            case Rite.MARKED -> out.add(SignatureText.Line.rite(ID + ".marked", signatureName));
            case Rite.CONSUME -> out.add(SignatureText.Line.rite(ID + ".consume", signatureName));
            case Rite.KILL -> out.add(SignatureText.Line.rite(ID + ".kill", num(PlagueRules.OUTBREAK_RADIUS)));
            default -> out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", 0.2))));
        }
        out.add(SignatureText.Line.rite(ID + ".hosts", rite.integer("seconds", 20), rite.integer("hosts", 8)));
        Strain base = base(rite);
        double power = rite.num("power", 1);
        for (String id : PlagueRules.SYMPTOMS) if (base.tier(id) > 0) out.add(symptomLine(id, base.tier(id), refDamage * power));
        for (String id : PlagueRules.VECTORS) if (base.tier(id) > 0) out.add(vectorLine(id, base.tier(id)));
        if (rite.flag("evolve")) out.add(SignatureText.Line.rite(ID + ".evolve", num(rite.num("points", 1))));
        else out.add(SignatureText.Line.rite(ID + ".fixed"));
        if (rite.trigger().equals(Rite.CAST) && rite.flag("evolve")) {
            out.add(SignatureText.Line.rite(ID + ".flare", num(PlagueRules.FLARE_RADIUS), SignatureText.percent(PlagueRules.FLARE_POWER - 1)));
        }
        if (rite.flag("pandemic")) out.add(SignatureText.Line.rite(ID + ".pandemic",
                PlagueRules.cap(rite.integer("hosts", 8), true), SignatureText.percent(PlagueRules.PANDEMIC_CHANCE - 1)));
        if (rite.flag("outbreak")) out.add(SignatureText.Line.rite(ID + ".outbreak", num(PlagueRules.OUTBREAK_RADIUS),
                num(refDamage * PlagueRules.OUTBREAK_SHARE)));
        if (rite.num("dormant", 0) > 0) out.add(SignatureText.Line.rite(ID + ".dormant", rite.integer("dormant", DORMANT_SECONDS),
                SignatureText.percent(PlagueRules.DORMANT_POWER - 1)));
        out.add(SignatureText.Line.rite(ID + ".safe"));
        return out;
    }

    /** One symptom's line at a tier: "Rot III: 1.2 damage a second." */
    public static SignatureText.Line symptomLine(String id, int tier, double refDamage) {
        String k = ID + ".symptom." + id;
        return switch (id) {
            case PlagueRules.ROT -> SignatureText.Line.rite(k, roman(tier), num(refDamage * PlagueRules.rotShare(tier)));
            case PlagueRules.FEVER -> SignatureText.Line.rite(k, roman(tier), num(refDamage * PlagueRules.feverShare(tier)),
                    roman(PlagueRules.feverWeakness(tier) + 1));
            case PlagueRules.MADNESS -> SignatureText.Line.rite(k, roman(tier), SignatureText.percent(PlagueRules.madness(tier)));
            case PlagueRules.WASTING -> SignatureText.Line.rite(k, roman(tier), roman(PlagueRules.wasting(tier) + 1));
            default -> SignatureText.Line.rite(k, roman(tier), roman(PlagueRules.lethargy(tier) + 1));
        };
    }

    /** One way to spread's line at a tier. */
    public static SignatureText.Line vectorLine(String id, int tier) {
        String k = ID + ".vector." + id;
        return switch (id) {
            case PlagueRules.AIR -> SignatureText.Line.rite(k, roman(tier), num(PlagueRules.airReach(tier)),
                    SignatureText.percent(PlagueRules.airChance(tier)));
            case PlagueRules.TOUCH -> SignatureText.Line.rite(k, roman(tier), SignatureText.percent(PlagueRules.touchChance(tier)),
                    SignatureText.percent(PlagueRules.brushChance(tier)));
            case PlagueRules.WATER -> SignatureText.Line.rite(k, roman(tier), num(PlagueRules.waterReach(tier)),
                    SignatureText.percent(PlagueRules.waterChance(tier)));
            default -> SignatureText.Line.rite(k, roman(tier), num(PlagueRules.bloodReach(tier)),
                    SignatureText.percent(PlagueRules.bloodChance(tier)));
        };
    }

    public static String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            default -> String.valueOf(n);
        };
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "corrosive", List.of("Weeping", "Green", "Scalding"),
            "verdant", List.of("Mould", "Spore", "Creeping"),
            "necrotic", List.of("Grey", "Grave", "Withering"),
            "blood", List.of("Red", "Bleeding", "Sanguine"),
            "fire", List.of("Burning", "Scarlet", "Sweating"),
            "psychic", List.of("Dancing", "Raving", "Babbling"),
            "ice", List.of("Shivering", "Blue", "Sleeping"),
            "water", List.of("Marsh", "Drowning", "Bilge"));

    private static final List<String> NOUN = List.of("Plague", "Pox", "Murrain", "Canker", "Pestilence", "Fever", "Rot", "Sweat");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Black", "Pale", "Wandering"))) + " " + rng.pick(NOUN);
    }

    private static String num(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
