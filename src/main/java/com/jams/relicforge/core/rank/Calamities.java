package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The calamity kinds (rf124). Every Mythic relic rolls one from its seed; no other rank has any. */
public final class Calamities {
    private Calamities() {}

    private static final Map<String, CalamityKind> KINDS = new LinkedHashMap<>();

    static {
        register(new WorldStopCalamity());
        register(new StarfallCalamity());
        register(new ArmouryCalamity());
        register(new SingularityCalamity()); // rf125
        register(new UnboundCalamity());
        register(new PantheonCalamity());
        register(new BlightCalamity()); // rf126
        register(new SecondSkyCalamity());
        register(new UndoingCalamity()); // rf127
        register(new BehemothCalamity());
    }

    /** The kinds rf124 shipped with: a relic saved before then composes its calamity among these only, so it keeps it. */
    public static final List<String> FIRST = List.of(WorldStopCalamity.ID, StarfallCalamity.ID, ArmouryCalamity.ID);

    public static synchronized void register(CalamityKind kind) {
        KINDS.put(kind.id(), kind);
    }

    public static Optional<CalamityKind> get(String id) {
        return Optional.ofNullable(KINDS.get(id));
    }

    public static Collection<CalamityKind> all() {
        return List.copyOf(KINDS.values());
    }

    /**
     * The calamity a relic of this rarity rolls from its seed: one for a Mythic, {@link Rite#NONE} otherwise.
     * On its own seed fork, so nothing else about the relic changes.
     */
    public static Rite roll(long seed, Rarity rarity, List<String> elements) {
        return roll(seed, rarity, elements, false);
    }

    /** As {@link #roll}; {@code legacy} keeps to the {@link #FIRST} kinds (a relic saved before rf124 has no stored one). */
    public static Rite roll(long seed, Rarity rarity, List<String> elements, boolean legacy) {
        if (rarity != Rarity.MYTHIC || KINDS.isEmpty()) return Rite.NONE;
        SeededRandom rng = new SeededRandom(seed).fork("calamity");
        List<CalamityKind> kinds = new ArrayList<>();
        for (CalamityKind k : KINDS.values()) if (!legacy || FIRST.contains(k.id())) kinds.add(k);
        CalamityKind kind = rng.fork("kind").pickWeighted(kinds, k -> Math.max(1, k.weight(elements)));
        return compose(kind, rng, elements);
    }

    /** {@code kind}'s numbers and name, rolled on {@code rng}. */
    public static Rite compose(CalamityKind kind, SeededRandom rng, List<String> elements) {
        Rite r = kind.compose(rng.fork("params"), elements);
        Map<String, Object> params = new LinkedHashMap<>(r.params());
        params.putIfAbsent("name", kind.name(rng.fork("name"), elements));   // (rf135: a kind may name it itself)
        return new Rite(kind.id(), CalamityKind.UNLEASH, params);
    }

    /** The calamity's display name, or "" for none. */
    public static String name(Rite calamity) {
        return calamity.none() ? "" : calamity.str("name", calamity.kind());
    }

    /** How strongly a relic's elements lean to a kind: the leading element counts double. */
    static int lean(List<String> elements, Map<String, Integer> weights) {
        int w = 0;
        for (int i = 0; i < elements.size(); i++) w += weights.getOrDefault(ElementBook.base(elements.get(i)), 0) * (i == 0 ? 2 : 1);
        return w;
    }
}
