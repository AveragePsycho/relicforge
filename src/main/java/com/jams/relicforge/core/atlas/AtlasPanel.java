package com.jams.relicforge.core.atlas;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * An Atlas relic's page on its relic panel (the G key): the map itself (the regions charted round you, your marks and
 * the creatures charted on it), what a cast does, the ink new marks are drawn in, and each mark to put the pen on or rub
 * out. Pure: the runtime (atlas.AtlasService) says where the bearer is and what is charted, and carries out the click.
 */
public final class AtlasPanel {
    private AtlasPanel() {}

    public static final String PAGE = "atlas";
    public static final String ORDER = "order", INK = "ink", PICK = "pick_", ERASE = "erase_", CREATURE = "creature_";
    /** Regions drawn each way from the bearer's on the map. */
    public static final int REACH = 10;
    /** The map's marks: a landmark, the one the pen rests on, one with a trap set, a charted creature. */
    public static final int MARK = 0, PEN = 1, TRAPPED = 2, CREATURE_MARK = 3;
    private static final int MUTED = 0x8A8070, INKY = 0x6F8FC0;

    /**
     * Where the bearer stands and what the world knows that the stack doesn't.
     *
     * @param charted   for each region in the square {@link #REACH} round theirs, row by row (north first), whether it's charted
     * @param creatures creatures charted by the charted payload that are still on the map, nearest first
     */
    public record View(String dimension, double x, double z, float yaw, boolean[] charted, List<Creature> creatures) {}

    /** A creature on the map: its UUID, its name's lang key (or a literal name), and where it is. */
    public record Creature(String uuid, Map<String, Object> name, double x, double z, int secondsLeft) {}

    public static Page page(AtlasSpec spec, AtlasMap map, View v, long now) {
        List<Widget> col = new ArrayList<>();
        int cap = spec.capacity(map.charted());
        col.add(Widgets.preview("map", mapData(map, v, now), 96));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.atlas.charted", map.charted(), map.marks().size(), cap), MUTED)));

        // What a cast does to the mark the pen rests on.
        boolean creature = map.selectedCreature() != null;
        List<Map<String, Object>> orders = new ArrayList<>();
        for (String o : spec.orders()) {
            Map<String, Object> opt = Widgets.option(o, Txt.of("panel.relicforge.atlas.order." + o));
            if (creature && !spec.creatureOrders().contains(o)) opt.put("enabled", false);
            orders.add(opt);
        }
        String order = spec.orders().contains(map.order()) ? map.order() : AtlasMap.STORM;
        col.add(Widgets.choice(ORDER, Txt.of("panel.relicforge.atlas.orders"), orders, order, true));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.atlas.does." + order), MUTED)));

        List<String> inks = map.usableInks();
        if (inks.size() > 1) {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (String i : inks) opts.add(Widgets.option(i, Txt.colored(Txt.of("panel.relicforge.atlas.ink." + i), inkColour(i))));
            col.add(Widgets.cycle(INK, Txt.of("panel.relicforge.atlas.inks"), opts, inks.contains(map.ink()) ? map.ink() : AtlasMap.PLAIN, true));
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.atlas.ink_does." + map.ink()), MUTED)));
        } else {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.atlas.no_inks"), MUTED)));
        }

        col.add(Widgets.heading(Txt.of("panel.relicforge.atlas.marks")));
        if (map.marks().isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.atlas.none"), MUTED)));
        for (AtlasMap.Landmark l : map.marks()) {
            boolean pen = map.selected().equals("m:" + l.id());
            Map<String, Object> where = l.dimension().equals(v.dimension())
                    ? Txt.of("panel.relicforge.atlas.away", (int) Math.round(Math.hypot(l.x() + 0.5 - v.x(), l.z() + 0.5 - v.z())),
                    Txt.of("panel.relicforge.atlas.dir." + compass(l.x() + 0.5 - v.x(), l.z() + 0.5 - v.z())))
                    : Txt.of("panel.relicforge.atlas.elsewhere");
            Map<String, Object> label = Txt.of("panel.relicforge.atlas.mark", biome(l.biome()), where);
            if (l.trapped(now)) label = Txt.of("panel.relicforge.atlas.trapped", label, (int) Math.ceil((l.trapUntil() - now) / 1200.0));
            Widget pick = Widgets.button(PICK + l.id(), Txt.colored(label, inkColour(l.ink())), !pen);
            if (pen) pick = pick.with("style", "primary");
            col.add(Widgets.row(new double[] {5, 1}, pick,
                    Widgets.button(ERASE + l.id(), Txt.of("panel.relicforge.atlas.erase"), true).with("style", "danger").with("confirm", true)));
        }

        if (!v.creatures().isEmpty()) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.atlas.creatures")));
            for (int i = 0; i < v.creatures().size(); i++) {
                Creature c = v.creatures().get(i);
                boolean pen = map.selected().equals("c:" + c.uuid());
                Widget pick = Widgets.button(CREATURE + i, Txt.of("panel.relicforge.atlas.creature", c.name(),
                        (int) Math.round(Math.hypot(c.x() - v.x(), c.z() - v.z())), Txt.of("panel.relicforge.atlas.dir." + compass(c.x() - v.x(), c.z() - v.z())),
                        c.secondsLeft()), !pen);
                col.add(pen ? pick.with("style", "primary") : pick);
            }
        }
        return new Page(PAGE, Txt.of("panel.relicforge.atlas"), Widgets.column(col));
    }

