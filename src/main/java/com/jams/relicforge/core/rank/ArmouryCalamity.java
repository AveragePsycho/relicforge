package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Armoury of Ages (rf124, idea M5): gates open in the air behind the caster and the conjured weapons of
 * every form pour out of them at whatever the caster looks at, for a few seconds. Each weapon is a real
 * thrown conjured weapon (the relic's material) and lands the relic's payload at a share of a hit.
 * Parameters: seconds, gates (open at once), rate (weapons a second), share (of a relic hit per weapon),
 * burnout.
 */
public final class ArmouryCalamity implements CalamityKind {
    public static final String ID = "armoury";

    /** The conjured forms that pour out: every weapon form (not traps, structures or the orbit forms). */
    public static final List<String> WEAPON_FORMS = List.of("blade", "chakram", "claws", "dagger", "gauntlet", "greataxe",
            "greatsword", "halberd", "hammer", "harpoon", "javelin", "katana", "mace", "rapier", "scythe", "shield", "spear", "staff");

    private static final Map<String, Integer> LEAN = Map.of("force", 4, "earth", 2, "fire", 2, "ice", 2, "blood", 2, "spatial", 3,
            "lightning", 1, "necrotic", 1);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int weight(List<String> elements) {
        return 3 + Calamities.lean(elements, LEAN);
    }

    @Override
    public Rite compose(SeededRandom rng, List<String> elements) {
        int seconds = 6 + rng.fork("seconds").nextInt(0, 3);                                 // 6 to 8
        int gates = 5 + rng.fork("gates").nextInt(0, 4);                                     // 5 to 8
        double rate = CalamityKind.round(6 + rng.fork("rate").nextInt(0, 5));               // 6 to 10 a second
        double share = CalamityKind.round(0.35 + rng.fork("share").nextDouble(0, 0.15));
        int burnout = 40 + 5 * rng.fork("burnout").nextInt(0, 3);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "gates", gates, "rate", rate, "share", share, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".gates", c.integer("gates", 5), c.integer("seconds", 6)),
                CalamityKind.line(ID + ".rain", String.format(Locale.ROOT, "%.0f", c.num("rate", 6)),
                        SignatureText.whole(c.num("share", 0.35) * refDamage)),
                CalamityKind.line("burnout", c.integer("burnout", 40)));
    }

    private static final List<String> NAMES = List.of("the Armoury of Ages", "the Gate of Blades", "the Thousand Arms",
            "the Vault Unbarred", "the Rain of Steel");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
