package com.jams.relicforge.core.barrier;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Barrier Arts relic's page on its relic panel (the G key): the chain its casts go through, every technique with how
 * far practice has come, the boxes up now (with a button that lets them all go). Pure.
 */
public final class BarrierPanel {
    private BarrierPanel() {}

    public static final String PAGE = "barrier";
    public static final String SLOT = "slot:", RELEASE = "release";
    public static final String EMPTY = "none";
    public static final int FORCE_RGB = 0x8FD3FF, MUTED = 0x8A8070, KNOWN_RGB = 0xD9E4EE;

    /** What the player asked for that the runtime carries out: letting every box go. */
    public record Result(BarrierArts after, boolean release) {}

    /** @param up boxes of force up now */
    public static Page page(BarrierArts a, BarrierSpec spec, Rarity rarity, int up) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.gauge(Txt.of("panel.relicforge.barrier.boxes", up, spec.boxes()), up, spec.boxes(), FORCE_RGB));
        col.add(Widgets.button(RELEASE, Txt.of("panel.relicforge.barrier.release"), up > 0));

        col.add(Widgets.heading(Txt.of("panel.relicforge.barrier.chain", a.chain().size(), spec.slots())));
        List<Map<String, Object>> options = new ArrayList<>();
        options.add(Widgets.option(EMPTY, Txt.of("panel.relicforge.barrier.empty")));
        for (Technique t : a.known(rarity)) options.add(Widgets.option(t.id(), name(t)));
        for (int i = 0; i < spec.slots(); i++) {
            String in = i < a.chain().size() ? a.chain().get(i) : EMPTY;
            // A slot past the end of the chain can only be filled in order.
            boolean open = i <= a.chain().size();
            col.add(Widgets.cycle(SLOT + i, Txt.of("panel.relicforge.barrier.slot", i + 1), options, in, open));
        }
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.barrier.next", name(a.next())), FORCE_RGB)));

        col.add(Widgets.heading(Txt.of("panel.relicforge.barrier.techniques", a.practice())));
        for (Technique t : Technique.values()) {
            if (t.known(rarity, a.practice())) {
                col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.barrier.known", name(t), Txt.of(desc(t))), KNOWN_RGB)));
            } else if (rarity.ordinal() >= t.min().ordinal()) {
                col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.barrier.learning", name(t), t.practice() - a.practice()), MUTED)));
            } else {
                col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.barrier.locked", name(t)), MUTED)));
            }
        }
        if (a.crushed() > 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.barrier.crushed", a.crushed()), MUTED)));
        return new Page(PAGE, Txt.of("panel.relicforge.barrier"), Widgets.column(col));
    }

    public static Result apply(BarrierArts a, BarrierSpec spec, Rarity rarity, PanelAction action) {
        String w = action.widget();
        if (w.equals(RELEASE)) return new Result(a, true);
        if (w.startsWith(SLOT)) {
            int i;
            try {
                i = Integer.parseInt(w.substring(SLOT.length()));
            } catch (NumberFormatException e) {
                return new Result(a, false);
            }
            Technique t = action.value().equals(EMPTY) ? null : Technique.byId(action.value());
            if (t != null && !t.known(rarity, a.practice())) return new Result(a, false);
            return new Result(a.withSlot(i, t, spec.slots()), false);
        }
        return new Result(a, false);
    }

    public static Map<String, Object> name(Technique t) {
        return Txt.of("panel.relicforge.barrier.technique." + t.id());
    }

    static String desc(Technique t) {
        return "panel.relicforge.barrier.technique." + t.id() + ".desc";
    }
}
