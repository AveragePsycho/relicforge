package com.jams.relicforge.core.grove;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Grove plant grows into and does once it stands (the Grove rite, core.rite.GroveRite). Four come from the
 * green world (thorn, mend, spitter, ward); the rest are wild seeds found where they grow ({@link WildSeeds}): a
 * cactus in the desert, a hum-lily in the Backrooms, a chitin bloom off the Blight. Pure numbers: the plant entity
 * (grove.GrovePlant) reads them, explanations quote them.
 *
 * @param id       the species id (lang {@code grove.relicforge.species.<id>})
 * @param role     what it does: {@link #WALL}, {@link #HEAL}, {@link #SHOOT}, {@link #WARD}, {@link #AURA} or {@link #BURST}
 * @param radius   how far it reaches, in blocks (a wall's is its contact reach)
 * @param interval ticks between its acts
 * @param share    how hard: a share of the relic's hit for damage, of the target's most health for healing
 * @param effect   what else it does to whoever it reaches ("" for nothing more): slow, poison, blind, burn, root,
 *                 pull, blink, reveal, drain
 */
public record Species(String id, String role, double radius, int interval, double share, String effect) {
    public static final String WALL = "wall", HEAL = "heal", SHOOT = "shoot", WARD = "ward", AURA = "aura", BURST = "burst";

    private static final Map<String, Species> ALL = new LinkedHashMap<>();

    /** A wall of brambles: it bars the way, and whatever pushes into it is cut and slowed. */
    public static final Species THORN = add("thorn", WALL, 0.8, 10, 0.25, "slow");
    /** A healing tree: mends you and your allies near it. */
    public static final Species MEND = add("mend", HEAL, 6, 60, 0.05, "");
    /** A spitting pod: spits hard seeds at the nearest foe in reach. */
    public static final Species SPITTER = add("spitter", SHOOT, 12, 30, 0.45, "");
    /** A ward oak: you and your allies under it shrug off blows, and foes' arrows and bolts stop in its crown. */
    public static final Species WARD_OAK = add("ward", WARD, 6, 40, 0, "");
    /** Desert: a needle cactus that bursts with spines when a foe comes close. */
    public static final Species CACTUS = add("cactus", BURST, 3, 40, 0.4, "");
    /** Snow: a rimebloom that chills and slows every foe around it. */
    public static final Species FROST = add("frost", AURA, 5, 20, 0, "slow");
    /** Jungle: a strangler vine that roots whatever comes close. */
    public static final Species SNARE = add("snare", BURST, 3, 60, 0.1, "root");
    /** Swamp: a bog lily breathing poison on foes near it. */
    public static final Species BOG = add("bog", AURA, 4, 40, 0, "poison");
    /** Mushroom and dark woods: a puffcap that blinds whoever comes close. */
    public static final Species SPORE = add("spore", BURST, 3, 120, 0.05, "blind");
    /** Sea and river: tidekelp that drags foes in towards it. */
    public static final Species KELP = add("kelp", AURA, 8, 20, 0, "pull");
    /** The Nether: an emberroot that sets foes near it alight. */
    public static final Species EMBER = add("ember", AURA, 4, 40, 0, "burn");
    /** The End: a chorus spire that blinks away whatever touches it. */
    public static final Species CHORUS = add("chorus", BURST, 2.5, 50, 0.15, "blink");
    /** The Backrooms: a hum-lily whose light shows every foe around it through walls. */
    public static final Species LAMP = add("lamp", AURA, 16, 40, 0, "reveal");
    /** The Blight: a chitin bloom that drinks from foes near it and feeds what it took to your allies. */
    public static final Species CHITIN = add("chitin", AURA, 5, 40, 0.12, "drain");

    /** The four of the green world, in order (the ones a relic may start with). */
    public static final List<Species> GREEN = List.of(THORN, MEND, SPITTER, WARD_OAK);

    private static Species add(String id, String role, double radius, int interval, double share, String effect) {
        Species s = new Species(id, role, radius, interval, share, effect);
        ALL.put(id, s);
        return s;
    }

    /** The species with this id, or the thorn for one this version doesn't know (a seed from a newer pack). */
    public static Species of(String id) {
        return ALL.getOrDefault(id, THORN);
    }

    public static boolean known(String id) {
        return ALL.containsKey(id);
    }

    public static List<Species> all() {
        return List.copyOf(ALL.values());
    }

    /** Whether it hurts what it reaches (its numbers then read as a share of the relic's hit). */
    public boolean harms() {
        return share > 0 && !role.equals(HEAL);
    }

    /** Whether it stands in the way: walls are solid, everything else can be walked through. */
    public boolean solid() {
        return role.equals(WALL);
    }
}
