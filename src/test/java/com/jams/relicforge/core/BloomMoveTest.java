package com.jams.relicforge.core;

import com.jams.relicforge.core.bloom.BloomMove;
import com.jams.relicforge.core.bloom.BloomMoves;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BloomMoveTest {
    @Test
    void everyStrainHasOneMovePerStageAndTheKitIsShared() {
        for (BloomStrain s : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                int own = 0;
                for (BloomMove m : BloomMove.values()) {
                    if (m.strain == s && m.stage == stage && m != BloomMove.LAST_BREATH && m != BloomMove.SHELL_TURN) own++;
                }
                assertEquals(1, own, s + " stage " + stage);
            }
        }
        assertTrue(BloomMove.GRAB_BITE.of(BloomStrain.BLIND, 1));
        assertFalse(BloomMove.CALL.of(BloomStrain.WARD, 2));
        assertTrue(BloomMove.CALL.of(BloomStrain.WARD, 3));
    }

    @Test
    void stagesStack() {
        Set<BloomMove> fruiting = BloomMoves.moves(new BloomKind(BloomStrain.WARD, 3, 0), BloomMoves.Body.whole(3, 1));
        assertTrue(fruiting.containsAll(Set.of(BloomMove.RETCH, BloomMove.SAC_TOSS, BloomMove.MEND_BLOOM, BloomMove.LAST_BREATH)));
        Set<BloomMove> turned = BloomMoves.moves(new BloomKind(BloomStrain.WARD, 1, 0), BloomMoves.Body.whole(1, 0));
        assertFalse(turned.contains(BloomMove.SAC_TOSS));
        assertFalse(turned.contains(BloomMove.STRAND_CURTAIN), "never another strain's");
    }

    @Test
    void shootingTheGrowthOffTakesTheMove() {
        BloomKind dweller = new BloomKind(BloomStrain.DWELLER, 3, 0);
        BloomMoves.Body capless = new BloomMoves.Body(1, 1, 0, 6, true, 2, true, true);
        assertFalse(BloomMoves.can(dweller, capless, BloomMove.CAP_BREATH), "hood shot off");
        assertTrue(BloomMoves.can(dweller, capless, BloomMove.CORNER_WAIT));
        BloomMoves.Body headless = new BloomMoves.Body(1, 1, 6, 6, false, 2, true, true);
        assertFalse(BloomMoves.can(dweller, headless, BloomMove.CAP_BREATH), "head gone, hood with it");
        assertFalse(BloomMoves.can(dweller, headless, BloomMove.CALL));

        BloomKind bulwark = new BloomKind(BloomStrain.BULWARK, 3, 0);
        BloomMoves.Body clubless = new BloomMoves.Body(1, 1, 1, 1, true, 1, false, true);
        assertFalse(BloomMoves.can(bulwark, clubless, BloomMove.CLUB_SLAM));
        assertTrue(BloomMoves.can(bulwark, clubless, BloomMove.SHELL_TURN));

        BloomMoves.Body limping = new BloomMoves.Body(1, 1, 1, 1, true, 2, true, false);
        assertFalse(BloomMoves.can(bulwark, limping, BloomMove.LURCH), "a broken leg can't lurch");
    }

    @Test
    void aStageThatGrewNoneOfAKindStillHasItsMove() {
        // A Turned Blind's bloom is its skull: there is no growth to shoot off, only the head.
        BloomKind blind = new BloomKind(BloomStrain.BLIND, 1, 0);
        assertTrue(BloomMoves.can(blind, new BloomMoves.Body(0, 0, 0, 0, true, 2, true, true), BloomMove.LISTEN_RUSH));
    }

    @Test
    void smokestackShortensWithItsStalks() {
        BloomMoves.Body half = new BloomMoves.Body(2, 4, 0, 0, true, 2, true, true);
        assertEquals(0.5, BloomMoves.strength(BloomMove.SMOKESTACK, half), 1e-9);
        assertEquals(1, BloomMoves.strength(BloomMove.RETCH, half), 1e-9);
        BloomMoves.Body one = new BloomMoves.Body(1, 8, 0, 0, true, 2, true, true);
        assertEquals(1 / 3.0, BloomMoves.strength(BloomMove.SMOKESTACK, one), 1e-9);
    }

    @Test
    void choosesOnlyWhatFits() {
        Set<BloomMove> have = BloomMoves.moves(new BloomKind(BloomStrain.QUILLGUNNER, 3, 0), BloomMoves.Body.whole(4, 1));
        Map<BloomMove, Integer> cd = new EnumMap<>(BloomMove.class);
        // Point blank, unseen: only the grab and moves that don't need sight.
        for (double r = 0; r < 1; r += 0.05) {
            BloomMove m = BloomMoves.choose(have, new BloomMoves.Fight(1, true), cd, x -> true, r).orElseThrow();
            assertTrue(m.minRange <= 1 && m.maxRange >= 1, m.toString());
        }
        cd.put(BloomMove.BARREL_BURST, 10);
        for (double r = 0; r < 1; r += 0.05) {
            assertNotEquals(BloomMove.BARREL_BURST, BloomMoves.choose(have, new BloomMoves.Fight(10, true), cd, x -> true, r).orElse(null));
        }
        assertTrue(BloomMoves.choose(have, new BloomMoves.Fight(10, true), cd, x -> false, 0.5).isEmpty());
        // Reactions and passives are never picked.
        for (double r = 0; r < 1; r += 0.05) {
            BloomMoves.choose(have, new BloomMoves.Fight(0.5, true), cd, x -> true, r)
                    .ifPresent(m -> assertEquals(BloomMove.Kind.ACTIVE, m.kind));
        }
    }

    @Test
    void tellsAreReadable() {
        for (BloomMove m : BloomMove.values()) {
            if (m.kind != BloomMove.Kind.ACTIVE) continue;
            assertTrue(m.windup >= 6 && m.windup <= 30, m + " tell " + m.windup + " ticks");
        }
    }
}
