package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.boss.BossSheet;
import org.junit.jupiter.api.Test;

/** Polish package 10: every Department Head speaks with its own subtitled voice, and a defeat has its sting. */
class DepartmentHeadVoiceTest {

    @Test
    void everyHeadHasItsOwnSubtitledVoice() {
        for (BossSheet sheet : BossSheet.ALL.values()) {
            for (String kind : new String[] {"ambient", "hurt", "death"}) {
                String id = "department_head." + sheet.role() + "." + kind;
                BossFixture.assertSubtitled(id);
                // One subtitle per cue.
                BossFixture.assertUnsubtitled(id + "_layer");
            }
        }
        BossFixture.assertSubtitled("department_head.defeat");
        BossFixture.assertSubtitled("mutant.far");
        TestLang.assertHas("message.relicforge.backrooms.boss.defeated", "message.relicforge.backrooms.boss.out_of_room");
    }
}
