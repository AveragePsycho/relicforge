package com.jams.relicforge.core.fate;

import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Fateweaver relic's page on its relic panel (the G key): the threads it holds now (each can be let go from here),
 * the loom (which knot a cast lays) and the patterns it knows or is learning. Pure: the runtime passes the live
 * threads described and carries out the {@link Change}.
 */
public final class LoomPanel {
    private LoomPanel() {}

    public static final String PAGE = "fateweaver";
    public static final String READY = "ready", LET_GO = "let_go:";
    public static final int FATE_RGB = 0xE0B85A, DOOM_RGB = 0xB8343C, MUTED = 0x8A8070;

    /** What the player asked the world for: let thread {@code index} go. */
    public record Change(String what, int index) {}

    public record Result(Loom after, Change change) {}

    /** @param threads the relic's live threads, each described ("Zombie and Skeleton, 12s"), oldest first */
    public static Page page(Loom loom, FateSpec spec, List<Map<String, Object>> threads) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.of("panel.relicforge.fateweaver.threads", threads.size(), spec.ties())));
        if (threads.isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fateweaver.none"), MUTED)));
        for (int i = 0; i < threads.size(); i++) {
            col.add(Widgets.row(new double[] {3, 1}, Widgets.text(Txt.colored(threads.get(i), FATE_RGB)),
                    Widgets.button(LET_GO + i, Txt.of("panel.relicforge.fateweaver.let_go"), true)));
        }
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fateweaver.numbers", SignatureText.percent(spec.share()), spec.seconds(),
                spec.doom()), MUTED)));

        col.add(Widgets.heading(Txt.of("panel.relicforge.fateweaver.loom")));
        List<Map<String, Object>> options = new ArrayList<>();
        for (Knot k : loom.offered(spec)) options.add(Widgets.option(k.id(), Txt.of("panel.relicforge.fateweaver.knot." + k.id())));
        col.add(Widgets.cycle(READY, Txt.of("panel.relicforge.fateweaver.ready"), options, loom.laid(spec).id(), true));
        col.add(Widgets.text(Txt.colored(knotLine(loom.laid(spec), spec), MUTED)));
        for (Knot k : Knot.values()) {
            if (!k.pattern()) continue;
            Map<String, Object> state = loom.knows(k) ? Txt.of("panel.relicforge.fateweaver.learned")
                    : k == Knot.CHAIN ? Txt.of("panel.relicforge.fateweaver.learning.chain", Math.min(loom.blows(), Knot.CHAIN_BLOWS), Knot.CHAIN_BLOWS)
                    : Txt.of("panel.relicforge.fateweaver.learning." + k.id());
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fateweaver.pattern", Txt.of("panel.relicforge.fateweaver.knot." + k.id()), state),
                    loom.knows(k) ? FATE_RGB : MUTED)));
        }
        if (!spec.fabled()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fateweaver.rare"), MUTED)));
        if (spec.mythic()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fateweaver.mythic"), DOOM_RGB)));
        return new Page(PAGE, Txt.of("panel.relicforge.fateweaver"), Widgets.column(col));
    }

    /** What the readied knot ties: a chain's and a web's up to the relic's pattern size. */
    static Map<String, Object> knotLine(Knot k, FateSpec spec) {
        String key = "panel.relicforge.fateweaver.knot_line." + k.id();
        return k == Knot.CHAIN || k == Knot.WEB ? Txt.of(key, spec.pattern()) : Txt.of(key);
    }

    public static Result apply(Loom loom, FateSpec spec, PanelAction action) {
        String w = action.widget();
        if (w.equals(READY)) {
            Knot k = Knot.byId(action.value());
            return new Result(loom.offered(spec).contains(k) ? loom.withReadied(k) : loom, null);
        }
        if (w.startsWith(LET_GO)) {
            try {
                return new Result(loom, new Change(LET_GO, Integer.parseInt(w.substring(LET_GO.length()))));
            } catch (NumberFormatException e) {
                return new Result(loom, null);
            }
        }
        return new Result(loom, null);
    }
}
