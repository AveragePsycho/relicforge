package com.jams.relicforge.core.dream;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Dreamwalker relic's page on its relic panel (the G key): the dream you're in (its waves, its fears, its time, and a
 * way out), what the next dream is walked for, and the trophy shelf. Pure: the runtime (dream.DreamService) says whether
 * a dream is under way and carries out the click.
 */
public final class DreamPanel {
    private DreamPanel() {}

    public static final String PAGE = "dreamwalker";
    public static final String TAKE = "take", WAKE = "wake";
    /** The shelf shows this many trophies. */
    public static final int SHELF = 12;
    private static final int MUTED = 0x8A8070, BOSS = 0xE0B040, DREAMY = 0xA898E0;

    /** A dream under way: its theme, the wave the walkers are on of how many, fears still standing, seconds left. */
    public record Dreaming(String theme, Map<String, Object> dreamer, int wave, int waves, int fearsLeft, int secondsLeft) {}

    public static Page page(DreamSpec spec, DreamJournal journal, Dreaming dreaming) {
        List<Widget> col = new ArrayList<>();
        if (dreaming != null) {
            col.add(Widgets.heading(Txt.colored(Txt.of("panel.relicforge.dreamwalker.in", dreaming.dreamer(),
                    Txt.of("panel.relicforge.dreamwalker.theme." + dreaming.theme())), DREAMY)));
            col.add(Widgets.gauge(Txt.of("panel.relicforge.dreamwalker.time", dreaming.secondsLeft()), dreaming.secondsLeft(), spec.dreamSeconds(), DREAMY));
            col.add(Widgets.text(Txt.of("panel.relicforge.dreamwalker.wave", dreaming.wave(), dreaming.waves(), dreaming.fearsLeft())));
            col.add(Widgets.button(WAKE, Txt.of("panel.relicforge.dreamwalker.wake"), true).with("style", "danger").with("confirm", true));
        }

        List<Map<String, Object>> takes = new ArrayList<>();
        for (String t : DreamJournal.TAKES) takes.add(Widgets.option(t, Txt.of("panel.relicforge.dreamwalker.take." + t)));
        col.add(Widgets.choice(TAKE, Txt.of("panel.relicforge.dreamwalker.takes"), takes, journal.take(), dreaming == null));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.dreamwalker.takes_does." + journal.take(),
                DreamSpec.memoryRolls(spec.rewardWith(journal.kinds())), Math.round(DreamSpec.WEAKNESS_SECONDS * spec.rewardWith(journal.kinds()))), MUTED)));

        col.add(Widgets.heading(Txt.of("panel.relicforge.dreamwalker.shelf", journal.kinds(), journal.total())));
        if (journal.trophies().isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.dreamwalker.empty"), MUTED)));
        } else {
            List<Map.Entry<String, Integer>> shelf = journal.shelf();
            for (int i = 0; i < Math.min(SHELF, shelf.size()); i++) {
                Map.Entry<String, Integer> e = shelf.get(i);
                boolean boss = journal.bosses().contains(e.getKey());
                Map<String, Object> line = Txt.of("panel.relicforge.dreamwalker.trophy", entity(e.getKey()), e.getValue());
                col.add(Widgets.text(boss ? Txt.colored(line, BOSS) : line));
            }
            if (shelf.size() > SHELF) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.dreamwalker.more", shelf.size() - SHELF), MUTED)));
            int pct = (int) Math.round(Math.min(DreamSpec.LORE_MAX, DreamSpec.LORE * journal.kinds()) * 100);
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.dreamwalker.lore", pct), MUTED)));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.dreamwalker"), Widgets.column(col));
    }

    /** A creature kind's name by its vanilla-style lang key ("entity.minecraft.zombie"). */
    public static Map<String, Object> entity(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) return Txt.lit(id);
        return Txt.of("entity." + id.substring(0, colon) + "." + id.substring(colon + 1));
    }
}
