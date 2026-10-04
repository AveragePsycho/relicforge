package com.jams.relicforge.core.fusion;

import java.util.Locale;

/** How a forging attempt ends. Each failure has the smell the book gives it. */
public enum ForgeOutcome {
    SUCCESS("clean ozone", true),
    /** Dial above the tolerance window. */
    OVER_INFUSED("burnt rubber", false),
    /** Dial below the tolerance window. */
    UNDER_INFUSED("manure", false),
    /** Element conflicts outweigh synergies. */
    UNSTABLE("asparagus pee", false),
    /** Inputs span too many tiers to bind. */
    DESTABILIZED("body odor", false),
    /** Promotion to Fabled or Mythic without enough synergy to hold the new rune together. */
    PARTIAL_FORMATION("rancid dairy", false);

    public final String smell;
    public final boolean success;

    ForgeOutcome(String smell, boolean success) {
        this.smell = smell;
        this.success = success;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
