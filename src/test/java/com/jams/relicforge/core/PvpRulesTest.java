package com.jams.relicforge.core;

import com.jams.relicforge.core.pvp.PvpRules;
import com.jams.relicforge.core.pvp.Standing;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.Notability;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Verb;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Backrooms PvP (pvp/backrooms-pvp-design.md): where it's on, the Standing, what a kill is worth, the anti-farm gates. */
class PvpRulesTest {
    @Test
    void onlyInTheBackroomsByDefault() {
        // backrooms on, lairs off, elsewhere off: the overworld refuses even with server.properties on.
        assertTrue(PvpRules.allowed(true, true, true, false, false, false, false));
        assertFalse(PvpRules.allowed(false, false, true, false, false, false, true));
        // A Department Head's fight keeps its room to the boss.
        assertFalse(PvpRules.allowed(true, true, true, false, true, false, true));
        assertTrue(PvpRules.allowed(true, true, true, true, true, false, true));
        // A blow across the boundary never lands.
        assertFalse(PvpRules.allowed(true, false, true, false, false, true, true));
        // elsewhere on: server.properties decides.
        assertTrue(PvpRules.allowed(false, false, true, false, false, true, true));
        assertFalse(PvpRules.allowed(false, false, true, false, false, true, false));
        // Backrooms PvP off: the Backrooms are like anywhere else.
        assertFalse(PvpRules.allowed(true, true, false, false, false, false, true));
        assertTrue(PvpRules.allowed(true, true, false, false, false, true, true));
    }

    @Test
    void standingsMatchTheDesignTable() {
        Standing fresh = Standing.of(8, Collections.nCopies(4, Rarity.COMMON), List.of(), List.of());
        assertEquals(9, fresh.total(), 1e-9);
        Standing mid = Standing.of(25, Collections.nCopies(10, Rarity.RARE), Collections.nCopies(4, Rarity.UNCOMMON), List.of(Rarity.RARE));
        assertEquals(38, mid.total(), 1e-9);
        List<Rarity> core = new java.util.ArrayList<>(Collections.nCopies(6, Rarity.RARE));
        core.addAll(Collections.nCopies(4, Rarity.FABLED));
        Standing strong = Standing.of(40, core, Collections.nCopies(4, Rarity.RARE), Collections.nCopies(2, Rarity.FABLED));
        assertEquals(62, strong.total(), 1e-9);
        List<Rarity> end = new java.util.ArrayList<>(Collections.nCopies(6, Rarity.FABLED));
        end.addAll(Collections.nCopies(4, Rarity.MYTHIC));
        Standing endgame = Standing.of(58, end, List.of(Rarity.FABLED, Rarity.FABLED, Rarity.MYTHIC, Rarity.MYTHIC), Collections.nCopies(3, Rarity.MYTHIC));
        assertEquals(98, endgame.total(), 1e-9); // gear capped at 40
    }

    @Test
    void punchingUpPays() {
        assertEquals(0, PvpRules.disparity(-5), 1e-9);
        assertEquals(0, PvpRules.disparity(-20), 1e-9);
        assertEquals(0.5, PvpRules.disparity(-2.5), 1e-9);
        assertEquals(1, PvpRules.disparity(0), 1e-9);
        assertEquals(2, PvpRules.disparity(10), 1e-9);
        assertEquals(4, PvpRules.disparity(20), 1e-9);
        assertEquals(PvpRules.DISPARITY_CAP, PvpRules.disparity(40), 1e-9);
    }

    private static Deed kill(double gap, Set<Qualifier> qs) {
        return new Deed(Verb.SLAY_PLAYER, "player:x", "a colleague", PvpRules.BASE, -1, 20, qs, Set.of("player", "pvp", "backrooms"), 1, 1, gap);
    }

    @Test
    void gradesByGap() {
        Set<Qualifier> none = EnumSet.noneOf(Qualifier.class);
        assertEquals(Grade.NOTE, Notability.score(kill(0, none), 1, false).grade());
        assertEquals(Grade.FINDING, Notability.score(kill(10, none), 1, false).grade());
        assertEquals(Grade.DISCOVERY, Notability.score(kill(20, none), 1, false).grade());
        assertNull(Notability.score(kill(-10, none), 1, false).grade());
        // Two hearts against someone 20 above you: a Breakthrough.
        assertEquals(Grade.BREAKTHROUGH, Notability.score(kill(20, EnumSet.of(Qualifier.HALF_HEART)), 1, false).grade());
        // The Standing gap is the threat, not the levels.
        assertEquals(4, kill(20, none).threat(), 1e-9);
        assertTrue(kill(10, none).dangerous());
    }

