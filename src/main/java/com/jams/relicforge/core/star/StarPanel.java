package com.jams.relicforge.core.star;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Starchart relic's page on its relic panel (the G key): the sky map. The constellations (which one casts call,
 * each with its shape and whether it's up), the charted stars free to link (each switched into the draft line), and
 * buttons that draw the draft open or closed. Pure.
 */
public final class StarPanel {
    private StarPanel() {}

    public static final String PAGE = "starchart";
    public static final String SELECT = "select", STAR = "star:", ERASE = "erase:", DRAW_OPEN = "draw_open", DRAW_CLOSED = "draw_closed";
    public static final int STAR_RGB = 0xF3E7A6, UP_RGB = 0xBFD4FF, MUTED = 0x8A8070;

    public static Page page(Chart c, StarSpec spec, float timeOfDay) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.starchart.charted", c.stars().size(), StarField.COUNT), STAR_RGB)));

        col.add(Widgets.heading(Txt.of("panel.relicforge.starchart.constellations", c.constellations().size(), spec.maxConstellations())));
        if (c.constellations().isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.starchart.none"), MUTED)));
        List<Map<String, Object>> options = new ArrayList<>();
        for (int i = 0; i < c.constellations().size(); i++) {
            Chart.Constellation k = c.constellations().get(i);
            options.add(Widgets.option(Integer.toString(i), title(k, i)));
            boolean up = k.upShare(timeOfDay) >= 0.5;
            col.add(Widgets.row(new double[] {2.6, 1},
                    Widgets.text(Txt.colored(Txt.of(up ? "panel.relicforge.starchart.line_up" : "panel.relicforge.starchart.line_down", title(k, i),
                            Txt.of("panel.relicforge.starchart.shape." + k.shape().id()), k.stars().size()), up ? UP_RGB : MUTED)),
                    Widgets.button(ERASE + i, Txt.of("panel.relicforge.starchart.erase"), true).with("confirm", true)));
        }
        if (!options.isEmpty()) col.add(Widgets.choice(SELECT, Txt.of("panel.relicforge.starchart.calls"), options, Integer.toString(c.selected()), true));

        col.add(Widgets.heading(Txt.of("panel.relicforge.starchart.draft", c.draft().size(), spec.maxStars())));
        boolean any = false;
        for (int s : c.stars()) {
            if (c.linked(s)) continue;
            any = true;
            boolean up = StarField.up(s, timeOfDay);
            col.add(Widgets.toggle(STAR + s, Txt.colored(Txt.of(up ? "panel.relicforge.starchart.star_up" : "panel.relicforge.starchart.star_down", s + 1),
                    up ? UP_RGB : MUTED), c.draft().contains(s), true));
        }
        if (!any) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.starchart.no_free"), MUTED)));
        boolean can = c.draft().size() >= 2 && c.draft().size() <= spec.maxStars() && c.constellations().size() < spec.maxConstellations();
        if (c.draft().size() >= 2) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.starchart.would", Txt.of("panel.relicforge.starchart.shape." + Shape.of(c.draft().size(), false).id()),
                    Txt.of("panel.relicforge.starchart.shape." + Shape.of(c.draft().size(), c.draft().size() >= 3).id())), MUTED)));
        }
        col.add(Widgets.row(Widgets.button(DRAW_OPEN, Txt.of("panel.relicforge.starchart.draw_open"), can),
                Widgets.button(DRAW_CLOSED, Txt.of("panel.relicforge.starchart.draw_closed"), can && c.draft().size() >= 3)));
        return new Page(PAGE, Txt.of("panel.relicforge.starchart"), Widgets.column(col));
    }

    public static Chart apply(Chart c, StarSpec spec, PanelAction action) {
        String w = action.widget();
        try {
            if (w.equals(SELECT)) return c.selecting(Integer.parseInt(action.value()));
            if (w.startsWith(STAR)) return c.drafting(Integer.parseInt(w.substring(STAR.length())), Boolean.parseBoolean(action.value()));
            if (w.startsWith(ERASE)) return c.erased(Integer.parseInt(w.substring(ERASE.length())));
        } catch (NumberFormatException e) {
            return c;
        }
        if (w.equals(DRAW_OPEN)) return c.drawn(false, spec.maxStars(), spec.maxConstellations(), spec.naming());
        if (w.equals(DRAW_CLOSED)) return c.drawn(true, spec.maxStars(), spec.maxConstellations(), spec.naming());
        return c;
    }

    /** A constellation's title: its name, or its number. */
    public static Map<String, Object> title(Chart.Constellation k, int i) {
        return k.named() ? Txt.of("panel.relicforge.starchart.name." + k.name()) : Txt.of("panel.relicforge.starchart.numbered", i + 1);
    }
}
