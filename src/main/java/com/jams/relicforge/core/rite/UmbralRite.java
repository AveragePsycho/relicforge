package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.umbral.UmbralSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Umbral, a cornerstone rite (idea 12 of the second cornerstone batch): living in shadows. You sink into any shadow dark
 * enough, move unseen through connected darkness and come up out of a creature's shadow behind it. From Fabled your own
 * shadow is a hold: it keeps item stacks, and creatures worn down (or pinned by {@code shadow_bind}) can be swallowed
 * whole and raised later out of any dark spot as shadow servants, which grow with the kills they make for you. Mythic
 * adds the eclipse: from inside the dark, swallow the light of a whole area. Runtime: umbral.UmbralService.
 *
 * <p>Not necromancy: nothing here is dead. The hold keeps living creatures as they were (their own bodies, gear and
 * names), and a servant that falls sinks back wounded rather than crumbling.
 *
 * <p>Triggers: cast (the {@code umbral} delivery: sink, come up, swallow, raise, eclipse), or, on a relic that
 * leans into the dark without casting it, hit: a hit (by chance, while you stand in the dark) steps you through the
 * target's shadow to come up behind it, or swallows it if it's worn down and the hold has room.
 *
 * <p>Parameters: see {@link UmbralSpec}. Standing alone it gets a level more dark, half again the reach and time, more
 * room in the hold, longer servants and a wider eclipse.
 */
public final class UmbralRite implements RiteKind {
    public static final String ID = "umbral";

    /** What a press can do (core.cast.CastBindings). */
    public static final String SINK = "umbral_sink", EMERGE = "umbral_emerge", SWALLOW = "umbral_swallow", RAISE = "umbral_raise",
            ECLIPSE = "umbral_eclipse";

    static final double[] REACH = {0, 0, 16, 24, 32};
    static final double[] SECONDS = {0, 0, 8, 12, 16};
    static final int[] ITEMS = {0, 0, 0, 6, 12};
    static final int[] CREATURES = {0, 0, 0, 2, 4};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs a cast to sink, or a hit to step through a shadow: a pure passive can't. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    /** Shadow leans hardest; void a little (it leans to necromancy too); psychic, the mind's own dark, least. */
    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.elements().contains("shadow")) w += 4;
        else if (ctx.hasElement("void")) w += 2;
        if (ctx.hasElement("psychic")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(2, ctx.tier());
        boolean alone = ctx.standsAlone();
        String trigger = ctx.castsAs(ID) ? Rite.CAST : Rite.HIT;
        int dark = 7 + (ctx.has("deep_shadow") ? 4 : 0) + (alone ? 1 : 0);
        double reach = REACH[t] * (alone ? 1.5 : 1) + rng.fork("reach").nextInt(0, 4);
        double seconds = SECONDS[t] * (alone ? 1.5 : 1);
        int items = ITEMS[t] + (alone && ITEMS[t] > 0 ? 3 : 0);
        int creatures = CREATURES[t] + (alone && CREATURES[t] > 0 ? 1 : 0);
        double servant = t >= 3 ? 30 + 15 * (t - 3) + (alone ? 15 : 0) + rng.fork("servant").nextInt(0, 6) : 0;
        double below = t >= 3 ? 0.3 + 0.1 * (t - 3) : 0;
        double max = t >= 4 ? 150 : t >= 3 ? 60 : 0;
        double eRadius = t >= 4 ? 14 * (alone ? 1.25 : 1) : 0;
        double eSeconds = t >= 4 ? 15 : 0;
        double eRest = alone ? 60 : 90;
        // A relic that doesn't cast it steps through shadows on its hits instead.
        double chance = trigger.equals(Rite.HIT) ? round(0.12 + 0.02 * (t - 2) + (alone ? 0.05 : 0)) : 0;
        double cooldown = trigger.equals(Rite.HIT) ? 6 : 0;
        return Rite.of(ID, trigger, "dark", dark, "reach", reach, "seconds", seconds, "items", items, "creatures", creatures,
                "servant_seconds", servant, "swallow_below", round(below), "swallow_max", max, "eclipse_radius", eRadius,
                "eclipse_seconds", eSeconds, "eclipse_rest", eRest, "chance", chance, "cooldown", cooldown);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        UmbralSpec s = UmbralSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        if (rite.trigger().equals(Rite.CAST)) {
            out.add(SignatureText.Line.rite(ID + ".sink", s.dark(), num(s.seconds())));
            out.add(SignatureText.Line.rite(ID + ".emerge", num(s.reach())));
        } else {
            out.add(SignatureText.Line.rite(ID + ".hit", s.dark(), SignatureText.percent(s.chance()), num(s.reach())));
        }
        if (s.items() > 0) out.add(SignatureText.Line.rite(ID + ".items", s.items()));
        if (s.creatures() > 0) {
            out.add(SignatureText.Line.rite(ID + ".swallow", SignatureText.percent(s.swallowBelow()), s.creatures(), num(s.swallowMax())));
            out.add(SignatureText.Line.rite(ID + ".servants", num(s.servantSeconds())));
        }
        if (s.eclipse()) out.add(SignatureText.Line.rite(ID + ".eclipse", num(s.eclipseRadius()), num(s.eclipseSeconds()), num(s.eclipseRest())));
        return out;
    }

    /** Where the caster stands, for what a press of an umbral relic can do right now. */
    public record Where(boolean sunk, boolean swallowAimed, boolean canRaise, boolean eclipseReady) {}

    /**
     * Sunk: cast comes up (behind what you look at); Mythic, sneak-cast swallows the light (any other sneak-cast while
     * under comes up too: a press that reaches the rite with no action of its own). Above ground: cast sinks;
     * sneak-cast swallows the creature you look at when it can be taken, else raises a servant from the hold. A sneak-cast
     * with nothing to do here is left to the relic's secondary.
     */
    public static List<Action> actions(Where w) {
        List<Action> out = new ArrayList<>();
        if (w.sunk()) {
            out.add(Action.of(EMERGE, 5, Input.CAST));
            if (w.eclipseReady()) out.add(Action.of(ECLIPSE, 5, Input.SNEAK_CAST));
            return out;
        }
        out.add(Action.of(SINK, 4, Input.CAST));
        if (w.swallowAimed()) out.add(Action.of(SWALLOW, 4, Input.SNEAK_CAST));
        else if (w.canRaise()) out.add(Action.of(RAISE, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "shadow", List.of("Lightless", "Umbral", "Long"),
            "void", List.of("Hollow", "Unlit", "Starless"),
            "psychic", List.of("Dreaming", "Whispering", "Sleepless"),
            "ice", List.of("Polar", "Winter", "Rimed"),
            "blood", List.of("Dusky", "Bruised", "Veiled"));

    private static final List<String> NOUN = List.of("Penumbra", "Gloaming", "Underlight", "Shade", "Dusk", "Veil");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        String lead = ctx.elements().contains("shadow") ? "shadow" : ctx.leadElement();
        return "the " + rng.pick(ADJECTIVE.getOrDefault(lead, List.of("Lightless", "Quiet", "Deep"))) + " " + rng.pick(NOUN);
    }

    private static String num(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
