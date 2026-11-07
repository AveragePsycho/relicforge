package com.jams.relicforge.block;

import com.jams.relicforge.core.workshop.Stage;

import java.util.Locale;

/** The six blocks of a forge workshop, and the stage each one runs. The Hearth starts the work. */
public enum Station {
    HEARTH(null),
    BELLOWS_FURNACE(Stage.HEAT),
    FORGE_ANVIL(Stage.SHAPE),
    RESONANCE_ALTAR(Stage.RESONANCE),
    INSCRIPTION_TABLE(Stage.INSCRIBE),
    QUENCH_TROUGH(Stage.QUENCH),
    /** rf750 (forging rework): the Soul Font, where a cast piece's sacrifice binds its rarity. */
    SOUL_FONT(Stage.SOUL);

    public final Stage stage;

    Station(Stage stage) {
        this.stage = stage;
    }

    /** The block id: relic_forge for the Hearth (worlds already have it), the station's name otherwise. */
    public String id() {
        return this == HEARTH ? "relic_forge" : name().toLowerCase(Locale.ROOT);
    }

    /** rf750: whether the old forging path (relics, modules, sundries, pre-rework works) runs a stage here. */
    public boolean oldPath() {
        return this != SOUL_FONT;
    }

    public static Station of(Stage stage) {
        for (Station s : values()) if (s.stage == stage) return s;
        return HEARTH;
    }
}
