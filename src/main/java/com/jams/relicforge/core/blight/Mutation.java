package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A blighted creature's mutations. Each one is seen before it's felt: its growth or distortion is the tell
 * (project files blight/blight-visual-identity.md, "Mutations read as motifs"). Rolled from the creature's seed so
 * the client and server agree and a reload changes nothing.
 */
public enum Mutation {
    /** A crown of spines: knows where you are through walls. */
    CROWN,
    /** Comb crust: armour, regrown by its lit resin cells. */
    COMB,
    /** Resin nodules: spits resin that slows and burns. */
    RESIN,
    /** A limb hovering on filaments: it shoots out along its threads. */
    REACH,
    /** Budding: splits into its buds. */
    BUDDING,
    /** An exposed core: a weak point that pulses hive light. */
    CORE,
    /** Heavy threads: tethers, and a faster alarm. */
    TETHER,
    /** A chitin bloom round the core: a frontal guard. */
    BLOOM;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * {@code count} different mutations (all of them once count passes the pool; later strain makes them stronger
     * rather than adding repeats).
     */
    public static List<Mutation> roll(long seed, int count) {
        List<Mutation> pool = new ArrayList<>(List.of(values()));
        List<Mutation> out = new ArrayList<>();
        SeededRandom rng = new SeededRandom(seed ^ 0x6A09E667F3BCC909L);
        while (out.size() < count && !pool.isEmpty()) out.add(pool.remove(rng.nextInt(pool.size())));
        return out;
    }
}
