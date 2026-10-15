package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Behemoth (rf127, idea M6): a beast the size of a Mutant Facsimile, grown in the relic's element, rises under you
 * and you ride it. You steer it with your movement keys; your cast key makes it slam the ground ahead (the relic's
 * payloads, everything near flung away), your jump key makes it leap. When its time is up it crumbles and you
 * drop. (Metamorph's Apex is becoming one; this is riding one.) Parameters: seconds, slam (relic hits), burnout, and
 * (rf135) body: {@link #ANY} (whatever rises, wings or not), {@link #SKY} (always winged: it flies where you look) or
 * {@link #SEA} (always a creature of the deep, a Sunken Facsimile's body: it swims where you look, and you breathe
 * water while you ride). A relic composed before rf135 has no body and rides {@link #ANY}.
 */
public final class BehemothCalamity implements CalamityKind {
    public static final String ID = "behemoth";

    private static final Map<String, Integer> LEAN = Map.of("earth", 4, "necrotic", 3, "blood", 3, "verdant", 2, "force", 2);

    /** Ticks between slams. */
    public static final int SLAM_EVERY = 20;

    /** Its body (rf135): anything, always winged, always of the sea. */
    public static final String ANY = "any", SKY = "sky", SEA = "sea";
    /**
     * Abyss step 6 (Q104 A): what rises for a relic the Leviathan gave (origin "relicforge:abyss"), whatever its rite says:
     * a small Leviathan, a sea body that coils round what's near instead of slamming. Never rolled.
     */
    public static final String LEVIATHAN = "leviathan";
    private static final Map<String, Integer> SKY_LEAN = Map.of("lightning", 3, "force", 1, "spatial", 1);
    private static final Map<String, Integer> SEA_LEAN = Map.of("water", 3, "ice", 2);

    /** The body a composed calamity rises with ({@link #ANY} when it doesn't say). */
    public static String body(Rite c) {
        String b = c.str("body", ANY);
        return b.equals(SKY) || b.equals(SEA) ? b : ANY;
    }

    /** The body a relic of these elements rolls: mostly anything, winged or of the sea as its elements lean. */
    public static String rollBody(SeededRandom rng, List<String> elements) {
        int sky = 1 + Calamities.lean(elements, SKY_LEAN), sea = 1 + Calamities.lean(elements, SEA_LEAN);
        return rng.pickWeighted(List.of(ANY, SKY, SEA), b -> b.equals(SKY) ? sky : b.equals(SEA) ? sea : 6);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int weight(List<String> elements) {
        return 2 + Calamities.lean(elements, LEAN);
    }

    @Override
    public Rite compose(SeededRandom rng, List<String> elements) {
        int seconds = 25 + 5 * rng.fork("seconds").nextInt(0, 2);                          // 25 to 30
        double slam = CalamityKind.round(1.5 + 0.25 * rng.fork("slam").nextInt(0, 3));      // 1.5 to 2
        int burnout = 50 + 5 * rng.fork("burnout").nextInt(0, 3);
        String body = rollBody(rng.fork("body"), elements);
        if (body.equals(ANY)) return Rite.of(ID, UNLEASH, "seconds", seconds, "slam", slam, "burnout", burnout, "body", body);
        // A winged or a sea one is named for what it is (Calamities.compose keeps a name the kind gave).
        String name = rng.fork("body_name").pick(body.equals(SKY) ? SKY_NAMES : SEA_NAMES);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "slam", slam, "burnout", burnout, "body", body, "name", name);
    }

    /** {@code c} with its body set to {@code body} (and named for it): how the testing tab gets each one. */
    public static Rite withBody(Rite c, String body, SeededRandom rng) {
        Map<String, Object> params = new java.util.LinkedHashMap<>(c.params());
        params.put("body", body);
        if (!body.equals(ANY)) params.put("name", rng.pick(body.equals(SKY) ? SKY_NAMES : SEA_NAMES));
        return new Rite(c.kind(), c.trigger(), params);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        String body = body(c);
        String dmg = String.format(Locale.ROOT, "%.0f", c.num("slam", 1.5) * refDamage);
        if (body.equals(ANY)) return List.of(
                CalamityKind.line(ID + ".rise", c.integer("seconds", 25)),
                CalamityKind.line(ID + ".slam", dmg, SLAM_EVERY / 20.0),
                CalamityKind.line(ID + ".wings"),
                CalamityKind.line("burnout", c.integer("burnout", 50)));
        return List.of(
                CalamityKind.line(ID + ".rise_" + body, c.integer("seconds", 25)),
                CalamityKind.line(ID + ".slam_" + body, dmg, SLAM_EVERY / 20.0),
                CalamityKind.line("burnout", c.integer("burnout", 50)));
    }

    private static final List<String> NAMES = List.of("the Behemoth", "the Leviathan Afoot", "the Walking Mountain", "the Great Beast",
            "the Colossus");

    private static final List<String> SKY_NAMES = List.of("the Roc", "the Storm-Wing", "the Sky Behemoth", "the Great Wing");
    private static final List<String> SEA_NAMES = List.of("the Leviathan", "the Deep Behemoth", "the Kraken's Kin", "the Abyssal Beast");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
