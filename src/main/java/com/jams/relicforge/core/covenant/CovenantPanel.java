package com.jams.relicforge.core.covenant;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * The covenant as a relic panel page (rf443): the roster, the chosen spirit's bond, wounds and traits with it turning
 * beside them, who a cast calls first, setting one free, fusing two (Fabled up), and the names of the fallen. Built
 * and applied here, pure, so tests can prove every action the page offers does what it says.
 */
public final class CovenantPanel {
    private CovenantPanel() {}

    public static final String PAGE = "covenant";
    /** View-only: which spirit is shown, which it would fuse with, and whether letting it go is armed. */
    public static final String SPIRIT = "spirit", PARTNER = "partner", LET_GO = "let_go";
    public static final String LEAD = "lead", RELEASE = "release", FUSE = "fuse";
    public static final String KEEP = "keep", FREE = "free";
    private static final int GOLD = 0xE8C26A, BOND = 0x8FE3FF, VIGOUR = 0x7FD46B, MUTED = 0x8A8070, OUT = 0xB9F3FF, FALLEN = 0xA88F8F;

    /**
     * @param body the shown spirit's body as JSON (null: no preview)
     * @param out  ids of this covenant's spirits that are out right now (they can't be fused or let go)
     */
    public static Page page(Covenant c, CovenantSpec spec, String body, Set<Integer> out, Map<String, String> view) {
        Spirit shown = shown(c, view);

        // The roster.
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.covenant.roster", c.size(), spec.capacity())));
        if (c.spirits().isEmpty()) {
            left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.covenant.empty"), MUTED)));
        } else {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (Spirit s : c.spirits()) {
                Map<String, Object> n = name(s);
                if (out.contains(s.id())) n = Txt.colored(n, OUT);
                else if (s.id() == c.lead()) n = Txt.colored(n, GOLD);
                opts.add(Widgets.option(Integer.toString(s.id()), n));
            }
            left.add(Widgets.choice(SPIRIT, null, opts, shown == null ? "" : Integer.toString(shown.id()), true).with("view", true));
        }

        // The chosen spirit.
        List<Widget> mid = new ArrayList<>();
        if (shown != null) {
            boolean isOut = out.contains(shown.id());
            mid.add(Widgets.heading(name(shown)));
            mid.add(Widgets.text(kind(shown)));
            mid.add(Widgets.gauge(Txt.of("panel.relicforge.covenant.bond", shown.level()), shown.toNext(), 1, BOND));
            mid.add(Widgets.gauge(Txt.of("panel.relicforge.covenant.vigour", Math.round(shown.vigour() * 100)), shown.vigour(), 1, VIGOUR));
            List<Object> traits = new ArrayList<>();
            for (String t : shown.traits()) traits.add(Txt.of("covenant.relicforge.trait." + t));
            mid.add(Widgets.text(Txt.of("panel.relicforge.covenant.traits." + Math.min(4, traits.size()), traits.toArray())));
            if (isOut) mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.covenant.is_out"), OUT)));
            mid.add(Widgets.button(LEAD, Txt.of("panel.relicforge.covenant.lead"), shown.id() != c.lead()));
            String letGo = view.getOrDefault(LET_GO, KEEP).equals(FREE) ? FREE : KEEP;
            mid.add(Widgets.row(
                    Widgets.cycle(LET_GO, null, List.of(Widgets.option(KEEP, Txt.of("panel.relicforge.covenant.keep")),
                            Widgets.option(FREE, Txt.of("panel.relicforge.covenant.free"))), letGo, !isOut).with("view", true),
                    Widgets.button(RELEASE, Txt.of("panel.relicforge.covenant.release"), !isOut && letGo.equals(FREE)).with("style", "danger")));
            if (spec.fusion()) {
                mid.add(Widgets.heading(Txt.of("panel.relicforge.covenant.fusion")));
                List<Map<String, Object>> partners = new ArrayList<>();
                for (Spirit s : c.spirits()) if (s.id() != shown.id()) partners.add(Widgets.option(Integer.toString(s.id()), name(s)));
                Spirit partner = partner(c, shown, view);
                boolean can = partner != null && !isOut && !out.contains(partner.id());
                if (partners.isEmpty()) {
                    mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.covenant.no_partner"), MUTED)));
                } else {
                    mid.add(Widgets.cycle(PARTNER, Txt.of("panel.relicforge.covenant.with"), partners,
                            partner == null ? "" : Integer.toString(partner.id()), true).with("view", true));
                    mid.add(Widgets.button(FUSE, Txt.of("panel.relicforge.covenant.fuse"), can));
                }
            }
        } else {
            mid.add(Widgets.text(Txt.of("panel.relicforge.covenant.how")));
        }

        // How it looks, and who is gone.
        List<Widget> right = new ArrayList<>();
        if (body != null) right.add(Widgets.preview("body", body, 112));
        if (!c.fallen().isEmpty()) {
            right.add(Widgets.heading(Txt.of("panel.relicforge.covenant.fallen")));
            for (int i = c.fallen().size() - 1; i >= 0; i--) right.add(Widgets.text(Txt.colored(fallenName(c.fallen().get(i)), FALLEN)));
        }
        if (right.isEmpty()) right.add(Widgets.spacer(4));

        return new Page(PAGE, Txt.of("panel.relicforge.covenant"),
                Widgets.row(new double[] {1.0, 1.35, 0.95}, Widgets.column(left), Widgets.column(mid), Widgets.column(right)));
    }

