package com.jams.relicforge.core.puppet;

import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.OssuaryPanel;
import com.jams.relicforge.core.summon.ThrallRecipe;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The puppetry relic's panel page (G, or sneak-use the relic): two tabs.
 * <ul>
 *   <li><b>Troupe</b>: the puppets kept, each with its name, rig and condition, a 3D look at it, mending (string
 *       from your pack) and scrapping (its frame goes back on the bench).</li>
 *   <li><b>Bench</b>: the frames your kills left; pick the next puppet's body, graft parts from other frames into
 *       its slots, choose its rig and build it, which spends every frame it used.</li>
 * </ul>
 * Built and applied here, pure, so tests can prove each action does what it says. Mending and anything that
 * touches puppets out in the world is the Minecraft side's: {@link #apply} hands it back as an {@link Outcome}.
 */
public final class TroupePanel {
    private TroupePanel() {}

    public static final String PAGE = "troupe";
    public static final String TAB = "tab", TROUPE = "troupe", BENCH = "bench";
    public static final String PICK = "pick", NAME = "name", RIG = "rig", MEND = "mend", SCRAP = "scrap";
    public static final String BASE = "base", SLOT = "slot:", DRAFT_RIG = "draft_rig", BUILD = "build", RESET = "reset";
    private static final int BOSS = 0xFFB347, BROKEN = 0xFF6B5E, MUTED = 0x8A8070, WHOLE = 0x9BD77A;

    /**
     * What applying an action means beyond the troupe itself.
     *
     * @param troupe the troupe after it
     * @param mend   the id of a puppet to mend (the caller checks and spends the string), or 0
     * @param stow   puppets to call in first (scrapped or refitted while out)
     */
    public record Outcome(Troupe troupe, long mend, Set<Long> stow) {}

    /**
     * The page.
     *
     * @param out       ids of the puppets out on their strings now
     * @param bodyDraft the bench's draft as it would be built (genome JSON; null: no preview)
     * @param refused   what the grafting refused and why
     * @param string    string in the player's pack (for the mend button)
     */
    public static Page page(Troupe t, PuppetSpec spec, Set<Long> out, String bodyDraft, List<String> refused, int string,
                            Map<String, String> view) {
        String tab = BENCH.equals(view.get(TAB)) || t.puppets().isEmpty() ? BENCH : TROUPE;
        List<Map<String, Object>> tabs = List.of(
                Widgets.option(TROUPE, Txt.of("panel.relicforge.troupe.tab.troupe", t.puppets().size(), spec.fingers())),
                Widgets.option(BENCH, Txt.of("panel.relicforge.troupe.tab.bench", t.frames().size(), spec.workshop())));
        Widget strip = Widgets.strip(TAB, tabs, tab, 18).with("view", true);
        Widget body = tab.equals(BENCH) ? bench(t, spec, bodyDraft, refused) : troupe(t, spec, out, string, view);
        return new Page(PAGE, Txt.of("panel.relicforge.troupe"), Widgets.column(strip, body));
    }

    private static Widget troupe(Troupe t, PuppetSpec spec, Set<Long> out, int string, Map<String, String> view) {
        List<Puppet> ps = t.puppets();
        if (ps.isEmpty()) return Widgets.text(Txt.colored(Txt.of("panel.relicforge.troupe.none"), MUTED));
        int pick = picked(view, ps.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < ps.size(); i++) rows.add(Widgets.option(Integer.toString(i), row(ps.get(i), i, spec, out)));
        Widget list = Widgets.column(Widgets.heading(Txt.of("panel.relicforge.troupe.puppets", ps.size(), spec.fingers())),
                Widgets.choice(PICK, null, rows, Integer.toString(pick), true).with("view", true));

        Puppet p = ps.get(pick);
        List<Widget> mid = new ArrayList<>();
        mid.add(Widgets.heading(name(p)));
        mid.add(Widgets.input(NAME, Txt.of("panel.relicforge.troupe.name"), p.name(), Puppet.NAME_MAX, true));
        List<Map<String, Object>> rigs = new ArrayList<>();
        for (String r : Rigs.allowedFor(spec.rank())) rigs.add(Widgets.option(r, Txt.of("panel.relicforge.troupe.rig." + r)));
        if (!Rigs.allowed(p.rig(), spec.rank())) rigs.add(Widgets.option(p.rig(), Txt.of("panel.relicforge.troupe.rig." + p.rig())));
        mid.add(Widgets.cycle(RIG, Txt.of("panel.relicforge.troupe.rig"), rigs, p.rig(), true));
        mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.troupe.rig." + p.rig() + ".desc"), MUTED)));
        mid.add(Widgets.gauge(p.broken() ? Txt.of("panel.relicforge.troupe.broken") : Txt.of("panel.relicforge.troupe.condition",
                Math.round(p.condition() * 100)), p.condition(), 1, p.broken() ? BROKEN : WHOLE));
        int cost = p.mendCost();
        mid.add(Widgets.button(MEND, Txt.of("panel.relicforge.troupe.mend", cost, string), cost > 0 && string >= cost && !out.contains(p.id())));
        if (out.contains(p.id())) mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.troupe.out"), MUTED)));
        else if (pick >= spec.fingers()) mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.troupe.spare"), MUTED)));
        mid.add(Widgets.button(SCRAP, Txt.of("panel.relicforge.troupe.scrap"), true).with("style", "danger").with("confirm", true));

        List<Widget> side = new ArrayList<>();
        side.add(Widgets.heading(Txt.of("panel.relicforge.troupe.look")));
        if (!p.body().isEmpty()) side.add(Widgets.preview("body", p.body(), 118));
        return Widgets.row(new double[] {1.05, 1.25, 0.9}, list, Widgets.column(mid), Widgets.column(side));
    }

