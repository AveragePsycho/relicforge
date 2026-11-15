package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.core.visual.SceneTheme;
import com.jams.relicforge.core.visual.SceneVerb;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Plan 04: a SCENE cue's theme (verb, look, strength) survives the trip through Visuals' float. */
class SceneThemeTest {
    @Test
    void everyVerbLookAndStrengthComesBackWhole() {
        for (SceneVerb v : SceneVerb.values())
            for (SceneLook l : SceneLook.values())
                for (int s = 0; s < SceneTheme.STRENGTHS; s++) {
                    int theme = SceneTheme.encode(v, l, s);
                    // as Visuals sends it and PowerCueVfx reads it back
                    int code = Math.round((float) (PowerCue.SCENE.ordinal() + 256f * theme));
                    assertEquals(PowerCue.SCENE, PowerCue.of(code & 255));
                    int back = code >> 8;
                    assertEquals(v, SceneTheme.verb(back));
                    assertEquals(l, SceneTheme.look(back));
                    assertEquals(s, SceneTheme.strength(back));
                }
    }

    @Test
    void theLargestThemeFitsTheFloat() {
        assertTrue(SceneTheme.LARGEST < 65_000, "largest theme " + SceneTheme.LARGEST);
        assertEquals(15 + 16 * 63 + 1024 * 15, SceneTheme.LARGEST);
        int code = Math.round((float) (PowerCue.SCENE.ordinal() + 256f * SceneTheme.LARGEST));
        assertEquals(SceneTheme.LARGEST, code >> 8);
    }

    @Test
    void roomLeftToAppend() {
        assertTrue(SceneVerb.values().length <= SceneVerb.MAX);
        assertTrue(SceneLook.values().length <= SceneLook.MAX);
        assertTrue(PowerCue.SCENE.ordinal() < 256);
    }

    @Test
    void strengthClampsAndZeroIsTheDefault() {
        assertEquals(15, SceneTheme.strength(SceneTheme.encode(SceneVerb.BURST, SceneLook.TUBE_LIGHT, 99)));
        assertEquals(0, SceneTheme.strength(SceneTheme.encode(SceneVerb.BURST, SceneLook.TUBE_LIGHT, -3)));
        assertEquals(1f, SceneTheme.amount(0));
        assertEquals(1f, SceneTheme.amount(4));
    }
}
