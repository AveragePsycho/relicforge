package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.manifest.StandRules;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Manifest, a cornerstone rite (cornerstone idea 2): a spirit stands behind you and fights with you. Casting calls
 * it out; then a cast sends it rushing at the creature you look at (a barrage of blows, each carrying the relic's
 * payloads) or to the spot you look at, and sneak-cast has it guard you, or withdraw. Blows on it hurt you.
 *
 * <p>What makes it a build: a stat sheet on the relic's panel (Power, Speed, Range, Durability, E to A,
 * {@link StandRules}) with points from its rarity, its level and the spirit's own kills, so two Manifests play
 * nothing alike. From Fabled it has an ability from its element, landed by each rush's last blow. A Mythic one names
 * a deed; done, the spirit evolves: its ability takes its absolute form, its stats can reach S and it strikes back at
 * whatever hits you by itself. Other relics carry entries that only matter beside it: the {@code in_sync} payload,
 * the {@code remote} motif (cast from where the spirit stands) and the {@code automatic} modifier (it fights alone,
 * farther out, but can't be steered).
 *
 * <p>Only the {@code manifest} delivery performs it. Parameters: points (free points before level and training),
 * ability ("" below Fabled), deed ("" below Mythic), automatic (1 or 0).
 */
public final class ManifestRite implements RiteKind {
    public static final String ID = "manifest";
    /** The delivery that performs it. */
    public static final String DELIVERY = "manifest";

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
        return ctx.castsAs(ID);
    }

    @Override
    public double cost() {
        return 0.35;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        int points = new int[]{2, 2, 3, 4, 5}[t] + (ctx.standsAlone() ? StandRules.LONE_POINTS : 0);
        String ability = ctx.rarity().atLeast(Rarity.FABLED) ? StandRules.ability(ctx.leadElement()).id() : "";
        String deed = ctx.rarity() == Rarity.MYTHIC ? rng.fork("deed").pick(StandRules.DEEDS).id() : "";
        return Rite.of(ID, Rite.CAST, "points", points, "ability", ability, "deed", deed, "automatic", ctx.has("automatic") ? 1 : 0);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast"));
        out.add(SignatureText.Line.rite(rite.flag("automatic") ? ID + ".automatic" : ID + ".controls"));
        out.add(SignatureText.Line.rite(ID + ".sheet", rite.integer("points", 3), StandRules.LEVELS_PER_POINT));
        out.add(SignatureText.Line.rite(ID + ".feedback"));
        String ability = rite.str("ability", "");
        if (!ability.isEmpty()) out.add(SignatureText.Line.rite(ID + ".ability." + ability));
        String deed = rite.str("deed", "");
        if (!deed.isEmpty()) {
            out.add(SignatureText.Line.rite(ID + ".deed." + deed, (int) StandRules.deed(deed).goal()));
            out.add(SignatureText.Line.rite(ID + ".evolve"));
        }
        return out;
    }

    private static final Map<String, List<String>> NAMES = Map.ofEntries(
            Map.entry("fire", List.of("Crimson Choir", "Ember Saint", "Pyre King")),
            Map.entry("ice", List.of("Winter Hymn", "Frost Warden", "Winter Knight")),
            Map.entry("lightning", List.of("Red Static", "Storm Herald", "Thunder Saint")),
            Map.entry("earth", List.of("Stone Colossus", "Granite Monk", "Bedrock Saint")),
            Map.entry("water", List.of("Deep Blue", "Tide Dancer", "Undertow")),
            Map.entry("wind", List.of("Tailwind", "Gale Herald", "Paper Kite")),
            Map.entry("force", List.of("Iron Fist", "Hammerhand", "Juggernaut")),
            Map.entry("metal", List.of("Silver Knight", "Steel Saint", "Chrome Heart")),
            Map.entry("verdant", List.of("Greenhouse", "Thorn Saint", "Old Oak")),
            Map.entry("necrotic", List.of("Dead March", "Bone Choir", "Last Rites")),
            Map.entry("blood", List.of("Red Pulse", "Vein Saint", "Kindred")),
            Map.entry("psychic", List.of("The World Between", "Mind Palace", "Dream Theater")),
            Map.entry("spatial", List.of("Hand of the Rift", "Folded Sky", "Far Reach")),
            Map.entry("void", List.of("Hollow Crown", "Zero Hour", "Black Hole Sun")),
            Map.entry("radiance", List.of("Golden Hour", "Sun Saint", "Halo")),
            Map.entry("shadow", List.of("Black Mass", "Night Watch", "Umbra")),
            Map.entry("sound", List.of("Echo Chamber", "Loud Choir", "Feedback")),
            Map.entry("corrosive", List.of("Violet Fog", "Rust Saint", "Acid Rain")));

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return rng.pick(NAMES.getOrDefault(ctx.leadElement(), List.of("Second Self", "Standing Spirit", "Guardian")));
    }
}
