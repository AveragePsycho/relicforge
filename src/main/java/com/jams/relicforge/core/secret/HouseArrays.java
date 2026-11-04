package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.TrapBlueprint;
import com.jams.relicforge.core.rune.TrapPlanner;

import java.util.List;

/**
 * The Research Floor's own rune arrays (Jams 2026-11-02: "hooked into the existing rune awling & writ system, not just
 * unique blocks"): real carvings, cut with the same planner as the world's wild traps and read with any awl, owned by
 * the House (rune.Inscription.HOUSE). Each part of the building carves its own sentence. Pure.
 */
public final class HouseArrays {
    private HouseArrays() {}

    /** What a carving does for the building, and the runes it's cut with (TrapBlueprint slot syntax). */
    public enum Role {
        /** A circuit in the floor: hears a signal and passes it on. */
        CIRCUIT(TrapBlueprint.Spot.FLOOR, List.of("hearing", "signal")),
        /** A band round a room: watches for people and tells the circuits. */
        BAND(TrapBlueprint.Spot.WALL, List.of("sight", "players", "signal")),
        /** Over a doorway: whoever passes under. */
        LINTEL(TrapBlueprint.Spot.WALL, List.of("sight", "players", "signal")),
        /** A cell's ring: a ward that slows whoever crosses it. */
        RING(TrapBlueprint.Spot.WALL, List.of("ward", "players", "slow")),
        /** A plate in the floor where nobody should walk: stepped on, it signals, and an awl is what finds it. */
        PLATE(TrapBlueprint.Spot.FLOOR, List.of("pressure", "signal", "hidden")),
        /** "A working lab": a Runeworks conduit groove on the House's Mana mains (core.secret.HouseMains). */
        CONDUIT(TrapBlueprint.Spot.WALL, List.of("conduit")),
        /** "A working lab" step 2: a boiler's keystone, a Runeworks Kiln (cell = which boiler). */
        KILN(TrapBlueprint.Spot.WALL, List.of("kiln"));

        public final TrapBlueprint.Spot spot;
        public final List<String> runes;

        Role(TrapBlueprint.Spot spot, List<String> runes) {
            this.spot = spot;
            this.runes = runes;
        }
    }

    /**
     * The words the House cuts in a cell's writ (rune.Writ, the writ language), read in order and over again from a
     * place turned on by the cell, so no two cells' writs read alike. Each is a glyph a Grand frame reads.
     */
    public static final List<String> CELL_WORDS = List.of("hush", "vessel", "weigh", "wait", "ring", "gate", "stow", "tally", "less",
            "shelf", "again", "over", "third", "hand", "skip", "end");

    /** "A working lab" step 3: the Runeworks module a production line's machine is, whose glyphs its writ is cut in. */
    public static com.jams.relicforge.core.rune.works.ModuleKind machine(String line) {
        return switch (line) {
            case "defender" -> com.jams.relicforge.core.rune.works.ModuleKind.MOULD;
            case "rune" -> com.jams.relicforge.core.rune.works.ModuleKind.ETCHER;
            // Step 4: the room machines (core.secret.LabWorks).
            case "beam" -> com.jams.relicforge.core.rune.works.ModuleKind.LODESTAR;
            case "press" -> com.jams.relicforge.core.rune.works.ModuleKind.PRESS;
            case "capacitor" -> com.jams.relicforge.core.rune.works.ModuleKind.CISTERN;
            case "typesetter" -> com.jams.relicforge.core.rune.works.ModuleKind.MILL;
            case "incubator" -> com.jams.relicforge.core.rune.works.ModuleKind.CAULDRON;
            case "attuner" -> com.jams.relicforge.core.rune.works.ModuleKind.RELIQUARY;
            case "test_rig" -> com.jams.relicforge.core.rune.works.ModuleKind.TENDER;
            default -> com.jams.relicforge.core.rune.works.ModuleKind.STILL;
        };
    }

    /** The carving for {@code role}, laid out from {@code seed} (a position's), or null if the runes won't fit a slate. */
    public static TrapPlanner.Carving plan(Role role, RuneBook book, long seed) {
        return TrapPlanner.plan(new TrapBlueprint.Part(role.spot, role.runes), book, 0, null, new SeededRandom(seed));
    }
}
