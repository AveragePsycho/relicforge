package com.jams.relicforge.core.flash;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Flash Marks relic's page on its relic panel (the G key): the mark network. Thrown marks (where each is, pull one
 * out), inked weapons (who carries each, wipe one), ink for the weapon in hand, and where the next flash goes: where
 * you look, or a mark picked here (the only way to a mark in another world). Pure: the runtime (flash.FlashService)
 * finds the marks and carries out the clicks.
 */
public final class FlashPanel {
    private FlashPanel() {}

    public static final String PAGE = "flash_marks";
    public static final String AIM = "aim", LOOK = "look", PULL = "pull_", WIPE = "wipe_", INK = "ink";
    public static final int GOLD = 0xE8C040, MUTED = 0x8A8070;

    /** A mark standing now: its id (as AIM takes it), and words for where it is. */
    public record Spot(String id, Map<String, Object> where) {}

    /** An inked weapon: its ink id, its name, and who has it now (null: nowhere to be found). */
    public record Inked(int id, String name, Map<String, Object> holder) {}

    /**
     * @param holding the name of the weapon in hand that could take ink, or null
     * @param aim     where the next flash goes: {@link #LOOK} or a mark's id
     */
    public static Page page(FlashSpec spec, List<Spot> marks, List<Inked> inks, Map<String, Object> holding, String aim) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.of("panel.relicforge.flash_marks.marks", marks.stream().filter(s -> !s.id().startsWith(INK)).count(), spec.marks())));
        boolean thrown = false;
        for (Spot s : marks) {
            if (s.id().startsWith(INK)) continue;
            thrown = true;
            col.add(Widgets.row(new double[] {4, 1}, Widgets.text(s.where()),
                    Widgets.button(PULL + s.id(), Txt.of("panel.relicforge.flash_marks.pull"), true)));
        }
        if (!thrown) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.flash_marks.none"), MUTED)));
        col.add(Widgets.heading(Txt.of("panel.relicforge.flash_marks.inks", inks.size(), spec.inks())));
        for (Inked i : inks) {
            Map<String, Object> who = i.holder() == null ? Txt.colored(Txt.of("panel.relicforge.flash_marks.lost"), MUTED) : i.holder();
            col.add(Widgets.row(new double[] {4, 1}, Widgets.text(Txt.of("panel.relicforge.flash_marks.inked", Txt.lit(i.name()), who)),
                    Widgets.button(WIPE + i.id(), Txt.of("panel.relicforge.flash_marks.wipe"), true).with("style", "danger")));
        }
        if (holding != null) col.add(Widgets.button(INK, Txt.of("panel.relicforge.flash_marks.ink", holding), true).with("confirm", true));
        else col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.flash_marks.ink_how"), MUTED)));
        if (!marks.isEmpty()) {
            List<Map<String, Object>> options = new ArrayList<>();
            options.add(Widgets.option(LOOK, Txt.of("panel.relicforge.flash_marks.aim_look")));
            boolean found = false;
            for (Spot s : marks) {
                options.add(Widgets.option(s.id(), s.where()));
                found |= s.id().equals(aim);
            }
            col.add(Widgets.heading(Txt.colored(Txt.of("panel.relicforge.flash_marks.next"), GOLD)));
            col.add(Widgets.choice(AIM, Txt.of("panel.relicforge.flash_marks.aim"), options, found ? aim : LOOK, true));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.flash_marks"), Widgets.column(col));
    }
}