    private static Widget bench(Troupe t, PuppetSpec spec, String bodyDraft, List<String> refused) {
        List<Frame> fs = t.frames();
        if (fs.isEmpty()) return Widgets.text(Txt.colored(Txt.of("panel.relicforge.troupe.no_frames"), MUTED));
        ThrallRecipe d = t.draft();
        int base = d.baseIn(fs.size()), used = d.grafts().size(), limit = spec.parts();
        boolean canGraft = limit > 0 && fs.size() > 1;

        List<Map<String, Object>> frames = new ArrayList<>();
        for (int i = 0; i < fs.size(); i++) frames.add(Widgets.option(Integer.toString(i), frameName(fs.get(i))));
        Widget left = Widgets.column(Widgets.heading(Txt.of("panel.relicforge.troupe.frames", fs.size(), spec.workshop())),
                Widgets.choice(BASE, null, frames, Integer.toString(base), true));

        List<Widget> mid = new ArrayList<>();
        mid.add(Widgets.heading(Txt.of("panel.relicforge.troupe.parts", used, limit)));
        for (String slot : OssuaryPanel.PART_SLOTS) {
            int donor = donorOf(d, slot);
            List<Map<String, Object>> opts = new ArrayList<>();
            opts.add(Widgets.option("-1", Txt.of("screen.relicforge.ossuary.own")));
            for (int i = 0; i < fs.size(); i++) if (i != base) opts.add(Widgets.option(Integer.toString(i), frameName(fs.get(i))));
            mid.add(Widgets.cycle(SLOT + slot, Txt.of("panel.relicforge.ossuary.slot." + slot), opts, Integer.toString(donor),
                    canGraft && (donor >= 0 || used < limit)));
        }
        List<Map<String, Object>> rigs = new ArrayList<>();
        for (String r : Rigs.allowedFor(spec.rank())) rigs.add(Widgets.option(r, Txt.of("panel.relicforge.troupe.rig." + r)));
        String rig = Rigs.orDefault(t.draftRig(), spec.rank());
        mid.add(Widgets.cycle(DRAFT_RIG, Txt.of("panel.relicforge.troupe.rig"), rigs, rig, true));
        String why = t.refusal(spec);
        // A part that won't take (listed in red beside the preview) would still spend its frame: take it off first.
        if (why == null && !refused.isEmpty()) why = "graft";
        mid.add(Widgets.button(BUILD, Txt.of("panel.relicforge.troupe.build", spent(t, spec)), why == null).with("style", "primary"));
        if (why != null) mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.troupe.why." + why), BROKEN)));
        mid.add(Widgets.button(RESET, Txt.of("screen.relicforge.ossuary.reset"), !d.none()).with("style", "danger"));

        List<Widget> side = new ArrayList<>();
        side.add(Widgets.heading(Txt.of("panel.relicforge.troupe.next")));
        if (bodyDraft != null) side.add(Widgets.preview("body", bodyDraft, 118));
        for (String r : refused.subList(0, Math.min(3, refused.size()))) side.add(Widgets.text(Txt.colored(Txt.lit(r), BROKEN)));
        if (limit == 0) side.add(Widgets.text(Txt.colored(Txt.of("screen.relicforge.ossuary.no_grafts"), MUTED)));
        return Widgets.row(new double[] {1.05, 1.25, 0.9}, left, Widgets.column(mid), Widgets.column(side));
    }

