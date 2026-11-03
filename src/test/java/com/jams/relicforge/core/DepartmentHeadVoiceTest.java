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

    /** Polish P6: the voice itself is the Head's own (tools/gen_head_voices.py), never a vanilla mob's; the foley layers may be vanilla. */
    @Test
    void noHeadSpeaksThroughAVanillaMob() {
        for (BossSheet sheet : BossSheet.ALL.values()) {
            for (String kind : new String[] {"ambient", "hurt", "death"}) {
                String id = "department_head." + sheet.role() + "." + kind;
                for (com.google.gson.JsonElement s : BossFixture.sounds().getAsJsonObject(id).getAsJsonArray("sounds")) {
                    String name = s.isJsonObject() ? s.getAsJsonObject().get("name").getAsString() : s.getAsString();
                    org.junit.jupiter.api.Assertions.assertTrue(name.startsWith("relicforge:"), id + " speaks through " + name);
                    java.nio.file.Path file = java.nio.file.Path.of("src/main/resources/assets/relicforge/sounds",
                            name.substring("relicforge:".length()) + ".ogg");
                    org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.exists(file), id + " plays a missing " + file);
                }
            }
        }
    }
}
