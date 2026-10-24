package com.jams.relicforge.core.clay;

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
 * A Clay Art relic's page on its relic panel (the G key): the clay in the pouch (kneaded in from your pack, or mixed with a
 * shard for its element), the sculpting board when a design is on it ({@link ClaySculpt}: the figure turning above, the
 * board's cells to pick clay up from and set it down on or score lines in, how damp it still is, and fire, dampen,
 * squash or put down), and the sculpture book with each design's quality. Pure: the runtime carries out the
 * {@link Change} and sounds the touch.
 */
public final class ClayPanel {
    private ClayPanel() {}

    public static final String PAGE = "clay_art";
    public static final String KNEAD = "knead", MIX = "mix", CELL = "cell:", FIRE = "fire", SQUASH = "squash", DAMPEN = "dampen",
            PUT_DOWN = "put_down", SCORE = "score", HANDS = "hands", SCULPT = "sculpt:", READY = "ready:";
    public static final int CLAY_RGB = 0xB8A48C, MUTED = 0x8A8070, HINT = 0x6E6458, STRAY = 0x8C4A3A, BARE = 0x4A443C, HELD = 0xF4EAD8,
            LINE = 0xF2C14E, DAMP = 0x7FA3B8, TO_LINE = 0xD9B98A;
    static final int[] QUALITY_RGB = {0xA89A88, 0xE3D6C0, 0xF2C14E};

    /** What the player asked of their pack: knead clay in, or mix a shard in. */
    public record Change(String what) {}

    /** @param touch what a touch on the board did (NONE for anything else); @param fired whether the board was fired */
    public record Result(ClayBook after, Change change, ClaySculpt.Touch touch, boolean fired) {
        Result(ClayBook after, Change change) {
            this(after, change, ClaySculpt.Touch.NONE, false);
        }
    }

