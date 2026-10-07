package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;

/**
 * One kind of Mythic calamity (rf118): the second power every Mythic relic carries beside its own cast,
 * unleashed with its own key. A calamity changes a whole area for a moment, then every relic its caster
 * holds burns out ({@link RankRules#burnoutSeconds}). It is stored as a {@link Rite} (kind, trigger
 * {@link #UNLEASH}, numbers), so it saves and syncs like one; the Minecraft half is a
 * {@code rank.CalamityHandler} registered under the same id.
 */
public interface CalamityKind {
    /** The trigger every calamity carries: its own key. */
    String UNLEASH = "unleash";

    String id();

    /** Weight for a relic with these elements (leading first); at least 1 so any Mythic can roll any calamity. */
    int weight(List<String> elements);

    /** Rolls its numbers. {@code burnout} (seconds) is required; the rest is the kind's own. */
    Rite compose(SeededRandom rng, List<String> elements);

    /** Plain-language lines with real numbers (keys {@code calamity.relicforge.<id>.*}). */
    List<SignatureText.Line> explain(Rite calamity, double refDamage);

    /** Its display name on this relic ("the Hour Held Still"). */
    String name(SeededRandom rng, List<String> elements);

    static SignatureText.Line line(String key, Object... args) {
        return new SignatureText.Line("calamity.relicforge." + key, List.of(args));
    }

    static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
