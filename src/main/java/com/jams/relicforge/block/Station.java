package com.jams.relicforge.block;

import com.jams.relicforge.core.workshop.Finish;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;

import java.util.Locale;

/** The blocks of a forge workshop, and the stage each one runs. The Hearth starts an old-path work. */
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
    FITTERS_BENCH(null),
    /** Relic forging rework step 2: the Jeweller's Bench, where a relic is faceted (and a gem cut). */
    JEWELLERS_BENCH(Stage.FACET),
    /** Forging rework step 4: the Inlay Bench, the Inscription Table moved, for every work cast at the Casting Forge. */
    INLAY_BENCH(Stage.INSCRIBE),
    /** Forging rework step 4: the Wire Bench, where wire is drawn through dies (its own game, no workpiece stage). */
    WIRE_BENCH(null);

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
        return this != SOUL_FONT && stage != Stage.FINISH && stage != Stage.FIT && this != FITTERS_BENCH
                && this != JEWELLERS_BENCH && this != INLAY_BENCH && this != WIRE_BENCH;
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
        if (next == null || stage != next) return false;
        if (next == Stage.FINISH) return finish() == w.finish();
        // The Inlay Bench inscribes every work cast at the Casting Forge; the old table only works begun before.
        if (next == Stage.INSCRIBE) return (this == INLAY_BENCH) == inlaid(w);
        return true;
    }

    /** Whether {@code w} is inscribed at the Inlay Bench (a gear or relic cast) rather than the old Inscription Table. */
    public static boolean inlaid(WorkState w) {
        return w.cast() || w.relicCast();
    }

    /** The station {@code w} goes to for {@code next} (the trough once there's nothing left). */
    public static Station next(WorkState w, Stage next) {
        if (next == null) return QUENCH_TROUGH;
        if (next == Stage.FINISH) return of(w.finish());
        if (next == Stage.INSCRIBE && inlaid(w)) return INLAY_BENCH;
        return of(next);
    }

    public static Station of(Stage stage) {
        for (Station s : values()) if (s.stage == stage) return s;
        return HEARTH;
    }
}
