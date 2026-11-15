package com.jams.relicforge.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.ui.SettingsArt;
import com.jams.relicforge.core.ui.SettingsArt.Kind;
import com.jams.relicforge.core.ui.SettingsArt.Part;
import com.jams.relicforge.core.ui.SettingsArt.Row;
import com.jams.relicforge.core.ui.SettingsArt.Tab;
import com.jams.relicforge.core.ui.SettingsArt.Unit;
import com.jams.relicforge.core.ui.SettingsArt.View;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Plan 08: the settings screen's layout, hit-testing and value text. */
class SettingsArtTest {
    private static Row slider(double v, double min, double max, double step, Unit unit) {
        return new Row("s", "relicforge.configgui.client.s", Kind.SLIDER, v, min, max, step, min, unit, List.of(), 0);
    }

    private static Row toggle(boolean on) {
        return new Row("t", "relicforge.configgui.client.t", Kind.TOGGLE, on ? 1 : 0, 0, 1, 1, 1, Unit.TIMES, List.of(), on ? 1 : 0);
    }

    @Test
    void theWindowFitsGuiScaleFourAt1080p() {
        // 1920 x 1080 at GUI scale 4 is 480 x 270.
        assertTrue(SettingsArt.W <= 472 && SettingsArt.H <= 262);
        assertTrue(SettingsArt.FOOT_Y + 30 <= SettingsArt.H - 6, "the footer's three lines fit");
        assertTrue(SettingsArt.PANEL_X + SettingsArt.PANEL_W <= SettingsArt.W - 8);
        int[] lastTab = SettingsArt.tabBox(0, 0, Tab.values().length - 1);
        assertTrue(lastTab[1] + lastTab[3] < SettingsArt.DEFAULTS_Y, "the tabs clear the Defaults plaque");
        assertTrue(SettingsArt.trackX(0) - SettingsArt.PANEL_X > 100, "labels keep room beside a slider");
        int[][] c = SettingsArt.confirmBoxes(0, 0);
        assertTrue(c[0][0] >= 0 && c[0][0] + c[0][2] <= SettingsArt.W && c[0][1] + c[0][3] <= SettingsArt.H);
    }

    @Test
    void theMouseFindsTabsRowsAndControls() {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < 11; i++) rows.add(i % 2 == 0 ? slider(1, 0, 2, 0.1, Unit.TIMES) : toggle(true));
        int[] t = SettingsArt.tabBox(0, 0, 3);
        assertEquals(new SettingsArt.Hover(Part.TAB, 3, -1), SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, false, t[0] + 4, t[1] + 4), 0, 0));
        int[] d = SettingsArt.defaultsBox(0, 0);
        assertEquals(Part.DEFAULTS, SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, false, d[0] + 2, d[1] + 2), 0, 0).part());
        // A slider's row is only a row off its track; a lever takes a press anywhere on its row.
        int[] r0 = SettingsArt.rowBox(0, 0, 0, 0);
        assertEquals(new SettingsArt.Hover(Part.ROW, -1, 0), SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, false, r0[0] + 3, r0[1] + 5), 0, 0));
        int[] track = SettingsArt.controlBox(0, 0, rows.get(0), 0, 0);
        assertEquals(new SettingsArt.Hover(Part.CONTROL, -1, 0),
                SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, false, track[0] + 10, track[1] + 5), 0, 0));
        int[] r1 = SettingsArt.rowBox(0, 0, 1, 0);
        assertEquals(new SettingsArt.Hover(Part.CONTROL, -1, 1), SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, false, r1[0] + 3, r1[1] + 5), 0, 0));
        // Scrolled by three, the top band is row 3, and row 0 is out of sight.
        assertNull(SettingsArt.rowBox(0, 0, 0, 3));
        assertEquals(3, SettingsArt.hit(new View(Tab.EFFECTS, rows, 3, -1, false, r1[0] + 3, r0[1] + 5), 0, 0).row());
        assertEquals(3, SettingsArt.maxScroll(11));
        assertEquals(0, SettingsArt.maxScroll(5));
        // With the confirm up, only its buttons answer.
        int[][] c = SettingsArt.confirmBoxes(0, 0);
        assertEquals(Part.RESET, SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, true, c[1][0] + 2, c[1][1] + 2), 0, 0).part());
        assertEquals(Part.KEEP, SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, true, c[2][0] + 2, c[2][1] + 2), 0, 0).part());
        assertEquals(Part.WINDOW, SettingsArt.hit(new View(Tab.EFFECTS, rows, 0, -1, true, t[0] + 4, t[1] + 4), 0, 0).part());
    }

    @Test
    void slidersSnapToTheirStepsAndReachBothEnds() {
        Row r = slider(1, 0.1, 3, 0.1, Unit.TIMES);
        assertEquals(1.5, SettingsArt.snap(r, 1.54));
        assertEquals(0.1, SettingsArt.snap(r, -4));
        assertEquals(3.0, SettingsArt.snap(r, 9));
        assertEquals(1.1, SettingsArt.nudge(r, 1));
        assertEquals(0.9, SettingsArt.nudge(r, -1));
        int x = 0, left = SettingsArt.trackX(x);
        assertEquals(0.1, SettingsArt.sliderValue(r, x, left - 20));
        assertEquals(3.0, SettingsArt.sliderValue(r, x, left + SettingsArt.TRACK_W + 20));
        Row ints = slider(24, 4, 64, 1, Unit.BLOCKS);
        assertEquals(34.0, SettingsArt.snap(ints, 33.6));
    }

    @Test
    void valuesReadInTheirOwnUnits() {
        assertEquals("1.5", SettingsArt.number(1.5));
        assertEquals("1", SettingsArt.number(1.0));
        assertEquals("0.25", SettingsArt.number(0.25));
        assertEquals("0.3", SettingsArt.number(0.30000000004));
        assertEquals(SettingsArt.OFF, SettingsArt.valueText(slider(0, 0, 2, 0.1, Unit.TIMES)).key());
        assertEquals("1.5", SettingsArt.valueText(slider(1.5, 0, 2, 0.1, Unit.TIMES)).args()[0]);
        assertEquals(50L, SettingsArt.valueText(slider(0.5, 0, 1, 0.05, Unit.PERCENT)).args()[0]);
        assertEquals(SettingsArt.OFF, SettingsArt.valueText(slider(0, 0, 1, 0.05, Unit.PERCENT)).key());
        // A place on screen at 0 is the left edge, not Off.
        assertEquals(Unit.SHARE.key(), SettingsArt.valueText(slider(0, 0, 1, 0.01, Unit.SHARE)).key());
        assertEquals("24", SettingsArt.valueText(slider(24, 4, 64, 1, Unit.BLOCKS)).args()[0]);
    }

    @Test
    void everyKeyTheScreenDrawsIsTranslated() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        List<String> keys = new ArrayList<>(List.of(SettingsArt.TITLE, SettingsArt.HINT, SettingsArt.DEFAULTS, SettingsArt.ON,
                SettingsArt.OFF, SettingsArt.RESET_LINE, SettingsArt.RESET_GO, SettingsArt.RESET_KEEP, "screen.relicforge.core.settings"));
        for (Tab t : Tab.values()) {
            keys.add(t.key());
            keys.add(t.resetKey());
        }
        for (Unit u : Unit.values()) keys.add(u.key());
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing " + k);
    }
}
