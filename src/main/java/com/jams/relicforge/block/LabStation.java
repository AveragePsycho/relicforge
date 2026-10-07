package com.jams.relicforge.block;

import com.jams.relicforge.core.alchemy.AlchemyStage;

import java.util.Locale;

/**
 * The alchemy lab's blocks (rf113), and the stage each one runs. The Athanor starts the brew; a brew of two or more
 * elements also needs the forge's Resonance Altar within reach.
 */
public enum LabStation {
    ATHANOR(null),
    MORTAR(AlchemyStage.GRIND),
    CRUCIBLE(AlchemyStage.STEEP),
    ALEMBIC(AlchemyStage.DISTIL),
    SEALING_BENCH(AlchemyStage.SEAL);

    public final AlchemyStage stage;

    LabStation(AlchemyStage stage) {
        this.stage = stage;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The block for a stage; null for the Resonance Altar's (a forge block). */
    public static LabStation of(AlchemyStage stage) {
        for (LabStation s : values()) if (s.stage == stage) return s;
        return null;
    }

    /** The translation key of the block that runs {@code stage}. */
    public static String blockKey(AlchemyStage stage) {
        LabStation s = of(stage);
        return "block.relicforge." + (s == null ? Station.RESONANCE_ALTAR.id() : s.id());
    }
}
