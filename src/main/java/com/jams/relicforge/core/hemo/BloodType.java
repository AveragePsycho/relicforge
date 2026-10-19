package com.jams.relicforge.core.hemo;

import java.util.Locale;

/**
 * What kind of blood a hemomancer holds (rf444). Every creature that bleeds bleeds one of these, its
 * pools are that colour, and a blood form cast with it carries its rider ({@link #rider}). Creatures
 * that don't bleed (the undead, golems, blazes, slimes, vexes) leave nothing.
 */
public enum BloodType {
    /** Anything ordinary: a cast with it gives back a share of what it deals as health. */
    RED(0x8E0A12, "drink"),
    /** A blighted creature's: what the form hits passes it on to the creature nearest it. */
    BLIGHT(0x6B7A1E, "spread"),
    /** A Facsimile's: the form turns into another of your forms, and hits harder. */
    FACSIMILE(0xB04A8C, "mutate"),
    /** The End's (endermen, shulkers, anything there): what the form hits is dragged to you. */
    ENDER(0x5A1E7A, "drag"),
    /** The Nether's (and anything fire can't hurt): what the form hits burns. */
    NETHER(0xD4430E, "burn"),
    /** Sea creatures': what the form hits is slowed. */
    BRINE(0x2E5E7E, "chill");

    private final int rgb;
    private final String rider;

    BloodType(int rgb, String rider) {
        this.rgb = rgb;
        this.rider = rider;
    }

    public int rgb() {
        return rgb;
    }

    /** What a blood form cast with this blood does besides its hit (lang {@code hemo.relicforge.rider.<rider>}). */
    public String rider() {
        return rider;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The type named {@code id}, or {@link #RED} for anything unknown. */
    public static BloodType of(String id) {
        for (BloodType t : values()) if (t.id().equals(id)) return t;
        return RED;
    }

    /** {@link #of}, or null for anything unknown. */
    public static BloodType orNull(String id) {
        for (BloodType t : values()) if (t.id().equals(id)) return t;
        return null;
    }

    /** Lang key of its name. */
    public String langKey() {
        return "hemo.relicforge.blood." + id();
    }
}
