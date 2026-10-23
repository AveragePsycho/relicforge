package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.grove.GroveSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Grove, a cornerstone rite (Jams 2026-10-19, idea 14): a garden that fights. The relic plants seeds that grow over
 * real time into thorn walls, healing trees, spitting pods and ward oaks; a grove you tend (plants close together, you
 * near them) grows faster, and a grown grove is a fortress. Its build surface is the seed library on the relic panel:
 * wild seeds gathered in every biome and dimension (core.grove.WildSeeds), and from Fabled up seeds crossed into new
 * plants that do both parents' work (core.grove.Crossing). A Mythic grove raises one World Tree that ties every grove
 * of the relic together: they all grow faster, and sneak-cast walks the root road between the tree and your groves.
 *
 * <p>Triggers: cast (the {@code sow} delivery plants the picked seed where you aim), kill (what it kills sprouts the
 * seed where it fell) or hit (a hit plants it at the target's feet, by chance). Rolled from Rare by affinity (verdant
 * leans hard, earth and water a little) or bound by the {@code sow} delivery and the {@code seedling} payload.
 * Standing alone it keeps two more plants, grows them faster and harder, and holds two more seeds.
 *
 * <p>Parameters: plants, grow (seconds), power, health, library, cross (0/1), tree (0/1), chance. Numbers and growth
 * rules: {@link GroveSpec}.
 */
public final class GroveRite implements RiteKind {
    public static final String ID = "grove";

    static final int[] PLANTS = {2, 3, 4, 6, 8};
    static final int[] GROW = {240, 210, 180, 150, 120};
    static final int[] LIBRARY = {4, 5, 6, 10, 14};
    static final double[] HEALTH = {16, 20, 24, 36, 48};

    /** The cast's actions: plant the picked seed, uproot a plant you look at, walk the root road. */
    public static final String PLANT = "grove_plant", UPROOT = "grove_uproot", ROAD = "grove_road";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs something that hits or kills, or the sow cast: a pure passive grows nothing. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("verdant")) w += 4;
        if (ctx.hasElement("earth")) w += 1;
        if (ctx.hasElement("water")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone();
        String trigger = ctx.castsAs(ID) ? Rite.CAST : rng.fork("trigger").chance(0.35) ? Rite.HIT : Rite.KILL;
        int plants = PLANTS[t] + (alone ? 2 : 0);
        double grow = GROW[t] * (alone ? 0.8 : 1) * (ctx.has("fast_bloom") ? 0.5 : 1)
                * (ctx.has(GroveSpec.SLOW_GROWING) ? GroveSpec.SLOW_GROW : 1) * rng.fork("grow").nextDouble(0.92, 1.08);
        double power = (0.8 + 0.1 * t) * (alone ? 1.2 : 1) + rng.fork("power").nextDouble(-0.05, 0.05);
        double health = HEALTH[t] * (alone ? 1.25 : 1);
        int library = LIBRARY[t] + (alone ? 2 : 0);
        double chance = trigger.equals(Rite.HIT) ? Math.min(0.5, 0.2 + 0.05 * t) : trigger.equals(Rite.KILL) ? Math.min(0.7, 0.35 + 0.07 * t) : 1;
        double cooldown = trigger.equals(Rite.CAST) ? 0 : 6;
        return Rite.of(ID, trigger, "plants", plants, "grow", Math.round(grow), "power", round(power), "health", health,
                "library", library, "cross", ctx.rarity().atLeast(Rarity.FABLED) ? 1 : 0, "tree", ctx.rarity() == Rarity.MYTHIC ? 1 : 0,
                "chance", round(chance), "cooldown", cooldown);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        GroveSpec s = GroveSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        String minutes = String.format(Locale.ROOT, "%.1f", s.grow() / 60.0);
        switch (rite.trigger()) {
            case Rite.CAST -> out.add(SignatureText.Line.rite(ID + ".cast", minutes));
            case Rite.HIT -> out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(s.chance()), minutes));
            default -> out.add(SignatureText.Line.rite(ID + ".kill", SignatureText.percent(s.chance()), minutes));
        }
        out.add(SignatureText.Line.rite(ID + ".grove", s.plants(), Math.round(s.health()), SignatureText.percent(s.power())));
        out.add(SignatureText.Line.rite(ID + ".library", s.library()));
        if (s.cross()) out.add(SignatureText.Line.rite(ID + ".cross"));
        if (s.tree()) out.add(SignatureText.Line.rite(ID + ".tree", SignatureText.percent(GroveSpec.TREE_GROWTH - 1)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "verdant", List.of("Green", "Wild", "Tended"),
            "earth", List.of("Deep-Rooted", "Stone", "Patient"),
            "water", List.of("Drowned", "Rain", "Riverside"),
            "fire", List.of("Ashen", "Ember", "Burnt"),
            "ice", List.of("Winter", "Rime", "Frost"),
            "necrotic", List.of("Grave", "Bone", "Withered"));

    private static final List<String> NOUN = List.of("Grove", "Garden", "Thicket", "Orchard", "Bower", "Wildwood");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Wild", "Walled", "Hidden"))) + " " + rng.pick(NOUN);
    }

    /**
     * What a sow cast could do now, for {@link com.jams.relicforge.core.cast.CastBindings#assign}: cast plants the
     * picked seed; looking at one of your plants, sneak-cast uproots it; otherwise, with a World Tree and near your
     * plants, sneak-cast walks the root road (above the relic's secondary).
     */
    public static List<Action> actions(boolean lookingAtPlant, boolean road) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(PLANT, 3, Input.CAST));
        if (lookingAtPlant) out.add(Action.of(UPROOT, 3, Input.SNEAK_CAST));
        else if (road) out.add(Action.of(ROAD, 3, Input.SNEAK_CAST));
        return out;
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
