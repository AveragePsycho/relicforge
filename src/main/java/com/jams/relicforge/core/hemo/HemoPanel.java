package com.jams.relicforge.core.hemo;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The reservoir as a relic panel page (rf443): how full it is and with what blood, which blood a cast spends first
 * (and so which rider its forms carry), which form a bloodshaping cast takes, and on a Mythic relic the Blood Moon.
 * Built and applied here, pure, like the ossuary page ({@code core.summon.OssuaryPanel}).
 */
public final class HemoPanel {
    private HemoPanel() {}

    public static final String PAGE = "reservoir";
    public static final String ATTUNE = "attune", FORM = "form", MOON = "blood_moon";
    private static final int GAUGE = 0xB0141E, MUTED = 0x8A8070, READY = 0xFF5A4A;

    /**
     * What the Blood Moon is doing for this player: {@code active} while one holds, else {@code restSeconds} until it
     * can rise again (0: rested).
     */
    public record Moon(boolean active, int restSeconds) {
        public static final Moon RESTED = new Moon(false, 0);
    }

    public static Page page(Reservoir r, HemoSpec spec, int tier, Moon moon) {
        double total = r.total();
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.reservoir.blood")));
        left.add(Widgets.gauge(Txt.of("panel.relicforge.reservoir.gauge", Txt.number(total), Txt.number(spec.capacity())),
                total, spec.capacity(), GAUGE));
        boolean any = false;
        for (BloodType t : BloodType.values()) {
            double v = r.of(t);
            if (v <= 1e-6) continue;
            any = true;
            left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.reservoir.held", Txt.of(t.langKey()), Txt.number(v)), lighten(t.rgb()))));
        }
        if (!any) left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.reservoir.dry"), MUTED)));
        left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.reservoir.fill", com.jams.relicforge.core.signature.SignatureText.percent(spec.drink())), MUTED)));

        List<Widget> right = new ArrayList<>();
        right.add(Widgets.heading(Txt.of("panel.relicforge.reservoir.attune")));
        List<Map<String, Object>> types = new ArrayList<>();
        for (BloodType t : BloodType.values()) types.add(Widgets.option(t.id(), Txt.colored(Txt.of(t.langKey()), lighten(t.rgb()))));
        right.add(Widgets.cycle(ATTUNE, null, types, r.attune().id(), true));
        right.add(Widgets.text(Txt.colored(Txt.of("hemo.relicforge.rider." + r.attune().rider()), MUTED)));
        if (spec.forms()) {
            right.add(Widgets.heading(Txt.of("panel.relicforge.reservoir.form")));
            List<Map<String, Object>> forms = new ArrayList<>();
            for (BloodForm f : BloodForm.unlocked(tier)) forms.add(Widgets.option(f.id(), Txt.of(f.langKey())));
            right.add(Widgets.choice(FORM, null, forms, formIn(r.form(), tier).id(), true));
            right.add(Widgets.text(Txt.colored(Txt.of(formIn(r.form(), tier).langKey() + ".what"), MUTED)));
        }
        if (spec.moon() > 0) {
            right.add(Widgets.heading(Txt.of("panel.relicforge.reservoir.moon")));
            boolean full = total >= spec.capacity() * HemoSpec.MOON_FILL - 1e-6;
            Map<String, Object> state = moon.active() ? Txt.colored(Txt.of("panel.relicforge.reservoir.moon.active"), READY)
                    : moon.restSeconds() > 0 ? Txt.colored(Txt.of("panel.relicforge.reservoir.moon.rest", moon.restSeconds()), MUTED)
                    : full ? Txt.colored(Txt.of("panel.relicforge.reservoir.moon.ready"), READY)
                    : Txt.colored(Txt.of("panel.relicforge.reservoir.moon.thirsty", Txt.number(spec.capacity() * HemoSpec.MOON_FILL)), MUTED);
            right.add(Widgets.text(state));
            right.add(Widgets.button(MOON, Txt.of("panel.relicforge.reservoir.moon.raise", Txt.number(spec.moon())), moonReady(r, spec, moon))
                    .with("style", "danger"));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.reservoir"),
                Widgets.row(new double[] {1.1, 1.2}, Widgets.column(left), Widgets.column(right)));
    }

    /** Whether the Blood Moon button may be pressed. */
    public static boolean moonReady(Reservoir r, HemoSpec spec, Moon moon) {
        return spec.moon() > 0 && !moon.active() && moon.restSeconds() <= 0 && r.total() >= spec.capacity() * HemoSpec.MOON_FILL - 1e-6;
    }

    /**
     * {@code action} (already checked against the page) applied to the reservoir. The Blood Moon button is the
     * caller's to carry out ({@link #MOON}); it leaves the reservoir as it is here.
     */
    public static Reservoir apply(Reservoir r, HemoSpec spec, int tier, PanelAction action) {
        String w = action.widget(), v = action.value();
        if (w.equals(ATTUNE)) {
            BloodType t = BloodType.orNull(v);
            return t == null ? r : r.withAttune(t);
        }
        if (w.equals(FORM) && spec.forms()) {
            for (BloodForm f : BloodForm.unlocked(tier)) if (f.id().equals(v)) return r.withForm(f);
        }
        return r;
    }

    /** The form a cast takes: the one picked, or Lance if the relic can't take it (a lower tier). */
    public static BloodForm formIn(BloodForm picked, int tier) {
        return BloodForm.unlocked(tier).contains(picked) ? picked : BloodForm.LANCE;
    }

    /** Dark bloods are hard to read on walnut: lift them toward pink. */
    static int lighten(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        r = r + (255 - r) * 2 / 5;
        g = g + (255 - g) * 2 / 5;
        b = b + (255 - b) * 2 / 5;
        return (r << 16) | (g << 8) | b;
    }
}