    /** {@code action} (already checked against the page) applied. View-only actions never reach here. */
    public static Outcome apply(Troupe t, PuppetSpec spec, String bodyDraft, PanelAction action, Map<String, String> view) {
        String w = action.widget(), v = action.value();
        Set<Long> none = Set.of();
        List<Puppet> ps = t.puppets();
        int pick = picked(view, ps.size());
        switch (w) {
            case NAME -> {
                return ps.isEmpty() ? new Outcome(t, 0, none) : new Outcome(t.withPuppet(pick, ps.get(pick).withName(v)), 0, none);
            }
            case RIG -> {
                if (ps.isEmpty() || !Rigs.allowed(v, spec.rank()) || ps.get(pick).rig().equals(v)) return new Outcome(t, 0, none);
                Puppet p = ps.get(pick);
                return new Outcome(t.withPuppet(pick, p.withRig(v)), 0, Set.of(p.id()));
            }
            case MEND -> {
                return ps.isEmpty() ? new Outcome(t, 0, none) : new Outcome(t, ps.get(pick).id(), none);
            }
            case SCRAP -> {
                if (ps.isEmpty()) return new Outcome(t, 0, none);
                return new Outcome(t.scrap(pick, spec.workshop()), 0, Set.of(ps.get(pick).id()));
            }
            case BUILD -> {
                return new Outcome(bodyDraft == null ? t : t.build(spec, bodyDraft), 0, none);
            }
            case DRAFT_RIG -> {
                return new Outcome(Rigs.allowed(v, spec.rank()) ? t.withDraftRig(v) : t, 0, none);
            }
            default -> {
                return new Outcome(t.withDraft(draft(t, spec, w, v, view)), 0, none);
            }
        }
    }

    /** The bench's grafting, as the ossuary does it (same widgets, same rules). */
    private static ThrallRecipe draft(Troupe t, PuppetSpec spec, String w, String v, Map<String, String> view) {
        int size = t.frames().size();
        ThrallRecipe r = t.draft();
        int n;
        try {
            n = v.isEmpty() ? 0 : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return r;
        }
        if (w.equals(BASE)) {
            if (n < 0 || n >= size) return r;
            r = r.withBase(n);
            for (ThrallRecipe.Graft g : List.copyOf(r.grafts())) {
                if (g.donor() == n && !g.slot().equals(Grafting.GROWTH)) r = r.withoutGraft(g.slot());
            }
        } else if (w.startsWith(SLOT)) {
            String slot = w.substring(SLOT.length());
            if (!OssuaryPanel.PART_SLOTS.contains(slot)) return r;
            if (n < 0) r = r.withoutGraft(slot);
            else if (n < size && n != r.baseIn(size)) r = r.withGraft(slot, n);
            else return r;
        } else if (w.equals(RESET)) {
            r = ThrallRecipe.NONE;
        } else {
            return r;
        }
        r = r.within(size);
        if (r.grafts().size() > spec.parts()) r = new ThrallRecipe(r.base(), r.grafts().subList(0, spec.parts()));
        return r;
    }

    /** How many frames building the draft would spend. */
    static int spent(Troupe t, PuppetSpec spec) {
        if (t.frames().isEmpty()) return 0;
        java.util.Set<Integer> s = new java.util.TreeSet<>();
        s.add(t.draft().baseIn(t.frames().size()));
        int n = 0;
        for (ThrallRecipe.Graft g : t.draft().grafts()) {
            if (n++ >= spec.parts()) break;
            s.add(g.donor());
        }
        return s.size();
    }

    static int picked(Map<String, String> view, int size) {
        try {
            int i = Integer.parseInt(view.getOrDefault(PICK, "0"));
            return i >= 0 && i < size ? i : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int donorOf(ThrallRecipe recipe, String slot) {
        for (ThrallRecipe.Graft g : recipe.grafts()) if (g.slot().equals(slot)) return g.donor();
        return -1;
    }

    /** A puppet's name as shown: what its puppeteer called it, else "Marionette of a Zombie". */
    public static Map<String, Object> name(Puppet p) {
        Map<String, Object> n = p.name().isEmpty() ? Txt.of("entity.relicforge.puppet", Txt.of(p.frame().name())) : Txt.lit(p.name());
        return p.frame().boss() ? Txt.colored(n, BOSS) : n;
    }

    private static Map<String, Object> row(Puppet p, int i, PuppetSpec spec, Set<Long> out) {
        Map<String, Object> state = p.broken() ? Txt.colored(Txt.of("panel.relicforge.troupe.broken"), BROKEN)
                : out.contains(p.id()) ? Txt.colored(Txt.of("panel.relicforge.troupe.row_out", Math.round(p.condition() * 100)), WHOLE)
                : Txt.of("panel.relicforge.troupe.row", Math.round(p.condition() * 100));
        Map<String, Object> row = Txt.of("panel.relicforge.troupe.entry", name(p), state);
        return i >= spec.fingers() ? Txt.colored(row, MUTED) : row;
    }

    private static Map<String, Object> frameName(Frame f) {
        Map<String, Object> n = Txt.of(f.name());
        return f.boss() ? Txt.colored(n, BOSS) : n;
    }
}
