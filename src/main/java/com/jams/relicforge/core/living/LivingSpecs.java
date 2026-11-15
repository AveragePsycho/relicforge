package com.jams.relicforge.core.living;

import com.jams.relicforge.core.living.PartSpec.Axis;
import com.jams.relicforge.core.living.PartSpec.Motion;
import com.jams.relicforge.core.visual.StationMove;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plan 01 (living blocks): every block whose parts move, by block id path. The pivots are the generators' own
 * coordinates (tools/gen_station_parts.py, tools/gen_station_cores.py), which write {@code block/<id>} without the parts,
 * {@code block/<id>__<part>} the part alone at rest, and {@code block/<id>__whole} both, for items and the guide.
 * Amplitudes are the plan's motion table. Phase A built the Kiln Bellows, the mill's wheel and the Water Wheel; phase B the rest.
 */
public final class LivingSpecs {
    private LivingSpecs() {}

    private static final Map<String, LivingSpec> SPECS = new LinkedHashMap<>();

    /** The Kiln Bellows' bag, cut in four pleats along it so each squashes to meet the board above it. */
    static final double[] BELLOWS_PLEATS = {4.5, 6.875, 9.25, 11.625, 14};
    /** The bellows board's hinge (the nozzle end, its underside), and how far it comes down. */
    static final double BELLOWS_HINGE_Y = 7, BELLOWS_HINGE_Z = 4, BELLOWS_SWING = 18, BELLOWS_BAG_Y = 3, BELLOWS_BAG_H = 4;

    /** The treadle's rock either side, and its pedal's tilt at rest (gen_station_parts.py) with the rod 10 px from the hinge. */
    public static final double TREADLE_ROCK = 12, TREADLE_TILT = 22.5, TREADLE_ROD_REACH = 10;
    /** The anvil head's drop under an ordinary blow, in pixels. */
    static final double ANVIL_DROP = 0.4;
    /** How far the quench hoist lets its hook down, in pixels (tools/gen_station_parts.py hides that much chain in the jib). */
    public static final double HOIST_DROP = 6;

