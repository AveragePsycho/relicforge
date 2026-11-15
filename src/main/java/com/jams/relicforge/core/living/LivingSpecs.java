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
 * Amplitudes are the plan's motion table. Phase A: the Kiln Bellows, the mill's wheel (station and part) and the Water Wheel.
 */
public final class LivingSpecs {
    private LivingSpecs() {}

    private static final Map<String, LivingSpec> SPECS = new LinkedHashMap<>();

    /** The Kiln Bellows' bag, cut in four pleats along it so each squashes to meet the board above it. */
    static final double[] BELLOWS_PLEATS = {4.5, 6.875, 9.25, 11.625, 14};
    /** The bellows board's hinge (the nozzle end, its underside), and how far it comes down. */
    static final double BELLOWS_HINGE_Y = 7, BELLOWS_HINGE_Z = 4, BELLOWS_SWING = 18, BELLOWS_BAG_Y = 3, BELLOWS_BAG_H = 4;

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
                StationMove.GRIND)), new LivingSpec.Emit(LivingSpec.Emit.Kind.RIM_SPARKS, 0, 5)));
        add(new LivingSpec("grinding_wheel", List.of(PartSpec.run("grinding_wheel__wheel", 8, 9.5, 8, Axis.X, -24, 10, 40,
                StationMove.GRIND)), new LivingSpec.Emit(LivingSpec.Emit.Kind.RIM_SPARKS, 0, 6.5)));
        // The Water Wheel: 1.5 degrees a tick all day while water touches it, still when dry.
        add(new LivingSpec("water_wheel", List.of(PartSpec.idle("water_wheel__wheel", 8, 8, 8, Axis.Z, 1.5, 40, 60, true)),
                new LivingSpec.Emit(LivingSpec.Emit.Kind.DRIPS, 0, 8)));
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

    /** Every part model to load (block/&lt;name&gt;). */
    public static List<String> models() {
        List<String> out = new ArrayList<>();
        for (LivingSpec s : SPECS.values()) for (PartSpec p : s.parts()) out.add(p.model());
        return out;
    }
}
