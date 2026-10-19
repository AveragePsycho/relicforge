package com.jams.relicforge.core.mimicry;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Mimicry relic's library as a panel page (rf443): every copy with its mastery, a toggle to ready it, which readied
 * copy a cast fires next, forgetting one, the moves it is still learning, and (Mythic) fusing two mastered copies.
 * Built and applied here, pure, so tests can prove every action does what it says.
 */
public final class LibraryPanel {
    private LibraryPanel() {}

    public static final String PAGE = "mimicry";
    public static final String READY = "ready:", NEXT = "next", FORGET_PICK = "forget_pick", FORGET = "forget",
            FUSE_A = "fuse_a", FUSE_B = "fuse_b", FUSE = "fuse";
    private static final int TROPHY = 0xF2C14E, FUSED = 0xD58CFF, MUTED = 0x8A8070, MASTERED = 0x7FD67F;

    /** A move it has seen but not yet copied: its name and how many sightings of how many. */
    public record Learning(Map<String, Object> label, int seen, int needed) {}

    public static Page page(Library lib, MimicrySpec spec, List<Learning> learning, Map<String, String> view) {
        List<Technique> ts = lib.techniques();

        // The library: ready or put away each copy.
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.mimicry.library", lib.counted(), spec.library(), lib.trophies())));
        boolean room = lib.readiedIds().size() < spec.readied();
        for (int i = 0; i < ts.size(); i++) {
            Technique t = ts.get(i);
            boolean on = lib.isReadied(t.id());
            left.add(Widgets.toggle(READY + i, entry(t), on, on || room));
        }
        if (ts.isEmpty()) left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.mimicry.empty"), MUTED)));

        // What a cast fires: the readied copies in order, and the one up next.
        List<Widget> mid = new ArrayList<>();
        mid.add(Widgets.heading(Txt.of("panel.relicforge.mimicry.readied", lib.readiedIds().size(), spec.readied())));
        List<Technique> ready = lib.readied();
        List<Map<String, Object>> order = new ArrayList<>();
        for (int i = 0; i < ready.size(); i++) order.add(Widgets.option(Integer.toString(i), ready.get(i).label()));
        if (!ready.isEmpty()) mid.add(Widgets.choice(NEXT, Txt.of("panel.relicforge.mimicry.next"), order, Integer.toString(lib.next()), true));
        else mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.mimicry.none_ready"), MUTED)));
        if (!ts.isEmpty()) {
            List<Map<String, Object>> all = new ArrayList<>();
            for (int i = 0; i < ts.size(); i++) all.add(Widgets.option(Integer.toString(i), ts.get(i).label()));
            mid.add(Widgets.cycle(FORGET_PICK, Txt.of("panel.relicforge.mimicry.forget_pick"), all,
                    Integer.toString(pick(view, FORGET_PICK, ts.size(), 0)), true).with("view", true));
            mid.add(Widgets.button(FORGET, Txt.of("panel.relicforge.mimicry.forget"), true).with("style", "danger"));
        }

        // What it is still learning, and (Mythic) fusing.
        List<Widget> right = new ArrayList<>();
        right.add(Widgets.heading(Txt.of("panel.relicforge.mimicry.learning")));
        for (Learning l : learning.subList(0, Math.min(4, learning.size()))) {
            right.add(Widgets.gauge(Txt.of("panel.relicforge.mimicry.seen", l.label(), l.seen(), l.needed()), l.seen(), l.needed(), MUTED));
        }
        if (learning.isEmpty()) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.mimicry.watch"), MUTED)));
        if (spec.fuse()) {
            right.add(Widgets.heading(Txt.of("panel.relicforge.mimicry.fusion", lib.fusedCount(), MimicryRules.FUSED_MAX)));
            List<Map<String, Object>> all = new ArrayList<>();
            for (int i = 0; i < ts.size(); i++) all.add(Widgets.option(Integer.toString(i), ts.get(i).label()));
            int a = pick(view, FUSE_A, ts.size(), 0), b = pick(view, FUSE_B, ts.size(), Math.min(1, Math.max(0, ts.size() - 1)));
            if (ts.size() > 1) {
                right.add(Widgets.cycle(FUSE_A, Txt.of("panel.relicforge.mimicry.fuse_a"), all, Integer.toString(a), true).with("view", true));
                right.add(Widgets.cycle(FUSE_B, Txt.of("panel.relicforge.mimicry.fuse_b"), all, Integer.toString(b), true).with("view", true));
            }
            boolean can = ts.size() > 1 && lib.fusedCount() < MimicryRules.FUSED_MAX && MimicryRules.fusable(ts.get(a), ts.get(b))
                    && !lib.has(MimicryRules.fuse(ts.get(a), ts.get(b)).id());
            right.add(Widgets.button(FUSE, Txt.of("panel.relicforge.mimicry.fuse", MimicryRules.FUSE_MASTERY), can));
        }

        return new Page(PAGE, Txt.of("panel.relicforge.mimicry"),
                Widgets.row(new double[] {1.3, 1.0, 1.0}, Widgets.column(left), Widgets.column(mid), Widgets.column(right)));
    }

    /** {@code action} (already checked against the page) applied: the library as it now stands. */
    public static Library apply(Library lib, MimicrySpec spec, PanelAction action, Map<String, String> view) {
        List<Technique> ts = lib.techniques();
        String w = action.widget(), v = action.value();
        if (w.startsWith(READY)) {
            int i = index(w.substring(READY.length()), ts.size());
            return i < 0 ? lib : lib.withReady(ts.get(i).id(), "true".equals(v), spec);
        }
        if (w.equals(NEXT)) {
            int i = index(v, lib.readiedIds().size());
            return i < 0 ? lib : lib.withNext(i);
        }
        if (w.equals(FORGET)) {
            return ts.isEmpty() ? lib : lib.forget(ts.get(pick(view, FORGET_PICK, ts.size(), 0)).id());
        }
        if (w.equals(FUSE) && spec.fuse() && ts.size() > 1) {
            int a = pick(view, FUSE_A, ts.size(), 0), b = pick(view, FUSE_B, ts.size(), 1);
            if (!MimicryRules.fusable(ts.get(a), ts.get(b))) return lib;
            return lib.withFused(MimicryRules.fuse(ts.get(a), ts.get(b)), spec);
        }
        return lib;
    }

    /** A copy's line: its name and mastery, trophies gold, fused copies violet, mastered ones green. */
    static Map<String, Object> entry(Technique t) {
        Map<String, Object> text = Txt.of("panel.relicforge.mimicry.entry", t.label(), t.mastery(), MimicryRules.MASTERY_MAX);
        if (t.trophy()) return Txt.colored(text, TROPHY);
        if (t.fused()) return Txt.colored(text, FUSED);
        if (t.mastery() >= MimicryRules.MASTERY_MAX) return Txt.colored(text, MASTERED);
        return text;
    }

    private static int index(String v, int size) {
        try {
            int i = Integer.parseInt(v);
            return i >= 0 && i < size ? i : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int pick(Map<String, String> view, String key, int size, int fallback) {
        int i = index(view.getOrDefault(key, ""), size);
        return i >= 0 ? i : fallback;
    }
}
