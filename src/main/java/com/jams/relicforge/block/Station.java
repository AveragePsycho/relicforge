package com.jams.relicforge.block;

import com.jams.relicforge.core.workshop.Finish;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;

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
    SOUL_FONT(Stage.SOUL),
    /** rf750 step 2: the finishing stations, one for each {@link Finish} pass. */
    GRINDSTONE_MILL(Stage.FINISH),
    ARMOURERS_STAND(Stage.FINISH),
    BALANCE_BEAM(Stage.FINISH),
    /** rf753 step 3: the fitting stations, and the bench that joins fittings to a finished head. */
    LATHE(Stage.FIT),
    STITCHING_FRAME(Stage.FIT),
    FITTERS_BENCH(null);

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
        return this != SOUL_FONT && stage != Stage.FINISH && stage != Stage.FIT && this != FITTERS_BENCH;
    }

    /** rf750 step 2: the finishing pass this station gives, or null. */
    public Finish finish() {
        return switch (this) {
            case GRINDSTONE_MILL -> Finish.EDGE;
            case ARMOURERS_STAND -> Finish.ARMOR;
            case BALANCE_BEAM -> Finish.BLUNT;
            default -> null;
        };
    }

    /** The station for a finishing pass. */
    public static Station of(Finish f) {
        for (Station s : values()) if (s.finish() == f && f != null) return s;
        return GRINDSTONE_MILL;
    }

    /** Whether this station runs {@code w}'s next stage (a finishing station only its own pass). */
    public boolean runs(WorkState w, Stage next) {
        return next != null && stage == next && (next != Stage.FINISH || finish() == w.finish());
    }

    /** The station {@code w} goes to for {@code next} (the trough once there's nothing left). */
    public static Station next(WorkState w, Stage next) {
        if (next == null) return QUENCH_TROUGH;
        if (next == Stage.FINISH) return of(w.finish());
        return of(next);
    }

    public static Station of(Stage stage) {
        for (Station s : values()) if (s.stage == stage) return s;
        return HEARTH;
    }
}
