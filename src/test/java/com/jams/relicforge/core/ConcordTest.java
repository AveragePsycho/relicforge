package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.emblem.AttunementGame;
import com.jams.relicforge.core.emblem.Concord;
import com.jams.relicforge.core.emblem.EmblemRules;
import com.jams.relicforge.core.emblem.PurposeTable;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.WorksRules;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Emblems step 3: the Concord's shape and checks, and the Attunement minigame. */
class ConcordTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    private RelicGenome with(String boon, long seed, Rarity rarity) {
        var entry = pool.get(AxisType.BOON, boon).orElseThrow();
        return generator.generateWith(rarity.ordinal() < entry.minRarity().ordinal() ? entry.minRarity() : rarity, seed, Set.of(), entry);
    }

    private static WorksTest.World concord(int tier, int... heights) {
        WorksTest.World w = new WorksTest.World();
        w.frame(0, 0, 0, tier);
        int[][] spots = {{0, -2}, {2, -2}, {2, 0}, {2, 2}, {0, 2}, {-2, 2}, {-2, 0}, {-2, -2}};
        for (int i = 0; i < heights.length; i++) for (int h = 0; h < heights[i]; h++) w.frame(spots[i][0], h, spots[i][1], tier);
        return w;
    }

    @Test
    void aConcordIsAPlinthRingedByPillars() {
        Shapes.Shape s = Shapes.find(ModuleKind.CONCORD, concord(1, 1, 0, 3, 0, 5), new Cell(0, 0, 0), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size());
        assertEquals(List.of(new Cell(0, 0, -2), new Cell(2, 2, 0), new Cell(0, 4, 2)), List.copyOf(s.space()), "pillar tops, clockwise from north");
        assertEquals("concord_top", Shapes.find(ModuleKind.CONCORD, concord(1, 1, 1, 1), new Cell(0, 0, 0), Side.NORTH).problem());
        assertEquals("concord_pillars", Shapes.find(ModuleKind.CONCORD, concord(1, 1, 1), new Cell(0, 0, 0), Side.UP).problem());
        List<Shapes.Pillar> tall = Shapes.concordPillars(concord(1, 7), new Cell(0, 0, 0));
        assertEquals(Shapes.CONCORD_TALLEST, tall.get(0).height(), "no taller counts");
    }

    @Test
    void itsTierCapsItsPillars() {
        assertTrue(Shapes.find(ModuleKind.CONCORD, concord(0, 1, 1, 1), new Cell(0, 0, 0), Side.UP).ok());
        assertEquals("concord_tier", Shapes.find(ModuleKind.CONCORD, concord(0, 1, 1, 1, 1), new Cell(0, 0, 0), Side.UP).problem());
        assertTrue(Shapes.find(ModuleKind.CONCORD, concord(1, 1, 1, 1, 1), new Cell(0, 0, 0), Side.UP).ok());
        assertEquals("concord_tier", Shapes.find(ModuleKind.CONCORD, concord(1, 1, 1, 1, 1, 1), new Cell(0, 0, 0), Side.UP).problem());
        assertTrue(Shapes.find(ModuleKind.CONCORD, concord(2, 1, 1, 1, 1, 1, 1), new Cell(0, 0, 0), Side.UP).ok());
        assertEquals("concord_tier", Shapes.find(ModuleKind.CONCORD, concord(2, 1, 1, 1, 1, 1, 1, 1), new Cell(0, 0, 0), Side.UP).problem());
    }

    @Test
    void theCheckWantsABlankTallPillarsOnePurposeAndMana() throws Exception {
        PurposeTable t = EmblemTest.shipped();
        RelicGenome jump = with("double_jump", 21, Rarity.RARE), glide = with("glide", 32, Rarity.COMMON), map = with("minimap", 33, Rarity.RARE);
        int jumpH = Concord.steps(jump.rarity()), glideH = Concord.steps(glide.rarity());
        List<Concord.Pillar> two = List.of(new Concord.Pillar(jumpH, jump, false), new Concord.Pillar(glideH, glide, false), Concord.Pillar.empty(1));
        double mana = Concord.mana(List.of(jump, glide));
        assertEquals(WorksRules.CONCORD_MANA_PER_STEP * (jumpH + glideH), mana, 1e-9);

        Concord.Check ok = Concord.check(two, true, mana, t, pool);
        assertTrue(ok.ready(), ok.problem() + " " + ok.seats());
        assertEquals("passage", ok.purpose());
        assertEquals(List.of(0, 1), ok.members());
        assertEquals(Concord.Seat.EMPTY, ok.seats().get(2));

        assertEquals("blank", Concord.check(two, false, mana, t, pool).problem());
        assertEquals("mana", Concord.check(two, true, mana - 1, t, pool).problem());
        List<Concord.Pillar> short_ = List.of(new Concord.Pillar(jumpH - 1, jump, false), new Concord.Pillar(glideH, glide, false), Concord.Pillar.empty(5));
        Concord.Check low = Concord.check(short_, true, 1e9, t, pool);
        assertEquals("pillar", low.problem());
        assertEquals(Concord.Seat.SHORT, low.seats().get(0));
        List<Concord.Pillar> off = List.of(new Concord.Pillar(5, jump, false), new Concord.Pillar(5, glide, false), new Concord.Pillar(5, map, false));
        Concord.Check odd = Concord.check(off, true, 1e9, t, pool);
        assertEquals("passage", odd.purpose(), "most of them serve passage");
        assertEquals(Concord.Seat.OFF_PURPOSE, odd.seats().get(2));
        assertEquals("pillar", odd.problem());
        assertEquals("few", Concord.check(List.of(new Concord.Pillar(5, jump, false)), true, 1e9, t, pool).problem());
        List<Concord.Pillar> twice = List.of(new Concord.Pillar(5, jump, false), new Concord.Pillar(5, jump, false), new Concord.Pillar(5, glide, false));
        assertEquals(Concord.Seat.DUPLICATE, Concord.check(twice, true, 1e9, t, pool).seats().get(1));
        List<Concord.Pillar> junk = List.of(new Concord.Pillar(5, jump, false), new Concord.Pillar(5, glide, false), new Concord.Pillar(5, null, true));
        assertEquals(Concord.Seat.NOT_RELIC, Concord.check(junk, true, 1e9, t, pool).seats().get(2));
    }

    /** Strikes as each notch comes nearest the top, once a pass: a steady hand. */
    private static List<Integer> play(AttunementGame g) {
        List<Integer> strikes = new ArrayList<>();
        int[] last = new int[g.rings()];
        java.util.Arrays.fill(last, -1000);
        while (!g.done()) {
            boolean go = false;
            for (int i = 0; i < g.rings(); i++) {
                double now = Math.abs(g.angle(i)), next = Math.abs(g.angleAt(i, 1));
                if (g.open(i) && now <= next && g.ticks() - last[i] > 20) go = true;
            }
            if (go) {
                strikes.add(g.ticks());
                for (int i : g.strike()) last[i] = g.ticks();
            }
            g.tick();
        }
        return strikes;
    }

    private static List<AttunementGame.Ring> rings(int n) {
        List<AttunementGame.Ring> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new AttunementGame.Ring(i % 5, null));
        return out;
    }

    @Test
    void aSteadyHandBindsAndTheServerAgrees() {
        for (int n = 2; n <= 6; n++) {
            AttunementGame live = new AttunementGame(rings(n), null, 1, 1000 + n);
            List<Integer> strikes = play(live);
            assertTrue(live.sealed(), n + " rings bound (" + live.boundCount() + ")");
            assertNotNull(live.grade());
            assertTrue(live.score() >= 0.64, n + " rings scored " + live.score());
            AttunementGame replay = AttunementGame.replay(rings(n), null, 1, 1000 + n, strikes);
            assertEquals(live.score(), replay.score(), 1e-12);
            assertEquals(live.ticks(), replay.ticks());
        }
    }

    @Test
    void doingNothingOrFlailingFails() {
        AttunementGame idle = AttunementGame.replay(rings(3), null, 1, 7, List.of());
        assertFalse(idle.sealed());
        assertNull(idle.grade());
        assertEquals(idle.duration(), idle.ticks());
        List<Integer> spam = new ArrayList<>();
        for (int t = 0; t < 2000; t += 2) spam.add(t);
        AttunementGame flail = AttunementGame.replay(rings(4), null, 1, 7, spam);
        assertTrue(!flail.sealed() || flail.grade().ordinal() <= EmblemRules.Grade.C.ordinal(), "spamming never grades well");
        assertTrue(flail.misses() > 0);
    }
}
