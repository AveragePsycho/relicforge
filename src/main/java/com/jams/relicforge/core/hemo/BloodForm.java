package com.jams.relicforge.core.hemo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The shapes a bloodshaping cast pulls your blood into (rf454), picked on the relic's panel page. Lash and
 * Lance from Rare; Shards and Ward join at Fabled ({@link #unlocked}).
 */
public enum BloodForm {
    /** A whip of blood along your aim: everything in the line is struck and hauled a little toward you. */
    LASH(7, 0.9, 1, false),
    /** A spear of blood flung along your aim: the first creature takes it hard, and it runs on through two more. */
    LANCE(24, 1.25, 3, false),
    /** A fan of five blood darts: each strikes the first creature in its path for a third of a hit. */
    SHARDS(16, 0.35, 5, true),
    /** A shell of blood over you: absorption worth what the cast cost, and it bursts on the next creature that strikes you. */
    WARD(0, 0, 0, true);

    /** How far it reaches, in blocks (0: on yourself). */
    public final double reach;
    /** Its share of a relic hit, per creature (per dart for Shards). */
    public final double share;
    /** Creatures one cast can strike (darts for Shards). */
    public final int hits;
    /** Only from Fabled up. */
    public final boolean fabled;

    BloodForm(double reach, double share, int hits, boolean fabled) {
        this.reach = reach;
        this.share = share;
        this.hits = hits;
        this.fabled = fabled;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static BloodForm of(String id) {
        for (BloodForm f : values()) if (f.id().equals(id)) return f;
        return LANCE;
    }

    /** The forms a relic of tier {@code tier} (rarity ordinal) can take. */
    public static List<BloodForm> unlocked(int tier) {
        List<BloodForm> out = new ArrayList<>();
        for (BloodForm f : values()) if (!f.fabled || tier >= 3) out.add(f);
        return out;
    }

    /** Shards' darts fan out this far either side of the aim, in degrees. */
    public static final double SHARD_FAN = 24;
    /** Ward: absorption per point of blood paid, and how long it holds (ticks). */
    public static final double WARD_PER_BLOOD = 1.5;
    public static final int WARD_TICKS = 200;
    /** Lash: how hard what it strikes is hauled toward you. */
    public static final double LASH_HAUL = 0.8;
    /** Mutated (Facsimile blood): the form it turns into hits this much harder. */
    public static final double MUTATE_POWER = 1.2;

    public String langKey() {
        return "hemo.relicforge.form." + id();
    }
}
