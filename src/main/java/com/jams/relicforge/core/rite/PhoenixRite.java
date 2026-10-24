package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.phoenix.PhoenixRules;
import com.jams.relicforge.core.phoenix.PhoenixSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Phoenix (cornerstone 36; project file relic-powers/cornerstone-rites-ideas-4.md): when its bearer falls they burst
 * into flame and rise from the ash where they died, at full health, the fire scorching what's near. Then the relic sleeps
 * for three in-game days of its bearer's online play (an hour; Fabled 2.5, Mythic 2), and nothing shortens it: no cooldown
 * cut, no Unbound, no awakening. Jams (2026-10-24) asked for a downside and a very, very long cooldown.
 *
 * <p>The downside is Ashen (core.phoenix.PhoenixRules): ten minutes at half max health, unhealed by others, hungry, hurt
 * by water. Dying while Ashen is final. Each rebirth leaves an ember stack (hotter fire until you rest); from Fabled the
 * ash of each death gives later lives a resistance to what killed you; at Mythic the rebirth also heals allies near you.
 * A nest (a lit campfire on a hay bale) ends Ashen early for an ember.
 *
 * <p>Any relic can carry it, a pure passive too (a fatal blow needs no cast); radiance leans to it. The {@code cinder}
 * payload and the {@code last_flame} motif bind it; {@code slow_ash} trades a shorter Ashen for a day more of sleep.
 * Alone: the fire it rises in reaches two blocks further and burns half again as hard (the sleep stays as it is).
 *
 * <p>Parameters: sleep (ticks of play), ashen (ticks), radius, burst (share of a hit), gifts (0/1), resist, allies
 * (share of health), heat (per ember).
 */
public final class PhoenixRite implements RiteKind {
    public static final String ID = "phoenix";
    public static final String CINDER = "cinder", LAST_FLAME = "last_flame", SLOW_ASH = "slow_ash";

    /** By tier from Rare: in-game days asleep, the fire's reach and bite. */
    static final double[] SLEEP_DAYS = {3, 2.5, 2};
    static final double[] RADIUS = {4, 5, 6};
    static final double[] BURST = {1.0, 1.5, 2.0};
    /** At Mythic the rebirth gives allies within {@link #ALLY_RADIUS} back this share of their health. */
    public static final double ALLY_HEAL = 0.5, ALLY_RADIUS = 8;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Anything can carry it: a fatal blow needs no delivery. */
    @Override
    public boolean fits(RiteContext ctx) {
        return true;
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("radiance")) w += 2;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean slow = ctx.has(SLOW_ASH);
        int sleep = (int) Math.round(SLEEP_DAYS[t] * PhoenixSpec.DAY) + (slow ? PhoenixSpec.DAY : 0);
        int ashen = (int) Math.round(PhoenixRules.ASHEN_TICKS * (slow ? PhoenixRules.SLOW_ASH_SHARE : 1));
        double radius = RADIUS[t] + (alone ? 2 : 0);
        double burst = BURST[t] * (alone ? 1.5 : 1) + 0.1 * rng.fork("burst").nextInt(0, 2);
        return Rite.of(ID, Rite.FATAL, "sleep", sleep, "ashen", ashen, "radius", radius, "burst", round(burst), "gifts", t >= 1,
                "resist", PhoenixRules.RESIST_PER_ASH, "allies", t >= 2 ? ALLY_HEAL : 0, "heat", PhoenixRules.EMBER_HEAT);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        PhoenixSpec s = PhoenixSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".rebirth", SignatureText.amount(s.burstRadius()), SignatureText.amount(refDamage * s.burstShare())));
        out.add(SignatureText.Line.rite(ID + ".sleep", PhoenixRules.days(s.sleepTicks())));
        out.add(SignatureText.Line.rite(ID + ".ashen", PhoenixRules.clock(s.ashenTicks())));
        out.add(SignatureText.Line.rite(ID + ".embers", SignatureText.percent(s.emberHeat())));
        if (s.gifts()) out.add(SignatureText.Line.rite(ID + ".gifts", SignatureText.percent(s.resist())));
        out.add(SignatureText.Line.rite(ID + ".nest"));
        if (s.allyHeal() > 0) out.add(SignatureText.Line.rite(ID + ".allies", SignatureText.percent(s.allyHeal()), SignatureText.amount(ALLY_RADIUS)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "fire", List.of("Undying", "Kindled", "Rising"),
            "radiance", List.of("Dawning", "Gilded", "Bright"));

    private static final List<String> NOUN = List.of("Phoenix", "Pyre", "Ash", "Rebirth", "Cinder", "Firebird");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Ashen", "Reborn", "Smouldering"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
