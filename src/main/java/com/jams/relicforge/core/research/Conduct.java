package com.jams.relicforge.core.research;

import java.util.Locale;

/**
 * Research (rf398, R9A): what some titles ask you to keep to. While you keep it the title's boon is awake; break it and
 * the boon sleeps until you keep it again. The quirk stays either way, and the title itself is never lost.
 */
public enum Conduct {
    /** No armour worn. */
    UNARMOURED,
    /** Nothing in the main hand. */
    BARE_HANDED,
    /** No relics slotted in the Spatial Core. */
    BARE_CORE,
    /** Above 80% health. */
    UNTOUCHED;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String langKey() {
        return "research.relicforge.conduct." + id();
    }

    public static Conduct byId(String id) {
        for (Conduct c : values()) if (c.id().equals(id)) return c;
        return null;
    }

    /** What the player is like right now, for every conduct at once. */
    public record State(int armourPieces, boolean handEmpty, int relicsSlotted, double healthFraction) {}

    public boolean kept(State s) {
        return switch (this) {
            case UNARMOURED -> s.armourPieces() == 0;
            case BARE_HANDED -> s.handEmpty();
            case BARE_CORE -> s.relicsSlotted() == 0;
            case UNTOUCHED -> s.healthFraction() >= 0.8;
        };
    }
}
