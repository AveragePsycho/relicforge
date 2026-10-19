package com.jams.relicforge.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.juice.JuiceRules.Blow;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf442, the juice pass: how hard each moment hits back, and that every sound it names exists. */
class JuiceRulesTest {

    @Test
    void heavyWeaponsLandHarderThanDaggers() {
        double hammer = JuiceRules.weight(Blow.MELEE, 8, 20, ArtifactKind.HAMMER, 1, false, 1);
        double dagger = JuiceRules.weight(Blow.MELEE, 8, 20, ArtifactKind.DAGGER, 1, false, 1);
        assertTrue(hammer > dagger);
        assertTrue(JuiceRules.hitStopMillis(Blow.MELEE, hammer) > JuiceRules.hitStopMillis(Blow.MELEE, dagger));
    }

    @Test
    void aWeakSwingBarelyRegisters() {
        double full = JuiceRules.weight(Blow.MELEE, 6, 20, ArtifactKind.BLADE, 1, false, 1);
        double spam = JuiceRules.weight(Blow.MELEE, 6, 20, ArtifactKind.BLADE, 0.1f, false, 1);
        assertTrue(spam < full * 0.5);
        assertEquals(0, JuiceRules.hitStopMillis(Blow.MELEE, spam), "spam-clicking never hangs");
    }

    @Test
    void critsAndOverchargesAddWeight() {
        assertTrue(JuiceRules.weight(Blow.MELEE, 4, 20, ArtifactKind.BLADE, 1, true, 1)
                > JuiceRules.weight(Blow.MELEE, 4, 20, ArtifactKind.BLADE, 1, false, 1));
        assertTrue(JuiceRules.weight(Blow.RELIC, 4, 20, null, 1, false, 2)
                > JuiceRules.weight(Blow.RELIC, 4, 20, null, 1, false, 1));
    }

    @Test
    void ticksAndRangedBlowsNeverHang() {
        assertEquals(0, JuiceRules.weight(Blow.OVER_TIME, 50, 20, null, 1, true, 2));
        assertEquals(0, JuiceRules.hitStopMillis(Blow.RANGED, 1));
        assertTrue(JuiceRules.hitStopMillis(Blow.MELEE, 1) <= 110, "a hang stays a split second");
    }

    @Test
    void weightStaysInRange() {
        for (ArtifactKind k : ArtifactKind.values()) {
            double w = JuiceRules.weight(Blow.MELEE, 1000, 1, k, 1, true, 3);
            assertTrue(w >= 0 && w <= 1, k + " " + w);
            float p = JuiceRules.hitPitch(w);
            assertTrue(p >= 0.7f && p <= 1.35f);
        }
    }

    @Test
    void castsKickHarderUpTheRanks() {
        float last = 0;
        for (Rarity r : Rarity.values()) {
            float k = JuiceRules.castKick(r, 1);
            assertTrue(k > last);
            last = k;
        }
        assertTrue(JuiceRules.castKick(Rarity.COMMON, 2) > JuiceRules.castKick(Rarity.COMMON, 1));
        assertTrue(JuiceRules.castKick(Rarity.MYTHIC, 9) <= 3.2f);
        assertEquals(0, JuiceRules.castFovPunch(Rarity.COMMON, 1));
        assertTrue(JuiceRules.castFovPunch(Rarity.MYTHIC, 2) > 0);
    }

    @Test
    void dropsShowTheirRank() {
        assertEquals(0, JuiceRules.beamHeight(Rarity.UNCOMMON));
        assertTrue(JuiceRules.beamHeight(Rarity.MYTHIC) > JuiceRules.beamHeight(Rarity.FABLED));
        assertTrue(JuiceRules.beamHeight(Rarity.FABLED) > JuiceRules.beamHeight(Rarity.RARE));
        assertNull(JuiceRules.landSound(Rarity.UNCOMMON));
        assertNull(JuiceRules.pickupSound(Rarity.COMMON));
        assertEquals("pickup_mythic", JuiceRules.pickupSound(Rarity.MYTHIC));
    }

    @Test
    void wearWarnsTwice() {
        assertEquals(0, JuiceRules.wear(0, 100));
        assertEquals(0, JuiceRules.wear(89, 100));
        assertEquals(1, JuiceRules.wear(90, 100));
        assertEquals(2, JuiceRules.wear(97, 100));
        assertEquals(0, JuiceRules.wear(5, 0), "unbreakable");
    }

    @Test
    void shortCooldownsDontChatter() {
        assertFalse(JuiceRules.pingsReady(10));
        assertTrue(JuiceRules.pingsReady(JuiceRules.READY_PING_FROM));
    }

    /** Every juice sound the rules or the client name is declared, subtitled and has its file. */
    @Test
    void everySoundIsDeclared() throws IOException {
        Path assets = Path.of("src/main/resources/assets/relicforge");
        JsonObject sounds = JsonParser.parseString(Files.readString(assets.resolve("sounds.json"))).getAsJsonObject();
        JsonObject lang = JsonParser.parseString(Files.readString(assets.resolve("lang/en_us.json"))).getAsJsonObject();
        List<String> names = List.of("hit", "hit_heavy", "crit", "kill", "refuse", "ready", "charge_tick", "charge_full", "draw_ready",
                "drop_rare", "drop_fabled", "drop_mythic", "pickup_uncommon", "pickup_rare", "pickup_fabled", "pickup_mythic",
                "banner", "set_on", "set_off", "warn", "shatter");
        for (Rarity r : Rarity.values()) {
            if (JuiceRules.landSound(r) != null) assertTrue(names.contains(JuiceRules.landSound(r)));
            if (JuiceRules.pickupSound(r) != null) assertTrue(names.contains(JuiceRules.pickupSound(r)));
        }
        for (String n : names) {
            assertTrue(sounds.has("juice." + n), n);
            assertTrue(lang.has("subtitles.relicforge.juice." + n), n);
            assertTrue(Files.exists(assets.resolve("sounds/juice/" + n + ".ogg")), n);
        }
    }
}
