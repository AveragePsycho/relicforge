package com.jams.relicforge.core.transmute;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The circle book as a relic panel page: draw each circle (shape, size, round you or out where you aim) and pick the
 * one that's ready; spend insight on new shapes; read the codex of grounds worked and mastered. Built and applied
 * here, pure, like the ossuary (core.summon.OssuaryPanel), so tests can prove the page does what it says.
 */
public final class TransmutePanel {
    private TransmutePanel() {}

    public static final String PAGE = "circles";
    public static final String CIRCLE = "circle:", SHAPE = ".shape", SIZE = ".size", REACH = ".reach", READY = ".ready", LEARN = "learn:";
    private static final int INSIGHT = 0xE8C46A, MASTERED = 0xF2D27A, MUTED = 0x8A8070, FORBIDDEN = 0xD04A4A, READIED = 0x9FE0A0;

    public static Page page(CircleBook book, TransmuteSpec spec, long seed) {
        // The circles.
        List<Widget> circles = new ArrayList<>();
        circles.add(Widgets.heading(Txt.of("panel.relicforge.circles.drawn", book.circles().size())));
        for (int i = 0; i < book.circles().size(); i++) {
            Circle c = book.circles().get(i);
            boolean ready = i == book.selected();
            String id = CIRCLE + i;
            List<Map<String, Object>> shapes = new ArrayList<>();
            shapes.add(Widgets.option("", Txt.of("panel.relicforge.circles.blank")));
            for (Shape s : Shape.values()) if (book.knows(s)) shapes.add(Widgets.option(s.id(), Txt.of("panel.relicforge.circles.shape." + s.id())));
            List<Map<String, Object>> sizes = new ArrayList<>();
            for (int n = 1; n <= spec.maxSize(); n++) sizes.add(Widgets.option(Integer.toString(n), Txt.of("panel.relicforge.circles.size", n)));
            List<Map<String, Object>> reach = List.of(Widgets.option("near", Txt.of("panel.relicforge.circles.near")),
                    Widgets.option("far", Txt.of("panel.relicforge.circles.far", Math.round(spec.reach()))));
            Map<String, Object> title = Txt.of(ready ? "panel.relicforge.circles.ready_slot" : "panel.relicforge.circles.slot", i + 1);
            circles.add(Widgets.text(ready ? Txt.colored(title, READIED) : title));
            circles.add(Widgets.cycle(id + SHAPE, Txt.of("panel.relicforge.circles.shape"), shapes, c.empty() ? "" : c.shape(), true));
            boolean drawn = !c.empty();
            circles.add(Widgets.row(
                    Widgets.cycle(id + SIZE, Txt.of("panel.relicforge.circles.size_label"), sizes, Integer.toString(Math.min(c.size(), spec.maxSize())), drawn),
                    Widgets.cycle(id + REACH, Txt.of("panel.relicforge.circles.reach"), reach, c.far() ? "far" : "near",
                            drawn && !c.kind().targeted() && c.kind() != Shape.REBUILD)));
            if (drawn) {
                circles.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.circles.cost", c.kind().cost(c.size())), MUTED)));
            }
            circles.add(Widgets.button(id + READY, Txt.of("panel.relicforge.circles.make_ready"), drawn && !ready));
        }

        // Learning.
        List<Widget> learn = new ArrayList<>();
        learn.add(Widgets.heading(Txt.of("panel.relicforge.circles.learn")));
        learn.add(Widgets.gauge(Txt.of("panel.relicforge.circles.insight", book.insight()), book.insight(),
                Math.max(8, book.insight()), INSIGHT));
        Toll toll = book.nextToll(seed);
        for (Shape s : Shape.values()) {
            if (book.knows(s)) continue;
            if (!spec.allows(s)) {
                learn.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.circles.locked", Txt.of("panel.relicforge.circles.shape." + s.id()),
                        Txt.of("rarity.relicforge." + s.min.name().toLowerCase(java.util.Locale.ROOT))), MUTED)));
                continue;
            }
            boolean forbidden = s.forbidden();
            boolean can = book.insight() >= s.insight && (!forbidden || toll != null);
            Map<String, Object> text = forbidden
                    ? Txt.of("panel.relicforge.circles.learn_forbidden", Txt.of("panel.relicforge.circles.shape." + s.id()), s.insight,
                            toll == null ? Txt.of("panel.relicforge.circles.toll.none") : Txt.of("panel.relicforge.circles.toll." + toll.id()))
                    : Txt.of("panel.relicforge.circles.learn_shape", Txt.of("panel.relicforge.circles.shape." + s.id()), s.insight);
            Widget b = Widgets.button(LEARN + s.id(), forbidden ? Txt.colored(text, FORBIDDEN) : text, can);
            if (forbidden) b = b.with("style", "danger").with("confirm", true);
            learn.add(b);
            learn.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.circles.about." + s.id()), MUTED)));
        }
        for (String t : book.tolls()) learn.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.circles.taken." + t), FORBIDDEN)));

        // The codex.
        List<Widget> codex = new ArrayList<>();
        codex.add(Widgets.heading(Txt.of("panel.relicforge.circles.codex")));
        for (Ground g : Ground.UNDERFOOT) {
            int uses = book.uses(g);
            Map<String, Object> name = Txt.of("panel.relicforge.ground." + g.id());
            Map<String, Object> line;
            if (uses == 0) line = Txt.colored(Txt.of("panel.relicforge.circles.unstudied", name), MUTED);
            else if (book.mastered(g)) line = Txt.colored(Txt.of("panel.relicforge.circles.mastered", name), MASTERED);
            else line = Txt.colored(Txt.of("panel.relicforge.circles.studied", name, uses, TransmuteSpec.MASTERY), g.rgb);
            codex.add(Widgets.text(line));
        }
        if (book.uses(Ground.FLESH) > 0) {
            codex.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.circles.studied", Txt.of("panel.relicforge.ground.flesh"),
                    book.uses(Ground.FLESH), TransmuteSpec.MASTERY), Ground.FLESH.rgb)));
        }
        codex.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.circles.codex_hint"), MUTED)));

        return new Page(PAGE, Txt.of("panel.relicforge.circles"),
                Widgets.row(new double[] {1.25, 1.1, 0.9}, Widgets.column(circles), Widgets.column(learn), Widgets.column(codex)));
    }

    /** What applying an action did: the book after it, and the part a forbidden circle just took (or null). */
    public record Applied(CircleBook book, Toll toll) {}

    /** {@code action} (already checked against the page) applied to {@code book}. */
    public static Applied apply(CircleBook book, TransmuteSpec spec, long seed, PanelAction action) {
        String w = action.widget(), v = action.value();
        if (w.startsWith(LEARN)) {
            Shape s = Shape.byId(w.substring(LEARN.length())).orElse(null);
            if (s == null || !spec.allows(s) || book.knows(s)) return new Applied(book, null);
            Toll toll = s.forbidden() ? book.nextToll(seed) : null;
            if (s.forbidden() && toll == null) return new Applied(book, null);
            CircleBook next = book.learn(s, toll);
            return new Applied(next, next == book ? null : toll);
        }
        if (!w.startsWith(CIRCLE)) return new Applied(book, null);
        int dot = w.indexOf('.', CIRCLE.length());
        if (dot < 0) return new Applied(book, null);
        int slot;
        try {
            slot = Integer.parseInt(w.substring(CIRCLE.length(), dot));
        } catch (NumberFormatException e) {
            return new Applied(book, null);
        }
        if (slot < 0 || slot >= book.circles().size()) return new Applied(book, null);
        Circle c = book.circles().get(slot);
        String part = w.substring(dot);
        CircleBook next = switch (part) {
            case SHAPE -> {
                if (v.isEmpty()) yield book.draw(slot, Circle.EMPTY);
                Shape s = Shape.byId(v).orElse(null);
                if (s == null || !book.knows(s)) yield book;
                Circle drawn = c.empty() ? new Circle(s.id(), 1, false) : c.withShape(s.id());
                if (s.targeted() || s == Shape.REBUILD) drawn = drawn.withFar(false);
                yield book.draw(slot, drawn);
            }
            case SIZE -> {
                int n;
                try {
                    n = Integer.parseInt(v);
                } catch (NumberFormatException e) {
                    yield book;
                }
                yield c.empty() || n < 1 || n > spec.maxSize() ? book : book.draw(slot, c.withSize(n));
            }
            case REACH -> c.empty() ? book : book.draw(slot, c.withFar(v.equals("far")));
            case READY -> c.empty() ? book : book.select(slot);
            default -> book;
        };
        // Blanking the ready circle readies the next drawn one, if any.
        if (next.ready().empty()) next = next.next();
        return new Applied(next, null);
    }
}
