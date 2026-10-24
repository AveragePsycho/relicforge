package com.jams.relicforge.core.hex;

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
 * A Hexcraft relic's page on its relic panel (the G key): the shelf of effigies, each with what can be done to it from
 * here (pin, burn, and on a Fabled relic soak, bind and curse), which one a cast works and how, the curse it lays, the
 * pouch of locks waiting to be made, and on a Mythic relic making an effigy of the place you stand. Pure: the runtime
 * passes what it knows and carries out the {@link Change}.
 */
public final class HexPanel {
    private HexPanel() {}

    public static final String PAGE = "hexcraft";
    public static final String ACT = "act:", READY = "ready", CAST_ACT = "cast_act", CURSE = "curse", MAKE = "make:", DISCARD = "discard:",
            UNMAKE = "unmake:", PLACE = "place";
    public static final int HEX_RGB = 0x9B6BC9, MUTED = 0x8A8070;
    static final int[] GRADE_RGB = {0xC9B79C, 0xE8E2D2, 0xC2423A};

    /** Where an effigy's creature is, for the panel: in reach this far, out of reach, or nowhere to be found. */
    public static final int FAR = -1, LOST = -2;

    /** What the player asked the world for: {@link #ACT} effigy {@code index} with {@code act}, or a {@link #PLACE} effigy. */
    public record Change(String what, int index, HexAct act) {}

    public record Result(Hex after, Change change) {}

