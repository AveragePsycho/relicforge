package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.boss.BossCues;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.blight.HiveLord;
import com.jams.relicforge.core.blight.Sovereign;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf724: the first bosses brought up to the bar (the Custodian's six moves, the Lord, Warden and Sovereign's own). */
class FirstBossesBarTest {

    @Test
    void theCustodianHasSixMovesAndItsCrtHeadRepliesToAll() {
        BossSheet s = BossSheet.LOBBY;
        assertEquals(BossSheet.Moves.REPLY_ALL, s.partMoves().get("head:crt_head"));
        assertTrue(s.moves(s.parts()).containsAll(List.of(BossSheet.Moves.REARRANGE, BossSheet.Moves.LIGHTS_OUT, BossSheet.Moves.DAMP,
                BossSheet.Moves.HUM, BossSheet.Moves.NOCLIP, BossSheet.Moves.REPLY_ALL)));
        // Every crown it may wear carries a move past its signature, or is its legs (Noclip).
        for (String c : s.crowns()) assertNotNull(s.partMoves().get(c), c);
    }

    @Test
    void theCustodiansNewCuesAreThere() {
        for (String c : List.of("lobby.hunt", "lobby.hunt_strike", "lobby.press", "lobby.press_step", "lobby.press_hit", "lobby.ceiling",
                "lobby.ceiling_land", "lobby.reply_all", "lobby.reply_all_land")) assertNotNull(BossCues.get(c), c);
        assertFalse(BossCues.get("lobby.press_step").subtitled(), "a step inside the press already named");
    }

    @Test
    void theLordsCreepGrowsEachPhase() {
        assertTrue(HiveLord.creepPatches(0) < HiveLord.creepPatches(1));
        assertTrue(HiveLord.creepPatches(1) < HiveLord.creepPatches(2));
        assertTrue(HiveLord.creepPatches(5) <= HiveLord.CREEP_MOST);
        assertTrue(HiveLord.creepRadius(2) > HiveLord.creepRadius(0));
        assertTrue(HiveLord.creepDamage(40) < HiveLord.pulseDamage(40), "the ground stings; the pulse is the blow");
        assertTrue(HiveLord.FEED_SHARE > 0 && HiveLord.FEED_SHARE < 0.25, "a Feeding left alone mends, not resets");
    }

    @Test
    void aWardensKnotBreathesWiderEachPhaseAndFloor() {
        assertTrue(HiveLord.knotRadius(1, 0) > HiveLord.knotRadius(0, 0));
        assertTrue(HiveLord.knotRadius(0, 3) > HiveLord.knotRadius(0, 0));
        assertEquals(HiveLord.knotRadius(0, 6), HiveLord.knotRadius(0, 40), 1e-9, "the floor's share stops growing");
        assertTrue(HiveLord.knotRadius(2, 6) < Sovereign.WARDEN_LEASH, "you can always stand back from the Knot");
        assertTrue(HiveLord.REEL_FROM < Sovereign.WARDEN_LEASH);
    }

    @Test
    void sovereignScarsLastLongerLaterAndAreCapped() {
        assertTrue(Sovereign.scarTicks(2) > Sovereign.scarTicks(1));
        assertTrue(Sovereign.scarRadius(2) > Sovereign.scarRadius(1));
        assertTrue(Sovereign.SCAR_MOST > 0 && Sovereign.LANCE_MOST > 0);
        assertTrue(Sovereign.lanceDamage(60) < Sovereign.stompDamage(60));
        assertTrue(Sovereign.LANCE_CHARGE >= 20, "a lance shows its line long enough to step off it");
    }
}