    static {
        // The Kiln Bellows: a pump brings the board down 18 degrees about its hinge at the nozzle in 3 ticks, the bag
        // squashed with it, back over 14 ticks with one 3 degree swing past level.
        List<PartSpec> bellows = new ArrayList<>();
        bellows.add(PartSpec.impulse("kiln_bellows__board", 8, BELLOWS_HINGE_Y, BELLOWS_HINGE_Z, Axis.X, Motion.SWING,
                BELLOWS_SWING, 3, 14, 3 / BELLOWS_SWING, StationMove.PUMP));
        for (int i = 0; i < BELLOWS_PLEATS.length - 1; i++) {
            bellows.add(PartSpec.impulse("kiln_bellows__bag" + i, 8, BELLOWS_BAG_Y, 8, Axis.Y, Motion.SQUASH,
                    pleatSquash(i), 3, 14, 3 / BELLOWS_SWING, StationMove.PUMP));
        }
        add(new LivingSpec("kiln_bellows", bellows));
        // The mill's wheel (the Grindstone Mill itself and the Grinding Wheel part): runs while a smith grinds, 24 degrees
        // a tick, the front coming down towards the tool rest; up in 10 ticks, down in 40; sparks off the rim above half speed.
        add(new LivingSpec("grindstone_mill", List.of(PartSpec.run("grindstone_mill__wheel", 8, 9.5, 8, Axis.X, -24, 10, 40,
                StationMove.GRIND)), new LivingSpec.Emit(LivingSpec.Emit.Kind.RIM_SPARKS, 0, 5)).tiers());
        add(new LivingSpec("grinding_wheel", List.of(PartSpec.run("grinding_wheel__wheel", 8, 9.5, 8, Axis.X, -24, 10, 40,
                StationMove.GRIND)), new LivingSpec.Emit(LivingSpec.Emit.Kind.RIM_SPARKS, 0, 6.5)));
        // The Water Wheel: 1.5 degrees a tick all day while water touches it, still when dry.
        add(new LivingSpec("water_wheel", List.of(PartSpec.idle("water_wheel__wheel", 8, 8, 8, Axis.Z, 1.5, 40, 60, true)),
                new LivingSpec.Emit(LivingSpec.Emit.Kind.DRIPS, 0, 8)));

        // ---- phase B: the rest of the motion table ----
        // The Treadle: the pedal rocks 12 degrees either side of its hinge once a second while any foot-driven work
        // runs, the pitman rod riding up and down with its far end; level again 10 ticks after the work stops.
        StationMove[] foot = {StationMove.GRIND, StationMove.TURN, StationMove.STITCH, StationMove.TREAD};
        add(new LivingSpec("treadle", List.of(
                PartSpec.rock("treadle__pedal", 8, 2.5, 3, Axis.X, Motion.SWING, TREADLE_ROCK, 20, 6, 10, foot),
                PartSpec.rock("treadle__rod", 8, 2.5, 3, Axis.Y, Motion.SLIDE, -treadleRodTravel(), 20, 6, 10, foot))));
        // The Flywheel: the heaviest thing in the room: 18 degrees a tick, 20 ticks to spin up, 60 to run down.
        add(new LivingSpec("flywheel", List.of(PartSpec.run("flywheel__wheel", 8, 8.75, 8, Axis.Z, 18, 20, 60,
                StationMove.GRIND, StationMove.TURN))));
        // The Lathe: the spindle and the work between the centres, 30 degrees a tick, a curl of wood every 3 ticks at speed.
        add(new LivingSpec("lathe", List.of(PartSpec.run("lathe__spindle", 8, 13, 8, Axis.X, 30, 6, 25, StationMove.TURN)),
                LivingSpec.Emit.shavings(0, 8, 12.75, 7.1)).tiers());
        // The anvil's head (the Forge Anvil's and the Anvil Bed's face): drops 0.4 px under a blow, 0.6 under a perfect
        // one, and settles in 6 ticks on a snappy spring. A miss only glances.
        PartSpec head = PartSpec.impulse("forge_anvil__head", 8, 10.5, 8, Axis.Y, Motion.SLIDE, -ANVIL_DROP, 1, 6, 0.15,
                        StationMove.STRIKE_PERFECT, StationMove.STRIKE_GOOD, StationMove.STRIKE_MISS)
                .gain(StationMove.STRIKE_PERFECT, 1.5).gain(StationMove.STRIKE_MISS, 0.5);
        add(new LivingSpec("forge_anvil", List.of(head)).tiers());
        add(new LivingSpec("anvil_bed", List.of(head.model("anvil_bed__head"))));
        // The Quench Hoist: the hook and its chain let down 6 px over 8 ticks while the work is dipped, held there while
        // dip beats come, up again over 12 (at once when the work is done).
        add(new LivingSpec("quench_hoist", List.of(PartSpec.hold("quench_hoist__hook", 8, 0, 3, Axis.Y, Motion.SLIDE, -HOIST_DROP,
                8, 12, StationMove.DIP).stopsOn(StationMove.FINISH))));
        // The Balance Beam: each file stroke tips it up to 6 degrees to a random side; it comes level over 30 ticks
        // with two swings (a balance, not a hinge).
        add(new LivingSpec("balance_beam", List.of(PartSpec.impulse("balance_beam__beam", 8, 14, 8, Axis.Z, Motion.SWING, 6,
                3, 30, 0.4, StationMove.FILE).anySide())).tiers());
        // The needle of the Stitching Frame and the beater of the Frame Loom: down 1.5 px and back on each stitch, 8 ticks.
        add(new LivingSpec("stitching_frame", List.of(PartSpec.impulse("stitching_frame__needle", 8, 9, 7.5, Axis.Y, Motion.SLIDE,
                -1.5, 3, 5, 0.12, StationMove.STITCH))).tiers());
        add(new LivingSpec("frame_loom", List.of(PartSpec.impulse("frame_loom__beater", 8, 9.5, 8, Axis.Y, Motion.SLIDE,
                -1.5, 3, 5, 0.12, StationMove.STITCH))));
        // The Wire Ratchet: drum, wheel and crank click round 22.5 degrees a beat and stop on a snappy spring. The Draw
        // Plate has no wheel: its wire tugs a pixel out of the plate and springs back.
        add(new LivingSpec("wire_ratchet", List.of(PartSpec.step("wire_ratchet__drum", 8, 8.5, 8, Axis.X, 22.5, 4, 0.12,
                StationMove.DRAW))));
        add(new LivingSpec("draw_plate", List.of(PartSpec.impulse("draw_plate__wire", 3.5, 10.5, 6.5, Axis.Z, Motion.SLIDE,
                -1, 1, 5, 0.12, StationMove.DRAW))));
        // The laps (Iron Lap, Felt Buff): flat discs about the upright, 20 degrees a tick, 30 ticks to run down.
        add(new LivingSpec("iron_lap", List.of(PartSpec.run("iron_lap__disc", 8, 7, 8, Axis.Y, 20, 8, 30, StationMove.FACET))));
        add(new LivingSpec("felt_buff", List.of(PartSpec.run("felt_buff__disc", 8, 7, 8, Axis.Y, 20, 8, 30, StationMove.FACET))));
        // The Resonance Altar: its rings turn 45 degrees about the upright with each ring of the work, on a heavy spring.
        add(new LivingSpec("resonance_altar", List.of(PartSpec.step("resonance_altar__rings", 8, 9.75, 8, Axis.Y, 45, 20, 0.08,
                StationMove.RING))).tiers());
        // The lab. The Mortar's pestle circles the bowl once a second, leaning 22.5 degrees, while someone grinds.
        add(new LivingSpec("mortar", List.of(PartSpec.run("mortar__pestle", 8, 9, 8, Axis.Y, 18, 10, 20, StationMove.LAB_GRIND))).tiers());
        // The Alembic and the Drip Cooler: a drop falls from the spout every 30 to 50 ticks, all day (nothing moves).
        add(new LivingSpec("alembic", List.of(), LivingSpec.Emit.spout(13, 7.9, 7)));
        add(new LivingSpec("drip_cooler", List.of(), LivingSpec.Emit.spout(8, 7.5, 1.15)));
    }

    /** How far the treadle's rod rides up and down: the pedal's far end, rocked about its tilted rest. */
    public static double treadleRodTravel() {
        return TREADLE_ROD_REACH * Math.cos(Math.toRadians(TREADLE_TILT)) * Math.sin(Math.toRadians(TREADLE_ROCK));
    }

    /** The share of height a bag pleat loses at full: what meets the board's underside over its middle. */
    static double pleatSquash(int i) {
        double mid = (BELLOWS_PLEATS[i] + BELLOWS_PLEATS[i + 1]) / 2;
        return (mid - BELLOWS_HINGE_Z) * Math.sin(Math.toRadians(BELLOWS_SWING)) / BELLOWS_BAG_H;
    }

    private static void add(LivingSpec spec) {
        SPECS.put(spec.block(), spec);
    }

    /** The spec for a block id path, or null if nothing on it moves. */
    public static LivingSpec of(String block) {
        return SPECS.get(block);
    }

    public static Collection<LivingSpec> all() {
        return SPECS.values();
    }

    /** Every part model to load (block/&lt;name&gt;), every tier's copy included. */
    public static List<String> models() {
        List<String> out = new ArrayList<>();
        for (LivingSpec s : SPECS.values()) out.addAll(s.models());
        return out;
    }
}
