package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A risk a Breach Key carries (part 5, project file blight/blight-annex-design.md section 6; step 5): the Ledger's three
 * (question 14A) and the Annex's own five. Each raises the region's pay and its strain. Keys roll them as they drop,
 * the Bargainer's imprints add or reroll them. Pure.
 */
public enum KeyRisk {
    /** Nothing heals you in the region. */
    NO_HEALING(1.4),
    /** Die in the region and you can't go back in. */
    ONE_LIFE(1.6),
    /** The region always knows where you are: it starts Noticed, and its creatures near you come straight for you. */
    HUNTED(1.3),
    /** The region is dark: only the Works' seams give light. */
    LIGHTLESS(1.3),
    /** Attention rises twice as fast. */
    SWIFT(1.4),
    /** No exit seals open: only the Beachhead and flares. */
    SEALED(1.5),
    /** Every creature screeches: one that finds you wakes everything near it. */
    CHOIR(1.3),
    /** A second Construct, bigger than the rest, hunts the party from the start. */
    SECOND_MIND(1.6);

    public final double pay;

    KeyRisk(double pay) {
        this.pay = pay;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What it adds to the region's strain: 5 for every tenth it adds to the pay (Hunted 15 up to One Life 30). */
    public int strain() {
        return (int) Math.round((pay - 1) * 50);
    }

    /** The most risks one key can carry. */
    public static final int MAX = 4;

    public static double pay(Set<KeyRisk> risks) {
        double m = 1;
        for (KeyRisk r : risks) m *= r.pay;
        return m;
    }

    public static int strain(Set<KeyRisk> risks) {
        int s = 0;
        for (KeyRisk r : risks) s += r.strain();
        return s;
    }

    public static int bits(Set<KeyRisk> risks) {
        int b = 0;
        for (KeyRisk r : risks) b |= 1 << r.ordinal();
        return b;
    }

    public static Set<KeyRisk> of(int bits) {
        Set<KeyRisk> s = EnumSet.noneOf(KeyRisk.class);
        for (KeyRisk r : values()) if ((bits & (1 << r.ordinal())) != 0) s.add(r);
        return s;
    }

    public static boolean has(int bits, KeyRisk r) {
        return (bits & (1 << r.ordinal())) != 0;
    }

    /**
     * The risks a key dropped at {@code tier} rolls: three chances, each likelier as tiers climb (a tier 1 key carries
     * about one in three, a tier 10 key about two), never the same one twice.
     */
    public static Set<KeyRisk> roll(long seed, int tier) {
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, 0x415C_7E11L + tier));
        double chance = Math.min(0.8, 0.1 + 0.06 * Math.max(0, tier - 1));
        Set<KeyRisk> out = EnumSet.noneOf(KeyRisk.class);
        for (int i = 0; i < 3; i++) if (rng.nextDouble() < chance) add(out, rng);
        return out;
    }

    /** One more risk, of those not already there (none past {@link #MAX}); false if none was added. */
    public static boolean add(Set<KeyRisk> risks, SeededRandom rng) {
        if (risks.size() >= MAX) return false;
        List<KeyRisk> left = new ArrayList<>();
        for (KeyRisk r : values()) if (!risks.contains(r)) left.add(r);
        if (left.isEmpty()) return false;
        risks.add(left.get(rng.nextInt(left.size())));
        return true;
    }

    /** As many risks as before (at least one), rolled afresh. */
    public static Set<KeyRisk> reroll(Set<KeyRisk> risks, SeededRandom rng) {
        Set<KeyRisk> out = EnumSet.noneOf(KeyRisk.class);
        int n = Math.max(1, risks.size());
        while (out.size() < n && add(out, rng)) {}
        return out;
    }
}
