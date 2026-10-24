package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Locale;

/**
 * How well equipped a workshop is. Every station starts Crude (iron and stone) and is upgraded in
 * place: Tempered with diamond and relic shards, Resonant with netherite and 3 Rare shards. A
 * workshop works at the tier of its weakest block, which sets the top rarity it can make and how
 * forgiving its minigames are.
 */
public enum WorkshopTier {
    CRUDE(Rarity.UNCOMMON, 1.0),
    TEMPERED(Rarity.FABLED, 1.25),
    RESONANT(Rarity.MYTHIC, 1.5);

    /** The rarest thing this tier can forge. */
    public final Rarity maxRarity;
    /** How much wider the timing windows are than at Crude. */
    public final double window;

    WorkshopTier(Rarity maxRarity, double window) {
        this.maxRarity = maxRarity;
        this.window = window;
    }

    /** rf516: a Mythic relic work's window, narrower than Crude's. */
    public static final double MYTHIC_WINDOW = 0.85;

    /**
     * rf516: the window a relic work of rank {@code r} plays at: a better station widens nothing for Fabled work (it
     * plays at Crude's) and a Mythic plays narrower still; below Fabled, the tier's own.
     */
    public double window(Rarity r) {
        return r == Rarity.MYTHIC ? MYTHIC_WINDOW : r == Rarity.FABLED ? CRUDE.window : window;
    }

    public boolean makes(Rarity r) {
        return maxRarity.atLeast(r);
    }

    public Rarity cap(Rarity r) {
        return makes(r) ? r : maxRarity;
    }

    public WorkshopTier next() {
        return this == RESONANT ? RESONANT : values()[ordinal() + 1];
    }

    /** The lowest tier that makes {@code r}. */
    public static WorkshopTier forRarity(Rarity r) {
        for (WorkshopTier t : values()) if (t.makes(r)) return t;
        return RESONANT;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static WorkshopTier byId(String id) {
        for (WorkshopTier t : values()) if (t.id().equals(id)) return t;
        return CRUDE;
    }

    public static WorkshopTier byIndex(int i) {
        return values()[Math.max(0, Math.min(values().length - 1, i))];
    }
}
