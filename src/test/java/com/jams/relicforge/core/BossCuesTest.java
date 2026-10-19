package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.boss.BossCues;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Polish 11: every Department Head cue's events are in sounds.json, and every named cue has its subtitle. */
class BossCuesTest {

    @Test
    void everyEventIsInSoundsJson() {
        for (String e : BossCues.events()) BossFixture.assertSound(e);
    }

    @Test
    void everyNamedCueHasASubtitle() {
        for (BossCues.Cue c : BossCues.all().values()) {
            assertFalse(c.layers().isEmpty(), c.id() + " has no layers");
            if (c.subtitled()) assertEquals(c.subtitleKey(), BossFixture.assertSubtitled(c.lead()), c.id());
        }
    }

    @Test
    void layersAreSane() {
        for (BossCues.Cue c : BossCues.all().values()) {
            for (BossCues.Layer l : c.layers()) {
                assertTrue(l.volume() > 0 && l.volume() <= 1.5f, c.id() + " volume " + l.volume());
                assertTrue(l.pitch() >= 0.5f && l.pitch() <= 2f, c.id() + " pitch " + l.pitch());
                assertTrue(l.delay() >= 0 && l.delay() <= 40, c.id() + " delay " + l.delay());
                assertTrue(l.sound().matches("[a-z0-9_.]+"), c.id() + " sound " + l.sound());
            }
        }
    }
}