    /**
     * {@code action} (already checked against the page) applied. View-only actions leave the covenant as it is.
     *
     * @param fuser the fused body for two spirits (core {@link SpiritBodies#fused}, with the server's part pool)
     * @param seed  a seed for the fused spirit's body and identity
     */
    public static Covenant apply(Covenant c, CovenantSpec spec, PanelAction action, Map<String, String> view, Set<Integer> out,
                                 BiFunction<Spirit, Spirit, String> fuser, long seed) {
        Spirit shown = shown(c, view);
        if (shown == null) return c;
        switch (action.widget()) {
            case LEAD -> {
                return c.withLead(shown.id());
            }
            case RELEASE -> {
                if (out.contains(shown.id()) || !FREE.equals(view.get(LET_GO))) return c;
                return c.release(shown.id());
            }
            case FUSE -> {
                Spirit p = partner(c, shown, view);
                if (!spec.fusion() || p == null || out.contains(shown.id()) || out.contains(p.id())) return c;
                Covenant f = c.fuse(shown.id(), p.id(), fuser.apply(shown, p), seed, spec.maxTraits());
                return f == null ? c : f;
            }
            default -> {
                return c;
            }
        }
    }

    /** The spirit the panel shows: the one picked in this player's view, else the lead, else the first. */
    public static Spirit shown(Covenant c, Map<String, String> view) {
        Spirit s = c.get(parse(view.get(SPIRIT)));
        if (s == null) s = c.get(c.lead());
        if (s == null && !c.spirits().isEmpty()) s = c.spirits().get(0);
        return s;
    }

    static Spirit partner(Covenant c, Spirit shown, Map<String, String> view) {
        Spirit p = c.get(parse(view.get(PARTNER)));
        if (p != null && p.id() != shown.id()) return p;
        for (Spirit s : c.spirits()) if (s.id() != shown.id()) return s;
        return null;
    }

    private static int parse(String v) {
        try {
            return v == null ? -1 : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** "Briar the Zombie", or for a fused one "Briar the Zombie-Spider". */
    public static Map<String, Object> name(Spirit s) {
        return s.kin().isEmpty() ? Txt.of("covenant.relicforge.name", s.epithet(), Txt.of(s.remains().name()))
                : Txt.of("covenant.relicforge.fused_name", s.epithet(), Txt.of(s.remains().name()), Txt.of(s.kin()));
    }

    private static Map<String, Object> kind(Spirit s) {
        return s.fused() > 0 ? Txt.of("panel.relicforge.covenant.fused", s.fused()) : Txt.of("panel.relicforge.covenant.tamed");
    }

    static Map<String, Object> fallenName(String entry) {
        int bar = entry.indexOf('|');
        String epithet = bar < 0 ? entry : entry.substring(0, bar);
        String kind = bar < 0 ? "" : entry.substring(bar + 1);
        return kind.isEmpty() ? Txt.lit(epithet) : Txt.of("covenant.relicforge.name", epithet, Txt.of(kind));
    }
}
