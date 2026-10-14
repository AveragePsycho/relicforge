package com.jams.relicforge.core.facsimile;

import java.util.Locale;

/**
 * Which kind of Sunken Facsimile a body is grown as (Abyss step 3). In the overworld every one is a {@link #FISH} (a fish or
 * an eel, as since rf55); the Abyss grows the others too, all from the sea part pool:
 * <ul>
 *   <li>{@link #BELL}: a jellyfish: a bell of a torso with someone's arms and legs trailing under it among stinging
 *       tendrils, a face hanging upside down in the middle. Drifts; stings what touches it; lights up once it has seen you.</li>
 *   <li>{@link #FRY}: a small fish, one face each, that swims in a school of four to eight.</li>
 *   <li>{@link #CRAWLER}: a crab: a shell, two pincers, legs; clings to the walls of things and to chains.</li>
 *   <li>{@link #ANGLER}: a fish with an angler's head and its lure, that hangs back in the dark and waits.</li>
 * </ul>
 */
public enum SeaForm {
    FISH, BELL, FRY, CRAWLER, ANGLER;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static SeaForm of(String id) {
        for (SeaForm f : values()) if (f.id().equals(id)) return f;
        return FISH;
    }

    /** How often each turns up in the Abyss, out of 100: fish and eels half the time, then bells, fry, crabs, anglers. */
    public int abyssWeight() {
        return switch (this) {
            case FISH -> 50;
            case BELL -> 20;
            case FRY -> 12;
            case CRAWLER -> 10;
            case ANGLER -> 8;
        };
    }

    /** A form for an Abyss spawn, by {@link #abyssWeight()}, from {@code r} in [0, 1). */
    public static SeaForm abyssRoll(double r) {
        int total = 0;
        for (SeaForm f : values()) total += f.abyssWeight();
        double at = r * total;
        for (SeaForm f : values()) {
            at -= f.abyssWeight();
            if (at < 0) return f;
        }
        return FISH;
    }

    /** How many fry swim in a school, at least and at most. */
    public static final int SCHOOL_MIN = 4, SCHOOL_MAX = 8;

    /** The plan a form is grown on, if it has its own (a bell's, a crab's); null: a fish's or an eel's. */
    public String plan() {
        return switch (this) {
            case BELL -> "bell";
            case CRAWLER -> "sea_crawler";
            case FRY, ANGLER -> "fish";
            default -> null;
        };
    }

    /** What a grown body is, by its plan and head (all the client can know: fry and anglers look like fish). */
    public static SeaForm ofBody(BodyGenome g) {
        if (g == null) return FISH;
        if ("bell".equals(g.plan())) return BELL;
        if ("sea_crawler".equals(g.plan())) return CRAWLER;
        return FISH;
    }
}
