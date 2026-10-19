package com.jams.relicforge.core.fortune;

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
 * A Fortune relic's page on its relic panel (rf446, the G key): the luck meter and any debt, borrowing on
 * or off, paying debt off with experience, the charms set in its slots, the charm case, and on a Mythic,
 * rerolling one of the relic's own shifts once. Pure: the runtime passes what it knows and carries out the
 * {@link Change}.
 */
public final class FortunePanel {
    private FortunePanel() {}

    public static final String PAGE = "fortune";
    public static final String BORROW = "borrow", PAY = "pay", SLOT = "slot:", REROLL = "reroll:";
    /** A slot left empty. */
    public static final String EMPTY = "none";
    public static final int LUCK_RGB = 0xF2C14E, DEBT_RGB = 0x9A62D8, MUTED = 0x8A8070;
    static final int[] GRADE_RGB = {0xB8B2A6, 0xD9E4EE, 0xF2C14E};

    /** What the player asked for: {@link #PAY} levels, a {@link #REROLL} of shift {@code index}, or nothing else. */
    public record Change(String what, int index) {}

    /**
     * @param streakLeft seconds left in a Lucky Streak (0: none)
     * @param levels     the player's experience levels
     * @param shifts     the relic's dormant shifts, described (a Mythic's reroll choices)
     */
    public static Page page(Fortune f, FortuneSpec spec, int streakLeft, int levels, List<Map<String, Object>> shifts) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.gauge(Txt.of("panel.relicforge.fortune.luck", (int) Math.floor(f.luck()), spec.maxLuck()), f.luck(),
                spec.maxLuck(), LUCK_RGB));
        if (f.debt() > 0) {
            col.add(Widgets.gauge(Txt.of("panel.relicforge.fortune.debt", (int) Math.ceil(f.debt()), spec.debtCap()), f.debt(),
                    Math.max(1, spec.debtCap()), DEBT_RGB));
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fortune.misfortune",
                    SignatureText.percent(f.misfortune(spec))), DEBT_RGB)));
        }
        if (streakLeft > 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fortune.streaking", streakLeft), LUCK_RGB)));
        int pay = payable(f, levels);
        col.add(Widgets.row(new double[] {1.4, 1},
                Widgets.toggle(BORROW, Txt.of("panel.relicforge.fortune.borrow", spec.debtCap()), f.borrow(), true),
                Widgets.button(PAY, f.debt() > 0 ? Txt.of("panel.relicforge.fortune.pay", pay)
                        : Txt.of("panel.relicforge.fortune.no_debt"), pay > 0).with("confirm", true)));

        col.add(Widgets.heading(Txt.of("panel.relicforge.fortune.slots", f.slots().size(), spec.slots())));
        List<Map<String, Object>> options = new ArrayList<>();
        options.add(Widgets.option(EMPTY, Txt.of("panel.relicforge.fortune.empty")));
        for (Charm c : Charm.values()) if (f.copies(c) > 0) options.add(Widgets.option(c.id(), charmName(c, f.grade(c))));
        for (int i = 0; i < spec.slots(); i++) {
            String in = i < f.slots().size() ? f.slots().get(i) : EMPTY;
            col.add(Widgets.cycle(SLOT + i, Txt.of("panel.relicforge.fortune.slot", i + 1), options, in, true));
        }

        col.add(Widgets.heading(Txt.of("panel.relicforge.fortune.case")));
        for (Charm c : Charm.values()) {
            int copies = f.copies(c);
            boolean findable = spec.fabled() || Charm.starter().contains(c);
            if (copies <= 0) {
                if (findable) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fortune.unfound", Txt.of(charmKey(c))), MUTED)));
                continue;
            }
            int grade = f.grade(c);
            Map<String, Object> odds = c.bend() == Charm.Bend.FATE
                    ? Txt.of("panel.relicforge.fortune.fate", spec.cost(c, grade), Charm.wishboneRest(grade))
                    : Txt.of("panel.relicforge.fortune.odds", SignatureText.percent(spec.chance(c, grade, false)), spec.cost(c, grade));
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fortune.charm", charmName(c, grade), copies,
                    Txt.of("panel.relicforge.fortune.bend." + c.bend().name().toLowerCase(java.util.Locale.ROOT)), odds,
                    next(copies)), GRADE_RGB[grade])));
        }
        if (!spec.fabled()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.fortune.rare_finds"), MUTED)));

        if (spec.rerolls() > 0) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.fortune.reroll_heading")));
            boolean left = f.rerolled() < spec.rerolls();
            boolean full = f.luck() >= spec.maxLuck();
            for (int i = 0; i < shifts.size(); i++) {
                col.add(Widgets.button(REROLL + i, Txt.of("panel.relicforge.fortune.reroll", shifts.get(i)), left && full)
                        .with("style", "danger").with("confirm", true));
            }
            col.add(Widgets.text(Txt.colored(Txt.of(!left ? "panel.relicforge.fortune.rerolled"
                    : full ? "panel.relicforge.fortune.reroll_ready" : "panel.relicforge.fortune.reroll_full"), MUTED)));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.fortune"), Widgets.column(col));
    }

    /** Copies still wanted for the next grade ("" at gold). */
    static Map<String, Object> next(int copies) {
        if (copies >= Charm.GOLD) return Txt.of("panel.relicforge.fortune.next_gold");
        int to = copies >= Charm.SILVER ? Charm.GOLD : Charm.SILVER;
        return Txt.of(copies >= Charm.SILVER ? "panel.relicforge.fortune.next_to_gold" : "panel.relicforge.fortune.next_to_silver", to - copies);
    }

    public static String charmKey(Charm c) {
        return "charm.relicforge." + c.id();
    }

    /** "Silver Horseshoe" and the like. */
    public static Map<String, Object> charmName(Charm c, int grade) {
        return Txt.of("panel.relicforge.fortune.graded", Txt.of("charm.relicforge.grade." + Charm.GRADES.get(Math.max(0, grade))),
                Txt.of(charmKey(c)));
    }

    /** Levels the player can put toward the debt now: all it takes, or all they have. */
    public static int payable(Fortune f, int levels) {
        return f.debt() <= 0 ? 0 : Math.min(levels, f.levelsToClear());
    }

    /**
     * Applies {@code action} (already checked against the page): a slot or borrowing changes the fortune
     * at once; paying and rerolling come back as a {@link Change} for the runtime (they touch the player
     * and the relic). Returns the fortune after, and the change if any.
     */
    public record Result(Fortune after, Change change) {}

    public static Result apply(Fortune f, FortuneSpec spec, PanelAction action) {
        String w = action.widget();
        if (w.equals(BORROW)) return new Result(f.withBorrow(Boolean.parseBoolean(action.value()) || action.value().equals("1")), null);
        if (w.equals(PAY)) return new Result(f, new Change(PAY, 0));
        if (w.startsWith(SLOT)) {
            int i = parse(w.substring(SLOT.length()));
            if (i < 0) return new Result(f, null);
            return new Result(f.withSlot(i, action.value().equals(EMPTY) ? null : Charm.byId(action.value()), spec), null);
        }
        if (w.startsWith(REROLL)) {
            int i = parse(w.substring(REROLL.length()));
            if (i < 0 || f.rerolled() >= spec.rerolls() || f.luck() < spec.maxLuck()) return new Result(f, null);
            return new Result(f, new Change(REROLL, i));
        }
        return new Result(f, null);
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
