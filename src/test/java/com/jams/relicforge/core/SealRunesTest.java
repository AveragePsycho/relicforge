package com.jams.relicforge.core;

import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.alchemy.SealPanel;
import com.jams.relicforge.core.alchemy.SealRunes;
import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Rune seals and array doses (rf114). */
class SealRunesTest {
    private static final Awl STONE = new Awl(1, 0, Set.of()), IRON_RARE = new Awl(2, 2, Set.of()), MYTHIC = new Awl(4, 4, Set.of());

    private static List<Stroke> carve(RuneBook book, String... ids) {
        List<Stroke> out = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            RuneDef r = book.get(ids[i]);
            assertNotNull(r, ids[i]);
            out.add(Stroke.draw(r.shape(), new Hex(0, i * 3), i % 6));
        }
        return out;
    }

    private static Set<String> keys(List<ArrayCompiler.Problem> problems) {
        Set<String> out = new TreeSet<>();
        for (ArrayCompiler.Problem p : problems) out.add(p.key());
        return out;
    }

    @Test
    void aWoundedSealReadsItsLine() throws Exception {
        RuneBook book = RuneTest.shipped();
        SealRunes.Result r = SealRunes.compile(carve(book, "wounded"), book, STONE);
        assertTrue(r.ok(), r.problems().toString());
        assertEquals("wounded", r.seal().when());
        assertEquals(0.4, r.seal().arg(), 1e-9);
        assertEquals(1, r.seal().power(), 1e-9);
        assertEquals(Txt.of("rune.relicforge.seal.when.wounded", 40.0), r.seal().lines().get(0));
    }

    @Test
    void aBetterAwlLeavesRoomForTwists() throws Exception {
        RuneBook book = RuneTest.shipped();
        assertEquals(Set.of("seal_too_many"), keys(SealRunes.compile(carve(book, "struck", "delay"), book, STONE).problems()));
        SealRunes.Result r = SealRunes.compile(carve(book, "struck", "amplify", "every"), book, new Awl(2, 3, Set.of()));
        assertTrue(r.ok(), r.problems().toString());
        assertEquals(1.5, r.seal().power(), 1e-9);
        assertEquals(SealRunes.AMPLIFY_TOXICITY, r.seal().toxic(), 1e-9);
        assertEquals(3, r.seal().every());
        SealRunes.Result d = SealRunes.compile(carve(book, "pulse", "delay"), book, IRON_RARE);
        assertEquals(20, d.seal().delayTicks());
        assertTrue(d.seal().arg() >= 3, "a pulsing seal can't empty a stack in seconds");
    }

    @Test
    void aSealTakesOneBearerTriggerAndNothingElse() throws Exception {
        RuneBook book = RuneTest.shipped();
        assertEquals(Set.of("seal_one_when"), keys(SealRunes.compile(carve(book, "struck", "burning"), book, MYTHIC).problems()));
        assertEquals(Set.of("seal_when"), keys(SealRunes.compile(carve(book, "ward"), book, MYTHIC).problems()));
        assertEquals(Set.of("seal_clause"), keys(SealRunes.compile(carve(book, "struck", "emit"), book, MYTHIC).problems()));
        assertEquals(Set.of("seal_how"), keys(SealRunes.compile(carve(book, "struck", "fork"), book, MYTHIC).problems()));
        assertEquals(Set.of("seal_no_when"), keys(SealRunes.compile(carve(book, "delay"), book, MYTHIC).problems()));
        assertEquals(Set.of("order"), keys(SealRunes.compile(carve(book, "delay", "struck"), book, MYTHIC).problems()));
        assertEquals(Set.of("tier"), keys(SealRunes.compile(carve(book, "casting"), book, new Awl(0, 0, Set.of())).problems()));
    }

    @Test
    void woundedFiresOnceAsHealthCrossesTheLine() {
        assertTrue(SealRunes.crossed(0.5, 0.3, 0.4));
        assertFalse(SealRunes.crossed(0.3, 0.2, 0.4));
        assertFalse(SealRunes.crossed(0.3, 0.5, 0.4));
    }

    @Test
    void sealOnlyTriggersStayOutOfArrays() throws Exception {
        RuneBook book = RuneTest.shipped();
        var r = ArrayCompiler.compile(carve(book, "wounded", "snare"), book, MYTHIC, null);
        assertTrue(keys(r.problems()).contains("seal_only"));
    }

    @Test
    void aFlaskFocusFeedsDoseRunesOnly() throws Exception {
        RuneBook book = RuneTest.shipped();
        Focus flask = new Focus(Set.of(Focus.BREW, "brew_splash"), 0);
        assertTrue(ArrayCompiler.compile(carve(book, "ward", "dose"), book, MYTHIC, flask).ok());
        assertEquals(Set.of("focus_brew"), keys(ArrayCompiler.compile(carve(book, "ward", "emit"), book, MYTHIC, flask).problems()));
        Focus relic = new Focus(Set.of("relic", "element:fire"), 20);
        assertEquals(Set.of("focus_lacks"), keys(ArrayCompiler.compile(carve(book, "ward", "dose"), book, MYTHIC, relic).problems()));
        assertEquals(Set.of("no_focus"), keys(ArrayCompiler.compile(carve(book, "ward", "dose"), book, MYTHIC, null).problems()));
    }

    @Test
    void thePanelPencilsThenPressesAWholeSeal() throws Exception {
        RuneBook book = RuneTest.shipped();
        SealPanel.State s = new SealPanel.State(List.of(), IRON_RARE, Txt.lit("Draught"), Form.DRAUGHT, 3);
        Map<String, String> view = new HashMap<>();
        List<Stroke> want = carve(book, "wounded", "amplify");
        assertNull(SealPanel.apply(s, book, new PanelAction(SealPanel.PAGE, SealPanel.PRESS, ""), view));
        for (Stroke st : want) assertNull(SealPanel.apply(s, book, new PanelAction(SealPanel.PAGE, SealPanel.SLATE, st.encode()), view));
        // The wax is full at this rank.
        var full = SealPanel.apply(s, book, new PanelAction(SealPanel.PAGE, SealPanel.SLATE, carve(book, "delay").get(0).encode()), view);
        assertEquals("seal_too_many", full.value());
        assertEquals(new SlatePanel.Change(SealPanel.PRESS, ""), SealPanel.apply(s, book, new PanelAction(SealPanel.PAGE, SealPanel.PRESS, ""), view));
        assertNotNull(SealPanel.page(s, book, view));
    }

    @Test
    void everySealTextIsTranslated() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        List<String> keys = new ArrayList<>();
        for (String w : com.jams.relicforge.core.rune.RuneTypes.SEAL_WHEN) {
            keys.add("rune.relicforge.seal.when." + w);
            keys.add("tooltip.relicforge.seal.when." + w);
        }
        for (String w : com.jams.relicforge.core.rune.RuneTypes.SEAL_ONLY) keys.add("rune.relicforge.when." + w);
        for (String e : List.of("seal_too_many", "seal_when", "seal_one_when", "seal_how", "seal_clause", "seal_no_when", "seal_only", "focus_brew")) {
            keys.add("rune.relicforge.error." + e);
        }
        for (Form f : Form.values()) {
            keys.add("panel.relicforge.seal.goes." + f.id());
            keys.add("tooltip.relicforge.seal." + f.id());
        }
        for (String k : List.of("panel.relicforge.seal", "panel.relicforge.seal.flasks", "panel.relicforge.seal.room", "panel.relicforge.seal.empty",
                "panel.relicforge.seal.press", "panel.relicforge.seal.break", "panel.relicforge.seal.hint", "rune.relicforge.seal.amplify",
                "rune.relicforge.what.dose", "rune.relicforge.name.dose", "rune.relicforge.name.wounded", "rune.relicforge.name.casting",
                "rune.relicforge.name.burning")) {
            keys.add(k);
        }
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
    }
}