    /**
     * The map drawn by the panel's "map" preview: {@code reach|charted bits as hex|marks}, the marks as
     * {@code dx,dz,kind} in regions from the bearer's (beyond the edge, drawn on it), separated by ';', and the bearer's
     * facing last ({@code |yaw}).
     */
    public static String mapData(AtlasMap map, View v, long now) {
        StringBuilder bits = new StringBuilder();
        int side = 2 * REACH + 1;
        for (int i = 0; i < side * side; i += 4) {
            int nibble = 0;
            for (int b = 0; b < 4; b++) if (i + b < side * side && i + b < v.charted().length && v.charted()[i + b]) nibble |= 8 >> b;
            bits.append(Integer.toHexString(nibble));
        }
        List<String> marks = new ArrayList<>();
        double rx = Math.floor(v.x() / AtlasSpec.REGION), rz = Math.floor(v.z() / AtlasSpec.REGION);
        for (AtlasMap.Landmark l : map.marks()) {
            if (!l.dimension().equals(v.dimension())) continue;
            int kind = map.selected().equals("m:" + l.id()) ? PEN : l.trapped(now) ? TRAPPED : MARK;
            marks.add(cells(l.x() + 0.5, v.x()) + "," + cells(l.z() + 0.5, v.z()) + "," + kind);
        }
        for (Creature c : v.creatures()) marks.add(cells(c.x(), v.x()) + "," + cells(c.z(), v.z()) + "," + CREATURE_MARK);
        return REACH + "|" + bits + "|" + String.join(";", marks) + "|" + Math.round(v.yaw());
    }

    /** How many regions (with a fraction) {@code at} lies from the bearer, centred on the bearer's own region. */
    private static String cells(double at, double from) {
        double origin = (Math.floor(from / AtlasSpec.REGION) + 0.5) * AtlasSpec.REGION;
        return Txt.number(Math.round((at - origin) / AtlasSpec.REGION * 100) / 100.0);
    }

    /** "n", "ne"... from a step east (+x) and south (+z). */
    public static String compass(double dx, double dz) {
        if (dx * dx + dz * dz < 4) return "here";
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        if (deg < 0) deg += 360;
        String[] eight = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
        return eight[(int) Math.round(deg / 45) % 8];
    }

    /** A biome's name by its vanilla-style lang key ("biome.minecraft.plains"). */
    public static Map<String, Object> biome(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) return Txt.of("panel.relicforge.atlas.somewhere");
        return Txt.of("biome." + id.substring(0, colon) + "." + id.substring(colon + 1));
    }

    public static int inkColour(String ink) {
        return switch (ink) {
            case AtlasMap.RUIN -> 0xC8A060;
            case AtlasMap.LIMINAL -> 0xE0D070;
            case AtlasMap.BLIGHT -> 0xB060C0;
            default -> INKY;
        };
    }
}
