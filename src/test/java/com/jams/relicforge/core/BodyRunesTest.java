package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.BodyRunes;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.Ground;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Armour and flesh awling: which runes a body takes, how many, and what flesh costs. */
class BodyRunesTest {
    private static final Focus FIRE = new Focus(Set.of("relic", "bolt", "projectile", "element:fire"), 20);
    private static final Awl IRON = new Awl(2, 2, Set.of()), RED = new Awl(2, 2, Set.of(BodyRunes.FLESH_FAMILY));

    private static List<Stroke> carve(RuneBook book, String... ids) {
        List<Stroke> out = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            RuneDef r = book.get(ids[i]);
            assertNotNull(r, ids[i]);
            out.add(Stroke.draw(r.shape(), new Hex(0, i * 3), i % 6));
        }
        return out;
    }

    private static ArrayCompiler.Result compile(RuneBook book, Awl awl, Focus focus, Ground g, String... ids) {
        return ArrayCompiler.compile(carve(book, ids), book, awl, focus, g);
    }

    private static Set<String> keys(ArrayCompiler.Result r) {
        Set<String> out = new TreeSet<>();
        for (ArrayCompiler.Problem p : r.problems()) out.add(p.key());
        return out;
    }

    @Test
    void bodiesTakeBearerRunesAndRefuseBlockRunes() throws Exception {
        RuneBook book = RuneTest.shipped();
        assertTrue(compile(book, IRON, FIRE, Ground.ARMOUR, "struck", "emit").ok());
        assertTrue(compile(book, IRON, null, Ground.ARMOUR, "wounded", "mend", "harden").ok());
        assertTrue(compile(book, IRON, FIRE, Ground.ARMOUR, "blow", "slow", "emit").ok());
        assertTrue(compile(book, IRON, FIRE, Ground.FLESH, "casting", "surge").ok());
        assertTrue(compile(book, IRON, FIRE, Ground.ARMOUR, "ward", "monsters", "spike").ok());
        assertEquals(Set.of("body_when"), keys(compile(book, IRON, FIRE, Ground.ARMOUR, "pressure", "emit")));
        assertEquals(Set.of("body_when"), keys(compile(book, IRON, null, Ground.FLESH, "hearing", "mend")));
        assertEquals(Set.of("body_who"), keys(compile(book, new Awl(2, 2, Set.of("wright")), FIRE, Ground.ARMOUR, "struck", "items", "emit")));
        assertEquals(Set.of("body_what"), keys(compile(book, IRON, null, Ground.ARMOUR, "struck", "signal")));
        // A block has no bearer.
        assertEquals(Set.of("seal_only"), keys(compile(book, IRON, FIRE, Ground.FACE, "blow", "emit")));
        assertEquals(Set.of("body_only"), keys(compile(book, IRON, null, Ground.FACE, "struck", "mend")));
        assertEquals(Set.of("seal_only"), keys(compile(book, IRON, null, Ground.FACE, "wounded", "signal")));
        // A struck or blow trigger with a targeting action picks enemies, as a trap does.
        assertEquals(List.of("enemies"), compile(book, IRON, FIRE, Ground.ARMOUR, "struck", "emit").program().filters());
        assertFalse(compile(book, IRON, null, Ground.ARMOUR, "wounded", "mend").program().picks());
    }

    @Test
    void armourAndFleshHoldFewerRunesThanAWall() throws Exception {
        RuneBook book = RuneTest.shipped();
        for (int rank = 0; rank <= 4; rank++) {
            Awl a = new Awl(4, rank, Set.of());
            assertTrue(Ground.ARMOUR.maxRunes(a) <= Ground.FACE.maxRunes(a));
            assertTrue(Ground.FLESH.maxRunes(a) <= Ground.ARMOUR.maxRunes(a));
            assertTrue(Ground.FLESH.maxRunes(a) >= 3, "room for a when, a who and a what");
        }
        Awl common = new Awl(2, 0, Set.of());
        assertEquals(Set.of("too_many"), keys(compile(book, common, null, Ground.FLESH, "wounded", "mend", "harden", "surge")));
        assertTrue(compile(book, common, FIRE, Ground.FACE, "struck", "snare", "slow", "emit").ok());
    }

    @Test
    void fleshHitsHarderRestsLessAndBleeds() throws Exception {
        RuneBook book = RuneTest.shipped();
        Program worn = compile(book, IRON, FIRE, Ground.ARMOUR, "struck", "emit").program();
        Program flesh = compile(book, RED, FIRE, Ground.FLESH, "struck", "emit").program();
        assertEquals(1, worn.mods().power(), 1e-9);
        assertEquals(BodyRunes.FLESH_POWER, flesh.mods().power(), 1e-9);
        assertTrue(flesh.restTicks() < worn.restTicks());
        assertTrue(flesh.restTicks() >= ArrayCompiler.MIN_REST);
        assertEquals(worn.cost(), flesh.cost(), 1e-9, "the charge it would cost is the same; flesh pays it in blood");
        double blood = BodyRunes.bloodCost(flesh);
        assertTrue(blood > 0 && blood < 3, "a firing costs a little health: " + blood);
        assertTrue(flesh.lines().stream().anyMatch(l -> "rune.relicforge.line.blood".equals(l.get("k"))), flesh.lines().toString());
        assertTrue(worn.lines().stream().anyMatch(l -> "rune.relicforge.line.cost".equals(l.get("k"))));
        // Never below the floor.
        assertTrue(BodyRunes.canBleed(20, blood));
        assertFalse(BodyRunes.canBleed(BodyRunes.MIN_HEALTH + 0.1, 0.5));
        // Each rune held takes from the most health; a body can't take so many it would be left with nothing.
        assertEquals(3, BodyRunes.tax(3));
        assertTrue(BodyRunes.roomFor(20, 8));
        assertFalse(BodyRunes.roomFor(8, 6));
    }

    @Test
    void theFleshSlateNeedsTheRightAwlAndAStrongEnoughBody() throws Exception {
        RuneBook book = RuneTest.shipped();
        Map<String, String> view = new HashMap<>();
        SlatePanel.setDraft(view, carve(book, "wounded", "mend"));
        SlatePanel.State plain = flesh(IRON, 20, 20);
        assertEquals("flesh_awl", SlatePanel.carveProblem(plain, SlatePanel.draft(view), book));
        assertNull(SlatePanel.carveProblem(flesh(RED, 20, 20), SlatePanel.draft(view), book));
        assertEquals("flesh_weak", SlatePanel.carveProblem(flesh(RED, 2.5, 20), SlatePanel.draft(view), book));
        assertEquals("flesh_room", SlatePanel.carveProblem(flesh(RED, 5, 5), SlatePanel.draft(view), book));
        // No pouring into flesh, and a block's rune crumbles as it's drawn.
        assertNull(SlatePanel.apply(flesh(RED, 20, 20), book, new PanelAction("slate", SlatePanel.POUR, ""), new HashMap<>()));
        Stroke pressure = Stroke.draw(book.get("pressure").shape(), new Hex(-2, 0), 0);
        SlatePanel.Change c = SlatePanel.apply(flesh(RED, 20, 20), book, new PanelAction("slate", SlatePanel.SLATE, pressure.encode()),
                new HashMap<>());
        assertEquals("crumble", c.what());
        assertEquals("body_when", c.value());
        assertNotNull(SlatePanel.page(flesh(RED, 20, 20), book, view));
    }

    private static SlatePanel.State flesh(Awl awl, double health, double max) {
        return new SlatePanel.State("minecraft:pink_terracotta", List.of(), awl, true, true, null, null, 0, 0,
                List.of(new SlatePanel.Candidate(3, Txt.lit("Ember Knot"))), Ground.FLESH, health, max);
    }
}
