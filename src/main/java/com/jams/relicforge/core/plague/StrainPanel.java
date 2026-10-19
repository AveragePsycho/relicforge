package com.jams.relicforge.core.plague;

import com.jams.relicforge.core.rite.ContagionRite;
import com.jams.relicforge.core.rite.Rite;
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
 * A Contagion relic's page on its relic panel (the G key): the strain as it stands, its points, how many hosts carry it
 * now and how many it has taken in all; from Fabled up a button beside every symptom and way to spread buys its next
 * tier; Mythic adds the pandemic switch. Ending the outbreak cures every host at once. Pure: plague.ContagionService
 * hands it the strain and carries out the {@link Change}.
 */
public final class StrainPanel {
    private StrainPanel() {}

    public static final String PAGE = "plague";
    public static final String EVOLVE = "evolve", PANDEMIC = "pandemic", PURGE = "purge", RESET = "reset";
    private static final String EVOLVE_PREFIX = EVOLVE + ".";
    private static final int MUTED = 0x8A8070, SICK = 0x9FC24A, HOT = 0xD86A4A;

    /** What the player asked for: {@link #EVOLVE} (id), {@link #PANDEMIC} ("true"/"false"), {@link #PURGE} or {@link #RESET}. */
    public record Change(String what, String value) {}

    /**
     * @param name      the signature's name
     * @param base      where the rite started it
     * @param hostsNow  creatures carrying it now
     * @param refDamage the relic's damage per hit, for the symptoms' numbers
     */
    public static Page page(String name, Rite rite, Strain strain, Strain base, int hostsNow, double refDamage) {
        boolean evolves = rite.flag("evolve");
        int cap = PlagueRules.cap(rite.integer("hosts", 8), strain.pandemic());
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.lit(name)));
        col.add(Widgets.text(Txt.of("panel.relicforge.plague.tally", (int) Math.floor(strain.points() + 1e-9), strain.infected())));
        col.add(Widgets.gauge(Txt.of("panel.relicforge.plague.hosts", hostsNow, cap), hostsNow, Math.max(1, cap),
                strain.pandemic() ? HOT : SICK));

        double power = refDamage * rite.num("power", 1);
        col.add(Widgets.heading(Txt.of("panel.relicforge.plague.symptoms")));
        for (String id : PlagueRules.SYMPTOMS) {
            int t = strain.tier(id);
            Map<String, Object> line = t > 0 ? txt(ContagionRite.symptomLine(id, t, power))
                    : Txt.colored(Txt.of("panel.relicforge.plague.lacks", Txt.of("panel.relicforge.plague.name." + id)), MUTED);
            col.add(evolves ? Widgets.row(new double[] {2.4, 1}, Widgets.text(line), button(strain, id)) : Widgets.text(line));
        }
        col.add(Widgets.heading(Txt.of("panel.relicforge.plague.vectors")));
        for (String id : PlagueRules.VECTORS) {
            int t = strain.tier(id);
            Map<String, Object> line = t > 0 ? txt(ContagionRite.vectorLine(id, t))
                    : Txt.colored(Txt.of("panel.relicforge.plague.lacks", Txt.of("panel.relicforge.plague.name." + id)), MUTED);
            col.add(evolves ? Widgets.row(new double[] {2.4, 1}, Widgets.text(line), button(strain, id)) : Widgets.text(line));
        }

        if (rite.flag("pandemic")) {
            col.add(Widgets.spacer(4));
            col.add(Widgets.toggle(PANDEMIC, Txt.of("panel.relicforge.plague.pandemic"), strain.pandemic(), true));
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.plague.pandemic_hint", PlagueRules.cap(rite.integer("hosts", 8), true)), MUTED)));
        }
        int spent = strain.spentFrom(base);
        List<Widget> buttons = new ArrayList<>();
        buttons.add(Widgets.button(PURGE, Txt.of("panel.relicforge.plague.purge"), hostsNow > 0).with("style", "danger").with("confirm", true));
        if (evolves) buttons.add(Widgets.button(RESET, Txt.of("panel.relicforge.plague.reset", spent / 2), spent > 0).with("confirm", true));
        col.add(Widgets.row(buttons.toArray(Widget[]::new)));
        col.add(Widgets.text(Txt.colored(Txt.of(evolves ? "panel.relicforge.plague.how" : "panel.relicforge.plague.fixed"), MUTED)));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.plague.safe"), MUTED)));
        return new Page(PAGE, Txt.of("panel.relicforge.plague"), Widgets.column(col));
    }

    private static Widget button(Strain strain, String id) {
        int cost = strain.nextCost(id);
        if (cost < 0) return Widgets.button(EVOLVE_PREFIX + id, Txt.of("panel.relicforge.plague.full"), false);
        String key = strain.tier(id) == 0 ? "panel.relicforge.plague.gain" : "panel.relicforge.plague.evolve";
        Widget b = Widgets.button(EVOLVE_PREFIX + id, Txt.of(key, cost), strain.canEvolve(id));
        return strain.canEvolve(id) ? b.with("style", "primary") : b;
    }

    private static Map<String, Object> txt(SignatureText.Line line) {
        return Txt.of(line.key(), line.args().toArray());
    }

    /** What {@code action} (already checked against the page) asks for, or null for nothing. */
    public static Change apply(Rite rite, Strain strain, Strain base, PanelAction action) {
        String w = action.widget();
        if (w.startsWith(EVOLVE_PREFIX)) {
            String id = w.substring(EVOLVE_PREFIX.length());
            return rite.flag("evolve") && strain.canEvolve(id) ? new Change(EVOLVE, id) : null;
        }
        return switch (w) {
            case PANDEMIC -> {
                boolean on = action.value().equals("true");
                yield rite.flag("pandemic") && on != strain.pandemic() ? new Change(PANDEMIC, String.valueOf(on)) : null;
            }
            case PURGE -> new Change(PURGE, "");
            case RESET -> rite.flag("evolve") && strain.spentFrom(base) > 0 ? new Change(RESET, "") : null;
            default -> null;
        };
    }

    /** The strain after {@code change} (purging leaves it as it is: it's the hosts that are cured). */
    public static Strain changed(Strain strain, Strain base, Change change) {
        return switch (change.what()) {
            case EVOLVE -> {
                Strain s = strain.evolve(change.value());
                yield s == null ? strain : s;
            }
            case PANDEMIC -> strain.withPandemic(change.value().equals("true"));
            case RESET -> strain.resetTo(base);
            default -> strain;
        };
    }
}
