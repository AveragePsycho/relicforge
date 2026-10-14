package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Works page of a works face's slate (Runeworks): what the face is, whether its module has formed and why not,
 * what it's doing or why it's stalled, its buffers, Mana, heat and pace.
 */
public final class WorksPanel {
    private WorksPanel() {}

    public static final String PAGE = "works";
    private static final int GOOD = 0x9CCB7A, BAD = 0xFF6B5E, MUTED = 0x8A8070, MANA = 0x7FA8D8, HEAT = 0xE08A3C;

    /**
     * A works face as it stands.
     *
     * @param kind     the module, for a keystone (null for a port or groove)
     * @param status   a lang key: a shape problem (works.relicforge.problem.*) or what it's doing (works.relicforge.status.*)
     * @param size     its shape's size (0 when not formed)
     * @param tier     0 Crude to 2 Resonant (-1 when not formed)
     * @param perMinute items worked in the last minute
     * @param ports    ports its tier allows
     * @param tanks    the fluids it holds
     * @param notes    anything else worth a line: its focus's bend, its neighbours, a Cauldron's purifier, warmth
     */
    public record Status(Works.Role role, ModuleKind kind, String status, int size, int tier, double charge, double cap, int in, int out,
                         int heat, int perMinute, int ports, List<Tank> tanks, List<Map<String, Object>> notes) {}

    /** One tank: what's in it (null when empty), how much and how much it holds (mB), and its colour. */
    public record Tank(Map<String, Object> fluid, int amount, int cap, int colour) {}

    public static Page page(Status s) {
        List<Widget> col = new ArrayList<>();
        String what = s.kind() != null ? "works.relicforge.module." + s.kind().id : "works.relicforge.role." + s.role().name().toLowerCase(java.util.Locale.ROOT);
        col.add(Widgets.heading(Txt.of(what)));
        if (s.kind() != null) {
            boolean formed = s.tier() >= 0;
            col.add(Widgets.text(formed ? Txt.of("works.relicforge.formed", Txt.of("works.relicforge.tier." + s.tier()), (double) s.size())
                    : Txt.colored(Txt.of("works.relicforge.unformed"), BAD)));
            boolean problem = s.status().startsWith("works.relicforge.problem.");
            boolean ok = s.status().endsWith(".working") || s.status().endsWith(".anchoring");
            col.add(Widgets.text(Txt.colored(Txt.of(s.status()), problem ? BAD : ok ? GOOD : MUTED)));
            if (formed) {
                if (s.kind().handlesItems) {
                    col.add(Widgets.text(Txt.of("works.relicforge.buffers", (double) s.in(), (double) s.out(), (double) WorksRules.BUFFER)));
                    col.add(Widgets.text(Txt.of("works.relicforge.pace", (double) s.perMinute(),
                            Math.round(WorksRules.rate(s.kind(), s.size(), s.tier()) * 600) / 10.0)));
                    col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.ports", (double) s.ports()), MUTED)));
                }
                col.add(Widgets.gauge(Txt.of("works.relicforge.mana", Math.round(s.charge()), Math.round(s.cap())), s.charge(), Math.max(1, s.cap()), MANA));
                if (s.kind() == ModuleKind.KILN) {
                    col.add(Widgets.gauge(Txt.of("works.relicforge.heat", (double) (s.heat() / WorksRules.SMELT_HEAT)), s.heat(), WorksRules.MAX_HEAT, HEAT));
                }
                for (Tank t : s.tanks()) {
                    Map<String, Object> label = t.fluid() == null ? Txt.of("works.relicforge.tank_empty", (double) t.cap())
                            : Txt.of("works.relicforge.tank", t.fluid(), (double) t.amount(), (double) t.cap());
                    col.add(Widgets.gauge(label, t.amount(), Math.max(1, t.cap()), t.fluid() == null ? MUTED : t.colour()));
                }
                for (Map<String, Object> note : s.notes()) col.add(Widgets.text(Txt.colored(note, MUTED)));
            }
            col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.how." + s.kind().id), MUTED)));
        } else {
            col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.how." + s.role().name().toLowerCase(java.util.Locale.ROOT)), MUTED)));
        }
        return new Page(PAGE, Txt.of("works.relicforge.page"), Widgets.column(col));
    }
}
