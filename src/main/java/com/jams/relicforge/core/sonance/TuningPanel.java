package com.jams.relicforge.core.sonance;

import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.SonanceRite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The tuning library as a relic panel page (Sonance cornerstone, the G key): the tunings it knows (pick one), the
 * ones it is still hearing, the chord its strike plays and how well it harmonises, and at Mythic the resonance
 * toward the world's note. Built and applied here, pure, so tests can prove every action does what it says.
 */
public final class TuningPanel {
    private TuningPanel() {}

    public static final String PAGE = "tunings";
    public static final String PICK = "pick", ONLY = "only", TOGGLE = "toggle", FORGET = "forget", CLEAR = "clear";
    private static final int CREATURE = 0xE8A86A, BLOCK = 0x9CC8E8, CHORD = 0xF2D36B, MUTED = 0x8A8070, HARMONY = 0x8FD6A0,
            RESONANCE = 0xC08CFF;

    /** The tuning picked in this player's view (0 when none or out of range). */
    public static int picked(TuningLibrary lib, Map<String, String> view) {
        try {
            int i = Integer.parseInt(view.getOrDefault(PICK, "0"));
            return i >= 0 && i < lib.learned().size() ? i : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static Page page(TuningLibrary lib, Rite rite, Map<String, String> view) {
        int capacity = rite.integer("library", 6), need = rite.integer("need", SonanceRite.NEED);
        int maxChord = rite.trigger().equals(Rite.CAST) ? rite.integer("chord", 1) : 0;
        List<Tuning> learned = lib.learned();
        int pick = picked(lib, view);

        // The library: pick a tuning; what it is still hearing below.
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.sonance.library", learned.size(), capacity)));
        if (learned.isEmpty()) {
            left.add(Widgets.text(Txt.colored(Txt.of(maxChord > 0 ? "panel.relicforge.sonance.empty" : "panel.relicforge.sonance.empty_hit", need),
                    MUTED)));
        } else {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (int i = 0; i < learned.size(); i++) {
                Tuning t = learned.get(i);
                Map<String, Object> label = Txt.of(lib.chord().contains(i) ? "panel.relicforge.sonance.entry_chord" : "panel.relicforge.sonance.entry",
                        Txt.of(t.name()), Notes.name(t.note()));
                opts.add(Widgets.option(Integer.toString(i), Txt.colored(label, lib.chord().contains(i) ? CHORD : t.block() ? BLOCK : CREATURE)));
            }
            left.add(Widgets.choice(PICK, null, opts, Integer.toString(pick), true).with("view", true));
        }
        if (!lib.hearing().isEmpty()) {
            left.add(Widgets.heading(Txt.of("panel.relicforge.sonance.hearing")));
            for (Tuning t : lib.hearing()) {
                left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.sonance.hearing_line", Txt.of(t.name()), Math.min(t.heard(), need), need),
                        MUTED)));
            }
        }

        // The picked tuning: what it is and what to do with it.
        List<Widget> mid = new ArrayList<>();
        if (!learned.isEmpty()) {
            Tuning t = learned.get(pick);
            mid.add(Widgets.heading(Txt.of(t.name())));
            mid.add(Widgets.text(Txt.of(t.block() ? "panel.relicforge.sonance.note_block" : "panel.relicforge.sonance.note_creature",
                    Notes.name(t.note()), t.heard())));
            boolean in = lib.chord().contains(pick);
            if (maxChord == 1) {
                mid.add(Widgets.button(ONLY, Txt.of(in ? "panel.relicforge.sonance.struck" : "panel.relicforge.sonance.strike"), !in)
                        .with("style", "primary"));
            } else if (maxChord > 1) {
                mid.add(Widgets.button(TOGGLE, Txt.of(in ? "panel.relicforge.sonance.remove" : "panel.relicforge.sonance.add"), true)
                        .with("style", "primary"));
                mid.add(Widgets.button(ONLY, Txt.of("panel.relicforge.sonance.only"), !(in && lib.chord().size() == 1)));
            } else {
                mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.sonance.rings_twice"), MUTED)));
            }
            mid.add(Widgets.button(FORGET, Txt.of("panel.relicforge.sonance.forget"), true).with("style", "danger").with("confirm", true));
        }

        // The chord, its harmony, and the world's note.
        List<Widget> right = new ArrayList<>();
        if (maxChord > 0) {
            List<Tuning> chord = lib.chordTunings();
            right.add(Widgets.heading(Txt.of(maxChord == 1 ? "panel.relicforge.sonance.note_struck" : "panel.relicforge.sonance.chord",
                    chord.size(), maxChord)));
            if (chord.isEmpty()) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.sonance.no_chord"), MUTED)));
            for (Tuning t : chord) {
                right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.sonance.entry", Txt.of(t.name()), Notes.name(t.note())), CHORD)));
            }
            if (chord.size() > 1) {
                List<Integer> notes = Notes.notes(chord);
                right.add(Widgets.gauge(Txt.of("panel.relicforge.sonance.harmony", (int) Math.round(Notes.harmony(notes) * 100)),
                        Notes.harmony(notes), 1, HARMONY));
                right.add(Widgets.text(Txt.of("panel.relicforge.sonance.power", (int) Math.round(Notes.chordPower(notes) * 100))));
            }
            right.add(Widgets.button(CLEAR, Txt.of("panel.relicforge.sonance.clear"), !chord.isEmpty()));
            if (rite.integer("world", 0) > 0) {
                right.add(Widgets.spacer(4));
                right.add(Widgets.gauge(Txt.of(lib.resonant() ? "panel.relicforge.sonance.world_ready" : "panel.relicforge.sonance.world",
                        lib.resonance(), TuningLibrary.MAX_RESONANCE), lib.resonance(), TuningLibrary.MAX_RESONANCE, RESONANCE));
            }
        }

        Widget body = right.isEmpty()
                ? Widgets.row(new double[] {1.2, 1.0}, Widgets.column(left), Widgets.column(mid))
                : Widgets.row(new double[] {1.2, 1.0, 1.0}, Widgets.column(left), Widgets.column(mid), Widgets.column(right));
        return new Page(PAGE, Txt.of("panel.relicforge.sonance"), body);
    }

    /** {@code action} (already checked against the page) applied to the library. */
    public static TuningLibrary apply(TuningLibrary lib, Rite rite, PanelAction action, Map<String, String> view) {
        int maxChord = rite.trigger().equals(Rite.CAST) ? rite.integer("chord", 1) : 0;
        int pick = picked(lib, view);
        if (lib.learned().isEmpty()) return lib;
        return switch (action.widget()) {
            case ONLY -> maxChord > 0 ? lib.only(pick) : lib;
            case TOGGLE -> lib.toggle(pick, maxChord);
            case FORGET -> {
                view.put(PICK, "0");
                yield lib.forget(pick);
            }
            case CLEAR -> lib.withChord(List.of());
            default -> lib;
        };
    }
}