    /**
     * @param reach   per shelf effigy: blocks to its creature (in reach), {@link #FAR} or {@link #LOST} (a place's is its distance too)
     * @param now     game time (effigies that crumble show how long they have)
     */
    public static Page page(Hex h, HexSpec spec, List<Integer> reach, long now) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.of("panel.relicforge.hexcraft.shelf", h.shelf().size(), spec.shelf())));
        if (h.shelf().isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.hexcraft.shelf_empty"), MUTED)));
        for (int i = 0; i < h.shelf().size(); i++) {
            Effigy e = h.shelf().get(i);
            int r = i < reach.size() && reach.get(i) != null ? reach.get(i) : LOST;
            col.add(Widgets.text(Txt.colored(line(e, spec, r, now), e.place() ? HEX_RGB : GRADE_RGB[e.grade()])));
            List<Widget> buttons = new ArrayList<>();
            for (HexAct a : HexAct.values()) {
                if (!spec.can(a)) continue;
                buttons.add(Widgets.button(ACT + i + ":" + a.id(), Txt.of("panel.relicforge.hexcraft.do." + a.id(), a.cost),
                        Hex.affords(e, a, spec) && r >= 0));
            }
            buttons.add(Widgets.button(UNMAKE + i, Txt.of("panel.relicforge.hexcraft.unmake"), true).with("style", "danger").with("confirm", true));
            col.add(Widgets.row(buttons.toArray(new Widget[0])));
        }

        if (!h.shelf().isEmpty()) {
            List<Map<String, Object>> effigies = new ArrayList<>();
            for (int i = 0; i < h.shelf().size(); i++) effigies.add(Widgets.option(String.valueOf(i), name(h.shelf().get(i))));
            List<Map<String, Object>> acts = new ArrayList<>();
            for (HexAct a : HexAct.values()) if (spec.can(a)) acts.add(Widgets.option(a.id(), Txt.of("panel.relicforge.hexcraft.act." + a.id())));
            col.add(Widgets.row(Widgets.cycle(READY, Txt.of("panel.relicforge.hexcraft.ready"), effigies, String.valueOf(h.readied()), true),
                    Widgets.cycle(CAST_ACT, Txt.of("panel.relicforge.hexcraft.cast_act"), acts, h.act(), true)));
        }
        if (spec.fabled()) {
            List<Map<String, Object>> curses = new ArrayList<>();
            for (HexCurse c : HexCurse.values()) curses.add(Widgets.option(c.id(), Txt.of("panel.relicforge.hexcraft.curse." + c.id())));
            col.add(Widgets.cycle(CURSE, Txt.of("panel.relicforge.hexcraft.curse"), curses, h.curse(), true));
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.hexcraft.curse_line." + h.curse()), MUTED)));
        } else {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.hexcraft.rare_acts"), MUTED)));
        }

        col.add(Widgets.heading(Txt.of("panel.relicforge.hexcraft.pouch", h.pouch().size(), Hex.POUCH)));
        if (h.pouch().isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.hexcraft.pouch_empty"), MUTED)));
        for (int i = 0; i < h.pouch().size(); i++) {
            Effigy l = h.pouch().get(i);
            col.add(Widgets.row(new double[] {2.2, 1, 0.8},
                    Widgets.text(Txt.colored(Txt.of("panel.relicforge.hexcraft.lock", Txt.of("panel.relicforge.hexcraft.grade." + Effigy.GRADES[l.grade()]),
                            name(l), crumble(l, now)), GRADE_RGB[l.grade()])),
                    Widgets.button(MAKE + i, Txt.of("panel.relicforge.hexcraft.make"), h.canMake(i, spec)),
                    Widgets.button(DISCARD + i, Txt.of("panel.relicforge.hexcraft.discard"), true).with("style", "danger")));
        }

        if (spec.mythic()) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.hexcraft.place_heading")));
            col.add(Widgets.button(PLACE, Txt.of("panel.relicforge.hexcraft.place", spec.placeRadius()), true).with("confirm", true));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.hexcraft"), Widgets.column(col));
    }

    /** "Silver-haired Zombie: tooth, link 75%, 6 charges, 34 blocks" and the like. */
    static Map<String, Object> line(Effigy e, HexSpec spec, int reach, long now) {
        Map<String, Object> where = reach >= 0 ? Txt.of("panel.relicforge.hexcraft.near", reach)
                : Txt.of(reach == FAR ? "panel.relicforge.hexcraft.far" : "panel.relicforge.hexcraft.lost");
        Map<String, Object> made = e.place() ? Txt.of("panel.relicforge.hexcraft.grade.place")
                : Txt.of("panel.relicforge.hexcraft.grade." + Effigy.GRADES[e.grade()]);
        return Txt.of("panel.relicforge.hexcraft.effigy", name(e), made, SignatureText.percent(e.link(spec)), e.charges(), where, crumble(e, now));
    }

    /** Its name: a place's spot, a creature's name. */
    public static Map<String, Object> name(Effigy e) {
        if (e.place()) return Txt.of("panel.relicforge.hexcraft.place_name", e.x(), e.y(), e.z());
        return Txt.lit(e.name().isEmpty() ? e.kind() : e.name());
    }

    /** ", crumbles in 1:20" for one that will, else "". */
    static Map<String, Object> crumble(Effigy e, long now) {
        if (e.expires() <= 0) return Txt.lit("");
        long left = Math.max(0, (e.expires() - now) / 20);
        return Txt.of("panel.relicforge.hexcraft.crumbles", left / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", left % 60));
    }

    /**
     * Applies {@code action} (already checked against the page): readying, choosing, making and throwing away change the
     * hex at once; an act or a place effigy comes back as a {@link Change} for the runtime (they touch the world).
     */
    public static Result apply(Hex h, HexSpec spec, PanelAction action, long now) {
        String w = action.widget();
        if (w.startsWith(ACT)) {
            String[] parts = w.substring(ACT.length()).split(":");
            if (parts.length != 2) return new Result(h, null);
            int i = parse(parts[0]);
            HexAct a = HexAct.byId(parts[1]);
            if (i < 0 || i >= h.shelf().size() || a == null || !Hex.affords(h.shelf().get(i), a, spec)) return new Result(h, null);
            return new Result(h, new Change(ACT, i, a));
        }
        if (w.equals(READY)) return new Result(h.withReadied(Math.max(0, parse(action.value()))), null);
        if (w.equals(CAST_ACT)) {
            HexAct a = HexAct.byId(action.value());
            return new Result(a != null && spec.can(a) ? h.withAct(a) : h, null);
        }
        if (w.equals(CURSE)) return new Result(spec.fabled() ? h.withCurse(HexCurse.byId(action.value())) : h, null);
        if (w.startsWith(MAKE)) return new Result(h.make(parse(w.substring(MAKE.length())), spec, now), null);
        if (w.startsWith(DISCARD)) return new Result(h.discard(parse(w.substring(DISCARD.length()))), null);
        if (w.startsWith(UNMAKE)) return new Result(h.unmake(parse(w.substring(UNMAKE.length()))), null);
        if (w.equals(PLACE) && spec.mythic()) return new Result(h, new Change(PLACE, 0, null));
        return new Result(h, null);
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