    /** @param elementName the mixed-in element's name for the line (null: none mixed) */
    public static Page page(ClayBook b, ClaySpec spec, long now, Map<String, Object> elementName) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.gauge(Txt.of("panel.relicforge.clay_art.clay", b.clay(), spec.pouch()), b.clay(), spec.pouch(), CLAY_RGB));
        if (!b.element().isEmpty() && elementName != null) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.clay_art.mixed", elementName, b.mixed()), CLAY_RGB)));
        }
        col.add(Widgets.row(Widgets.button(KNEAD, Txt.of("panel.relicforge.clay_art.knead"), b.room(spec) > 0),
                Widgets.button(MIX, Txt.of("panel.relicforge.clay_art.mix"), true)));

        ClaySculpt on = b.sculpt();
        if (on != null) board(col, b, on, spec);

        col.add(Widgets.heading(Txt.of("panel.relicforge.clay_art.book")));
        for (ClayDesign d : ClayBook.book(spec)) {
            boolean done = b.sculpted(d);
            double q = b.quality(d);
            Map<String, Object> state = done ? Txt.of("panel.relicforge.clay_art.quality." + grade(q), SignatureText.percent(q))
                    : Txt.of("panel.relicforge.clay_art.unsculpted");
            boolean readied = d.id().equals(b.readied());
            col.add(Widgets.text(Txt.colored(Txt.of(readied ? "panel.relicforge.clay_art.design_readied" : "panel.relicforge.clay_art.design",
                    name(d), state, spec.cost(d), Txt.of("panel.relicforge.clay_art.does." + d.id())), done ? QUALITY_RGB[grade(q)] : MUTED)));
            col.add(Widgets.row(Widgets.button(READY + d.id(), Txt.of("panel.relicforge.clay_art.ready"), done && !readied),
                    Widgets.button(SCULPT + d.id(), Txt.of(done ? "panel.relicforge.clay_art.resculpt" : "panel.relicforge.clay_art.sculpt"),
                            b.canSculpt(d, spec))));
        }
        if (spec.has(ClayDesign.PORTRAIT)) {
            long in = b.portraitIn(spec, now);
            col.add(Widgets.text(Txt.colored(in <= 0 ? Txt.of("panel.relicforge.clay_art.portrait_ready")
                    : Txt.of("panel.relicforge.clay_art.portrait_rest", in / 1200 + 1), in <= 0 ? CLAY_RGB : MUTED)));
        }
        if (spec.tier() == 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.clay_art.rare"), MUTED)));
        return new Page(PAGE, Txt.of("panel.relicforge.clay_art"), Widgets.column(col));
    }

    /** The board: what it'll fire at, the figure turning, how damp it is, its cells, the hands and what to do with it. */
    private static void board(List<Widget> col, ClayBook b, ClaySculpt on, ClaySpec spec) {
        ClayDesign d = on.designOf();
        col.add(Widgets.heading(Txt.of("panel.relicforge.clay_art.sculpting", name(d), SignatureText.percent(b.firing(spec)))));
        col.add(Widgets.preview("clay", d.id() + "|" + ClayBook.tint(b.element()), 64));
        int most = spec.wet(d);
        col.add(Widgets.gauge(Txt.of("panel.relicforge.clay_art.damp", on.wet()), on.wet(), most, DAMP));
        if (on.lost() > 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.clay_art.crumbled", on.lost()), STRAY)));
        for (int r = 0; r < ClayDesign.GRID; r++) {
            List<Map<String, Object>> tiles = new ArrayList<>();
            for (int c = 0; c < ClayDesign.GRID; c++) tiles.add(Widgets.option(r + "," + c, Txt.colored(Txt.lit(glyph(on, d, r, c)), rgb(on, d, r, c))));
            col.add(Widgets.strip(CELL + r, tiles, "", 14));
        }
        col.add(Widgets.row(Widgets.toggle(SCORE, Txt.of("panel.relicforge.clay_art.score"), on.scoring(), true),
                Widgets.toggle(HANDS, Txt.of("panel.relicforge.clay_art.hands"), on.mirror(), true)));
        col.add(Widgets.row(Widgets.button(FIRE, Txt.of("panel.relicforge.clay_art.fire"), b.firing(spec) > 0).with("style", "primary"),
                Widgets.button(DAMPEN, Txt.of("panel.relicforge.clay_art.dampen", ClayBook.DAMPEN_CLAY), b.canDampen(spec)),
                Widgets.button(SQUASH, Txt.of("panel.relicforge.clay_art.squash", ClaySculpt.SQUASH), on.wet() > ClaySculpt.SQUASH),
                Widgets.button(PUT_DOWN, Txt.of("panel.relicforge.clay_art.put_down"), true)));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.clay_art.grid_line"), MUTED)));
    }

    static String glyph(ClaySculpt on, ClayDesign d, int r, int c) {
        if (on.heldAt(r, c)) return "◆";
        if (on.scoredAt(r, c)) return "▣";
        if (on.cell(r, c)) return "■";
        return d.cell(r, c) ? "□" : "·";
    }

    static int rgb(ClaySculpt on, ClayDesign d, int r, int c) {
        if (on.heldAt(r, c)) return HELD;
        if (on.scoredAt(r, c)) return d.detail(r, c) ? LINE : STRAY;
        if (on.cell(r, c)) return !d.cell(r, c) ? STRAY : on.scoring() && d.detail(r, c) ? TO_LINE : CLAY_RGB;
        return d.cell(r, c) ? HINT : BARE;
    }

    /** 0 rough, 1 fine, 2 masterful. */
    public static int grade(double q) {
        return q >= 0.85 ? 2 : q >= 0.6 ? 1 : 0;
    }

    public static Map<String, Object> name(ClayDesign d) {
        return Txt.of("panel.relicforge.clay_art.design." + d.id());
    }

    public static Result apply(ClayBook b, ClaySpec spec, PanelAction action) {
        String w = action.widget();
        if (w.equals(KNEAD)) return new Result(b, new Change(KNEAD));
        if (w.equals(MIX)) return new Result(b, new Change(MIX));
        if (w.startsWith(CELL)) {
            String[] rc = action.value().split(",");
            if (rc.length != 2) return new Result(b, null);
            try {
                ClayBook.Worked k = b.touch(Integer.parseInt(rc[0].trim()), Integer.parseInt(rc[1].trim()), spec);
                return new Result(k.after(), null, k.touch(), k.fired());
            } catch (NumberFormatException e) {
                return new Result(b, null);
            }
        }
        if (w.equals(FIRE)) {
            ClayBook f = b.fire(spec);
            return new Result(f, null, ClaySculpt.Touch.NONE, !f.equals(b));
        }
        if (b.sculpt() != null && w.equals(SCORE)) return new Result(b.withSculpt(b.sculpt().withScoring("true".equals(action.value()))), null);
        if (b.sculpt() != null && w.equals(HANDS)) return new Result(b.withSculpt(b.sculpt().withMirror("true".equals(action.value()))), null);
        if (w.equals(DAMPEN)) return new Result(b.dampen(spec), null);
        if (w.equals(SQUASH)) return new Result(b.sculpt() != null && b.sculpt().wet() > ClaySculpt.SQUASH ? b.squash() : b, null);
        if (w.equals(PUT_DOWN)) return new Result(b.putDown(spec), null);
        if (w.startsWith(SCULPT)) {
            ClayDesign d = ClayDesign.byId(w.substring(SCULPT.length()));
            return new Result(d != null ? b.sculpt(d, spec) : b, null);
        }
        if (w.startsWith(READY)) {
            ClayDesign d = ClayDesign.byId(w.substring(READY.length()));
            return new Result(d != null && spec.has(d) && b.sculpted(d) ? b.withReadied(d) : b, null);
        }
        return new Result(b, null);
    }
}
