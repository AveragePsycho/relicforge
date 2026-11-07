package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.ForgeKit;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Forge Kit's tooltip ladder: the role line always, the summary only with Shift, a quiet hint without it. */
class ForgeKitTest {
    @Test
    void ladderShowsRoleAlwaysAndSummaryOnShift() {
        ForgeKit.Ladder l = ForgeKit.Ladder.of("role.key", "a.key", "b.key");
        List<ForgeKit.Line> quiet = l.lines(false), shift = l.lines(true);
        assertEquals(2, quiet.size());
        assertEquals("role.key", quiet.get(0).key());
        assertEquals(ForgeKit.SHIFT_HINT, quiet.get(1).key());
        assertEquals(List.of("role.key", "a.key", "b.key"), shift.stream().map(ForgeKit.Line::key).toList());
    }

    @Test
    void ladderWithoutSummaryHasNoShiftHint() {
        assertEquals(1, ForgeKit.Ladder.of("role.key").lines(false).size());
    }

    @Test
    void shiftHintIsTranslated() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        assertTrue(lang.contains("\"" + ForgeKit.SHIFT_HINT + "\""));
    }
}