    @Test
    void oneSignaturePerVictim() {
        assertEquals(kill(0, EnumSet.noneOf(Qualifier.class)).signature(), kill(30, EnumSet.of(Qualifier.HALF_HEART, Qualifier.UNARMOURED)).signature());
        // Other deeds keep their levels' threat.
        Deed mob = new Deed(Verb.SLAY, "minecraft:zombie", "a Zombie", 5, 30, 20, Set.of(), Set.of(), 1, 1);
        assertEquals(Notability.threat(30, 20), mob.threat(), 1e-9);
    }

    @Test
    void killTradingStopsAtTheThird() {
        long never = Long.MIN_VALUE, now = 100_000;
        assertFalse(PvpRules.traded(never, never, now));                 // first kill
        assertFalse(PvpRules.traded(never, now - 100, now));             // revenge
        assertTrue(PvpRules.traded(now - 200, now - 100, now));          // again: nothing
        assertFalse(PvpRules.traded(now - 200 - PvpRules.TRADE_TICKS, now - 100, now)); // the next day it's fresh
    }

    @Test
    void refusals() {
        assertNull(PvpRules.refused(1, 10_000, 0, 20, false, false));
        assertEquals("share", PvpRules.refused(0.4, 10_000, 0, 20, false, false));
        assertEquals("fresh", PvpRules.refused(1, 100, 0, 20, false, false));
        assertEquals("idle", PvpRules.refused(1, 10_000, PvpRules.IDLE_TICKS + 1, 20, false, false));
        assertEquals("low", PvpRules.refused(1, 10_000, 0, 3, false, false));
        assertEquals("crew", PvpRules.refused(1, 10_000, 0, 20, true, false));
        assertEquals("traded", PvpRules.refused(1, 10_000, 0, 20, false, true));
    }

    @Test
    void noticeAndGrievanceFade() {
        assertTrue(PvpRules.noticed(3));
        assertFalse(PvpRules.noticed(PvpRules.cooled(3, PvpRules.NOTICE_FADE)));
        assertTrue(PvpRules.punchingDown(-15));
        assertFalse(PvpRules.punchingDown(-10));
        assertTrue(PvpRules.grievance(0, PvpRules.GRIEVANCE_TICKS));
        assertFalse(PvpRules.grievance(0, PvpRules.GRIEVANCE_TICKS + 1));
        assertFalse(PvpRules.grievance(Long.MIN_VALUE, 0));
        // PvP heat climbs a little a blow and stops at its cap.
        double h = 0;
        for (int i = 0; i < 100; i++) h = PvpRules.heat(h);
        assertEquals(PvpRules.HEAT_CAP, h, 1e-9);
        assertEquals(0.8, PvpRules.heat(0.8), 1e-9);
    }

    /** Polish audit P8 (Q12 A): pvp.elsewhere follows server.properties by default. */
    @Test
    void elsewhereFollowsServerProperties() {
        assertTrue(PvpRules.elsewhere(PvpRules.Elsewhere.FOLLOW, true));
        assertFalse(PvpRules.elsewhere(PvpRules.Elsewhere.FOLLOW, false));
        assertTrue(PvpRules.elsewhere(PvpRules.Elsewhere.ON, false));
        assertFalse(PvpRules.elsewhere(PvpRules.Elsewhere.OFF, true));
        // The overworld with server.properties pvp=true: allowed under FOLLOW, as vanilla.
        assertTrue(PvpRules.allowed(false, false, true, false, false, PvpRules.Elsewhere.FOLLOW, true));
        assertFalse(PvpRules.allowed(false, false, true, false, false, PvpRules.Elsewhere.FOLLOW, false));
        // The default (OFF, 2026-10-28): the overworld stays PvE even with pvp=true.
        assertFalse(PvpRules.allowed(false, false, true, false, false, PvpRules.Elsewhere.OFF, true));
        // The Backrooms are still on either way.
        assertTrue(PvpRules.allowed(true, true, true, false, false, PvpRules.Elsewhere.OFF, false));
    }

    /** Polish audit P8: area hits spare players you aren't fighting; direct blows always land and start a fight. */
    @Test
    void areaHitsSpareStrangers() {
        long now = 100_000;
        assertTrue(PvpRules.spared(false, Long.MIN_VALUE, now));
        assertFalse(PvpRules.spared(true, Long.MIN_VALUE, now));
        assertFalse(PvpRules.spared(false, now - 100, now));
        assertTrue(PvpRules.spared(false, now - PvpRules.FIGHT_TICKS - 1, now));
    }

    /** Polish audit P8: falling in by accident gives the longer grace; walking in, the usual. */
    @Test
    void accidentsGetALongerGrace() {
        assertEquals(15, PvpRules.grace(15, 60, false));
        assertEquals(60, PvpRules.grace(15, 60, true));
        assertEquals(30, PvpRules.grace(30, 0, true));
    }
}
