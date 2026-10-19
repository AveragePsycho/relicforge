package com.jams.relicforge.core.manifest;

import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Manifest spirit's stat sheet as a relic panel page: a point into or out of each of Power, Speed, Range and
 * Durability, what those grades come to, its training, its ability and its deed. Built and applied here, pure, so tests
 * can prove every action does what it says and that no click spends a point it doesn't have.
 */
public final class StandPanel {
    private StandPanel() {}

    public static final String PAGE = "manifest";
    public static final String RAISE = "raise:", LOWER = "lower:", RESET = "reset";
    private static final int GOLD = 0xE8C35A, MUTED = 0x8A8070, EVOLVED = 0xF2E6FF;
    /** Each stat's bar colour on the sheet. */
    private static final int[] COLORS = {0xE8604C, 0x5CC8E8, 0x8BD45C, 0xC8A050};

    public static Page page(Rite rite, int level, StandState s, String name) {
        int free = StandRules.free(rite, level, s), cap = StandRules.cap(s);
        List<Widget> sheet = new ArrayList<>();
        sheet.add(Widgets.heading(Txt.of("panel.relicforge.manifest.sheet", name)));
        sheet.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.manifest.free", free, StandRules.points(rite, level, s)), free > 0 ? GOLD : MUTED)));
        for (int i = 0; i < StandRules.STATS.size(); i++) {
            String stat = StandRules.STATS.get(i);
            int g = s.grade(stat);
            sheet.add(Widgets.row(new double[] {2.2, 0.5, 0.5},
                    Widgets.gauge(Txt.of("panel.relicforge.manifest.stat." + stat, StandRules.letter(g)), g, cap, COLORS[i]),
                    Widgets.button(LOWER + stat, Txt.lit("-"), StandRules.canLower(s, stat)),
                    Widgets.button(RAISE + stat, Txt.lit("+"), StandRules.canRaise(rite, level, s, stat))));
        }
        sheet.add(Widgets.button(RESET, Txt.of("panel.relicforge.manifest.reset"), s.spent() > 0).with("style", "danger"));

        List<Widget> what = new ArrayList<>();
        what.add(Widgets.heading(Txt.of("panel.relicforge.manifest.what")));
        int power = s.grade(StandRules.POWER), speed = s.grade(StandRules.SPEED);
        what.add(Widgets.text(Txt.of("panel.relicforge.manifest.rush", StandRules.blows(speed), pct(StandRules.blowPower(power)),
                num(StandRules.rushWeight(s)))));
        what.add(Widgets.text(Txt.of("panel.relicforge.manifest.reach", num(StandRules.reach(s.grade(StandRules.RANGE), rite.flag("automatic"))))));
        int dur = s.grade(StandRules.DURABILITY);
        what.add(Widgets.text(Txt.of("panel.relicforge.manifest.guard", pct(StandRules.guard(dur)), pct(StandRules.feedback(dur)))));
        int next = StandRules.nextTraining(s.kills());
        what.add(Widgets.text(Txt.colored(next < 0 ? Txt.of("panel.relicforge.manifest.trained", s.kills())
                : Txt.of("panel.relicforge.manifest.training", s.kills(), next), MUTED)));
        String ability = rite.str("ability", "");
        if (!ability.isEmpty()) {
            what.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.manifest.ability." + (s.evolved() ? "absolute" : "plain"),
                    Txt.of("manifest.relicforge.ability." + ability)), s.evolved() ? EVOLVED : GOLD)));
        }
        String deed = rite.str("deed", "");
        if (!deed.isEmpty()) {
            if (s.evolved()) {
                what.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.manifest.evolved"), EVOLVED)));
            } else {
                StandRules.Deed d = StandRules.deed(deed);
                what.add(Widgets.gauge(Txt.of("panel.relicforge.manifest.deed." + deed, num(Math.min(s.deed(), d.goal())), num(d.goal())),
                        Math.min(s.deed(), d.goal()), d.goal(), EVOLVED));
            }
        }
        return new Page(PAGE, Txt.of("panel.relicforge.manifest"), Widgets.row(new double[] {1.2, 1.0}, Widgets.column(sheet), Widgets.column(what)));
    }

    /** {@code action} (already checked against the page) applied to the sheet; anything it can't afford changes nothing. */
    public static StandState apply(Rite rite, int level, StandState s, PanelAction action) {
        String w = action.widget();
        if (w.equals(RESET)) {
            StandState out = s;
            for (String stat : StandRules.STATS) out = out.withGrade(stat, 1);
            return out;
        }
        if (w.startsWith(RAISE)) {
            String stat = w.substring(RAISE.length());
            return StandRules.canRaise(rite, level, s, stat) ? s.withGrade(stat, s.grade(stat) + 1) : s;
        }
        if (w.startsWith(LOWER)) {
            String stat = w.substring(LOWER.length());
            return StandRules.canLower(s, stat) ? s.withGrade(stat, s.grade(stat) - 1) : s;
        }
        return s;
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    private static String num(double v) {
        return v == Math.rint(v) ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }
}
