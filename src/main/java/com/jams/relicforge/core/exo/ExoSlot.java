package com.jams.relicforge.core.exo;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Locale;

/**
 * Where a module sits on the suit (the Exosuit, a cornerstone rite). A Rare suit is a partial one, chest, arms and legs;
 * Fabled opens the back and a shoulder, Mythic the other shoulder.
 */
public enum ExoSlot {
    CHEST(Rarity.RARE), ARMS(Rarity.RARE), LEGS(Rarity.RARE), BACK(Rarity.FABLED), SHOULDER_R(Rarity.FABLED), SHOULDER_L(Rarity.MYTHIC);

    /** The lowest rank of suit with this slot. */
    public final Rarity opens;

    ExoSlot(Rarity opens) {
        this.opens = opens;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ExoSlot byId(String id) {
        for (ExoSlot s : values()) if (s.id().equals(id)) return s;
        return null;
    }

    public boolean shoulder() {
        return this == SHOULDER_R || this == SHOULDER_L;
    }
}
