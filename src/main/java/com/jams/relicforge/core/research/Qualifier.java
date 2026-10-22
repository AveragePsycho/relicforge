package com.jams.relicforge.core.research;

import java.util.Locale;
import java.util.Set;

/**
 * Research (rf398): a circumstance a deed was done under, and how much more notable it makes it. Each carries the tags
 * the lines of inquiry and the title themes match on. {@link Group} says what sort of thing it is: two or more BODY
 * qualifiers make a deed dangerous, a MANNER one (or an odd tool) makes it odd.
 */
public enum Qualifier {
    // Body: how close to death.
    LOW_HEALTH(Group.BODY, 1.6, "brink"),
    VERY_LOW_HEALTH(Group.BODY, 2.0, "brink"),
    HALF_HEART(Group.BODY, 2.5, "brink"),
    ON_FIRE(Group.BODY, 1.2, "fire"),
    POISONED(Group.BODY, 1.2, "poison"),
    DROWNING(Group.BODY, 1.4, "drowned"),
    STARVING(Group.BODY, 1.2, "hunger"),
    WITHERED(Group.BODY, 1.3, "wither"),
    FREEZING(Group.BODY, 1.3, "frost"),
    BLINDED(Group.BODY, 1.4, "blind"),
    // Kit: what you went in with.
    UNARMOURED(Group.KIT, 2.0, "unarmoured"),
    BARE_HANDED(Group.KIT, 1.8, "bare_hands"),
    ODD_TOOL(Group.KIT, 1.6, "odd_tool"),
    BARE_CORE(Group.KIT, 1.8, "bare_core"),
    // Odds.
    OUTNUMBERED(Group.ODDS, 1.5, "outnumbered"),
    SOLO(Group.ODDS, 1.4, "solo"),
    // Place.
    DARKNESS(Group.PLACE, 1.3, "dark"),
    UNDERWATER(Group.PLACE, 1.3, "drowned"),
    IN_LAVA(Group.PLACE, 1.8, "fire"),
    MID_AIR(Group.PLACE, 1.5, "heights"),
    HIGH_UP(Group.PLACE, 1.2, "heights"),
    DEEP_DOWN(Group.PLACE, 1.2, "deep"),
    FAR_AFIELD(Group.PLACE, 1.2, "wanderer"),
    IN_STORM(Group.PLACE, 1.2, "storm"),
    // Manner: how it ended.
    BY_FALL(Group.MANNER, 1.6, "heights"),
    // rf402: more ways it ended.
    ONE_BLOW(Group.MANNER, 1.4, "executioner"),
    MOUNTED(Group.MANNER, 1.3, "rider"),
    UNSEEN(Group.MANNER, 1.3, "shadow"),
    BY_HAZARD(Group.MANNER, 1.6, "hazard"),
    LONG_SHOT(Group.MANNER, 1.5, "marksman"),
    REFLECTED(Group.MANNER, 1.4, "reflect"),
    // Ledger: the contract's risks, at their own multipliers.
    NO_HEALING(Group.LEDGER, 1.4, "ledger"),
    ONE_LIFE(Group.LEDGER, 1.6, "ledger"),
    HUNTED(Group.LEDGER, 1.3, "ledger"),
    RUSHED(Group.LEDGER, 1.3, "ledger"),
    // Backrooms PvP (P8A): the killer of the one who struck you down, within three days.
    GRIEVANCE(Group.LEDGER, 1.5, "grievance");

    public enum Group { BODY, KIT, ODDS, PLACE, MANNER, LEDGER }

    public final Group group;
    public final double weight;
    public final String tag;

    Qualifier(Group group, double weight, String tag) {
        this.group = group;
        this.weight = weight;
        this.tag = tag;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** "research.relicforge.q.unarmoured": the words the write-up uses ("unarmoured"). */
    public String langKey() {
        return "research.relicforge.q." + id();
    }

    public static Qualifier byId(String id) {
        for (Qualifier q : values()) if (q.id().equals(id)) return q;
        return null;
    }

    /** Only the worst of the health ones counts (half a heart is also under 10% and under 20%). */
    public static Set<Qualifier> health(double fraction) {
        if (fraction <= 0.05) return Set.of(HALF_HEART);
        if (fraction <= 0.10) return Set.of(VERY_LOW_HEALTH);
        if (fraction <= 0.20) return Set.of(LOW_HEALTH);
        return Set.of();
    }
}
