package com.jams.relicforge.core;

import com.jams.relicforge.core.alchemy.DistilGame;
import com.jams.relicforge.core.alchemy.GrindGame;
import com.jams.relicforge.core.alchemy.SteepGame;
import com.jams.relicforge.core.alchemy.scene.AlembicScene;
import com.jams.relicforge.core.alchemy.scene.CrucibleScene;
import com.jams.relicforge.core.alchemy.scene.LabScene;
import com.jams.relicforge.core.alchemy.scene.MortarScene;
import com.jams.relicforge.core.guide.Icon;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The alchemy lab's polish (rf210): perfect tips and drops, the pace, the cuts, and the scenes drawn in their panels. */
class LabScenesTest {
    private static final List<String> NAMES = List.of("Sugar", "Glowstone Dust", "A reagent with a very long name indeed");
    private static final List<Icon> ICONS = List.of(Icon.of("minecraft:sugar"), Icon.of("minecraft:glowstone_dust"), Icon.shard("common", 1));

    @Test
    void aTipInTheBandsHeartIsPerfect() {
        GrindGame g = new GrindGame(List.of(0.5, 0.5), 1.0);
        while (g.fineness() < g.target(0)) g.grind(0.3);
        assertEquals(1, g.zone());
        g.tip();
        assertTrue(g.perfect(0));
        assertEquals(1, g.scoreOf(0), 1e-9);
        // The second tipped at the band's edge: good, not perfect.
        while (g.fineness() < g.target(1) - g.half * 0.9) g.grind(0.3);
        assertEquals(0, g.zone());
        g.tip();
        assertFalse(g.perfect(1));
        assertTrue(g.scoreOf(1) > 0.85 && g.scoreOf(1) < 1);
        assertTrue(g.report().lines().stream().anyMatch(l -> l.key().equals("grind.perfect") && l.arg().equals("1/2")));
    }

    @Test
    void thePaceSaysHowTheGrindingGoes() {
        assertEquals(0, GrindGame.pace(0.05));
        assertEquals(1, GrindGame.pace(0.3));
        assertEquals(2, GrindGame.pace(0.6));
        assertEquals(3, GrindGame.pace(0.9));
        GrindGame g = new GrindGame(List.of(0.6), 1.0);
        for (int i = 0; i < 30; i++) g.grind(0.3);
        for (int i = 0; i < 10; i++) g.grind(0.9);
        assertEquals(0.75, g.steadiness(), 1e-9);
    }

    @Test
    void aPerfectDropSettlesTheFoam() {
        SteepGame s = new SteepGame(List.of(0.3, 0.7), 0.5, 1, 1.0, 5);
        for (int i = 0; i < 80; i++) s.tick();
        while (s.zone() != 1) s.tick();
        double foam = s.foam();
        s.drop();
        assertTrue(s.perfect(0));
        assertEquals(Math.max(0, foam - SteepGame.PERFECT_CALM), s.foam(), 1e-9);
        // An off-bloom drop stirs it up.
        while (s.zone() >= 0) s.tick();
        foam = s.foam();
        s.drop();
        assertFalse(s.perfect(1));
        assertTrue(s.foam() > foam);
    }

    @Test
    void theStillReportsItsCuts() {
        DistilGame d = new DistilGame(0.2, 1.0, 9);
        d.flame(0.7);
        while (d.volume() < d.heads) d.tick();
        d.swap();
        while (d.volume() < d.tails + 0.1) d.tick();
        d.swap();
        var lines = d.report().lines();
        assertTrue(lines.stream().anyMatch(l -> l.key().equals("distil.cut_in.on")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.key().equals("distil.cut_out.late")), lines.toString());
        DistilGame never = new DistilGame(0.2, 1.0, 9);
        never.flame(1);
        while (!never.done()) never.tick();
        assertTrue(never.report().lines().stream().anyMatch(l -> l.key().equals("distil.cut_in.never")));
    }

    /** Plays a scene to the end, drawing it every other tick, and checks it stays in its panel and asks for its result once. */
    private static <C extends Enum<C>> void play(LabScene<C> scene, Runnable tick, String name) {
        GuideTest.Recorder r = new GuideTest.Recorder();
        r.sparks = true;
        int x = 30, y = 40;
        r.x0 = x;
        r.y0 = y;
        r.x1 = x + LabScene.W;
        r.y1 = y + scene.height();
        r.where = name;
        int done = 0;
        for (int t = 0; t < 2000 && done == 0; t++) {
            tick.run();
            for (C cue : scene.cues()) if (cue.name().equals("DONE")) done++;
            if (t % 2 == 0) scene.draw(r, x, y, 0.5f);
        }
        for (int t = 0; t < 40; t++) {
            tick.run();
            for (C cue : scene.cues()) if (cue.name().equals("DONE")) done++;
            scene.draw(r, x, y, 0);
        }
        assertEquals(1, done, name + " asked for its result " + done + " times");
        assertTrue(scene.done());
        assertTrue(r.outside.isEmpty(), "Drawn outside the panel: " + r.outside);
        assertTrue(r.missing.isEmpty(), "Missing lang keys: " + r.missing);
    }

    @Test
    void theMortarPlaysInItsPanel() {
        MortarScene m = new MortarScene(List.of(0.4, 0.6, 0.35), 1.0, NAMES, ICONS, 0x7A3FB0);
        int[] n = {0};
        play(m, () -> {
            n[0]++;
            var g = m.game();
            boolean wild = n[0] % 50 < 6;
            m.tool(n[0] % 2 == 0, m.bowlX() + 60, m.bowlY() - 70); // a mouse dragged far out of the bowl
            m.tick(wild ? 1.2 : 0.3);
            if (!g.done() && g.index() == 0 && g.zone() == 1) m.tip();
        }, "mortar");
    }

    @Test
    void theCruciblePlaysInItsPanel() {
        CrucibleScene c = new CrucibleScene(List.of(0.1, 0.5, 0.9), 0.9, 2, 1.0, 3, NAMES, ICONS, 0x3FB07A);
        int[] n = {0};
        play(c, () -> {
            n[0]++;
            c.tool(true, c.bowlX(), c.bowlY());
            c.tick(n[0] < 300 ? 0 : 0.3); // no stirring at first: it boils over
            if (n[0] > 300 && !c.game().done() && c.game().zone() == 1) c.drop();
        }, "crucible");
        assertTrue(c.game().boilovers() > 0);
    }

    @Test
    void theCrucibleRunsOutOfTime() {
        CrucibleScene c = new CrucibleScene(List.of(0.1, 0.5), 0.2, 0, 1.0, 3, NAMES, ICONS, 0x3FB07A);
        play(c, () -> c.tick(0.3), "crucible, never dropped");
    }

    @Test
    void theAlembicPlaysInItsPanel() {
        AlembicScene a = new AlembicScene(0.3, 1.0, 9, 0xB03F3F);
        int[] n = {0};
        play(a, () -> {
            n[0]++;
            a.lever(n[0] < 200 ? AlembicScene.LEVER_TOP : AlembicScene.LEVER_TOP + 40); // bumping at first
            a.tick();
            var g = a.game();
            if (g.receiver() == 0 && g.volume() > g.heads) a.swap();
            if (g.receiver() == 1 && g.volume() > g.tails) a.swap();
        }, "alembic");
    }
}
