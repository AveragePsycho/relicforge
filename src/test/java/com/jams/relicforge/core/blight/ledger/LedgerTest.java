package com.jams.relicforge.core.blight.ledger;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf228: the Ledger's board follows each target's arc, pay scales with strain and risk, the book's clicks land. */
class LedgerTest {
    private static final String OW = "minecraft:overworld";

    private static List<Board.Offer> offers(Board.Facts f) {
        return Board.offers(f);
    }

    private static Set<QuestKind> kinds(List<Board.Offer> os, long target) {
        Set<QuestKind> s = EnumSet.noneOf(QuestKind.class);
        for (Board.Offer o : os) if (o.target() == target) s.add(o.kind());
        return s;
    }

    @Test
    void aHoldsArcRunsSurveyPurgeCutThenDethrone() {
        Board.HoldFact fresh = new Board.HoldFact(1, OW, 0, 60, 0, 50, 3, 0, 7, false, false, false, -1);
        assertEquals(EnumSet.of(QuestKind.SURVEY, QuestKind.PURGE, QuestKind.CUT), kinds(offers(new Board.Facts(List.of(), List.of(fresh), List.of(), List.of())), 1));
        Board.HoldFact cut = new Board.HoldFact(1, OW, 0, 60, 0, 50, 3, 3, 7, true, true, false, -1);
        assertEquals(EnumSet.of(QuestKind.PURGE, QuestKind.DETHRONE), kinds(offers(new Board.Facts(List.of(), List.of(cut), List.of(), List.of())), 1));
        Board.HoldFact gone = new Board.HoldFact(1, OW, 0, 60, 0, 50, 3, 3, 7, true, true, true, -1);
        assertTrue(offers(new Board.Facts(List.of(), List.of(gone), List.of(), List.of())).isEmpty());
        // A Cut asks for the Knots still standing.
        Board.HoldFact part = new Board.HoldFact(1, OW, 0, 60, 0, 50, 4, 1, 7, true, false, false, -1);
        for (Board.Offer o : offers(new Board.Facts(List.of(), List.of(part), List.of(), List.of())))
            if (o.kind() == QuestKind.CUT) assertEquals(3, o.goal());
    }

    @Test
    void spiresAndCruciblesEndInUnmake() {
        Board.SpireFact s = new Board.SpireFact(7, OW, 500, 70, 0, 180, 4, 1, false, false, false);
        Board.CrucibleFact c = new Board.CrucibleFact(9, OW, 500, 70, 0, 185, true, false, false, false, true);
        List<Board.Offer> os = offers(new Board.Facts(List.of(), List.of(), List.of(s), List.of(c)));
        assertEquals(EnumSet.of(QuestKind.SURVEY, QuestKind.SEVER), kinds(os, 7));
        assertEquals(EnumSet.of(QuestKind.WITNESS, QuestKind.UNMAKE), kinds(os, 9));
        for (Board.Offer o : os) if (o.kind() == QuestKind.SEVER) assertEquals(3, o.goal());
        // Once its Crucible has opened, no more Sever; once risen, no Witness; beaten, nothing.
        Board.SpireFact open = new Board.SpireFact(7, OW, 500, 70, 0, 180, 4, 1, true, false, true);
        Board.CrucibleFact risen = new Board.CrucibleFact(9, OW, 500, 70, 0, 185, true, true, false, false, true);
        os = offers(new Board.Facts(List.of(), List.of(), List.of(open), List.of(risen)));
        assertEquals(EnumSet.of(QuestKind.UNMAKE), kinds(os, 9));
        assertTrue(kinds(os, 7).isEmpty());
        Board.CrucibleFact beaten = new Board.CrucibleFact(9, OW, 500, 70, 0, 185, true, false, true, true, true);
        assertTrue(offers(new Board.Facts(List.of(), List.of(), List.of(), List.of(beaten))).isEmpty());
    }

    @Test
    void youngHivesArentWorthAContractAndTheBoardSortsNearestFirst() {
        Board.HiveFact young = new Board.HiveFact(1, OW, 0, 64, 0, Board.PURGE_FROM - 1);
        Board.HiveFact far = new Board.HiveFact(2, OW, 900, 64, 0, 40);
        Board.HiveFact near = new Board.HiveFact(3, OW, 50, 64, 0, 40);
        Board.HiveFact nether = new Board.HiveFact(4, "minecraft:the_nether", 0, 64, 0, 40);
        List<Board.Offer> os = Board.near(offers(new Board.Facts(List.of(young, far, near, nether), List.of(), List.of(), List.of())), OW, 0, 0, 10);
        assertEquals(List.of(3L, 2L, 4L), os.stream().map(Board.Offer::target).distinct().toList());
    }

    @Test
    void openHivesAreHuntedAndSealedAndTheRestPointAtWhatTheWorldHolds() {
        Board.HiveFact weak = new Board.HiveFact(1, OW, 0, 64, 0, Board.SEAL_FROM);
        Board.HiveFact strong = new Board.HiveFact(2, OW, 0, 64, 0, Board.HUNT_FROM);
        Board.HiveFact sealed = new Board.HiveFact(3, OW, 0, 64, 0, 60, true);
        List<Board.Offer> os = offers(new Board.Facts(List.of(weak, strong, sealed), List.of(), List.of(), List.of()));
        assertEquals(EnumSet.of(QuestKind.PURGE, QuestKind.SEAL), kinds(os, 1));
        assertEquals(EnumSet.of(QuestKind.PURGE, QuestKind.HUNT, QuestKind.SEAL), kinds(os, 2));
        assertEquals(EnumSet.of(QuestKind.PURGE, QuestKind.HUNT), kinds(os, 3), "a sealed Heart can't be sealed again");
        os = offers(new Board.Facts(List.of(), List.of(), List.of(), List.of(), List.of(new Board.CaptiveFact(4, OW, 0, 60, 0, 30)),
                List.of(new Board.GraveFact(5, OW, 0, 40, 0, 50)), List.of(new Board.VillageFact(6, OW, 0, 70, 0, 40))));
        assertEquals(EnumSet.of(QuestKind.RESCUE), kinds(os, 4));
        assertEquals(EnumSet.of(QuestKind.RECOVER), kinds(os, 5));
        assertEquals(EnumSet.of(QuestKind.HOLD_LINE), kinds(os, 6));
        for (Board.Offer o : os) if (o.kind() == QuestKind.HOLD_LINE) assertEquals(Board.WAVES, o.goal());
        // Every kind has its own colour on the page.
        Set<Integer> colours = new java.util.HashSet<>();
        for (QuestKind k : QuestKind.values()) colours.add(LedgerView.colour(k));
        assertEquals(QuestKind.values().length, colours.size());
    }

    @Test
    void theBargainerDealsInBigContractsAndSellsMoreToTheRenowned() {
        Board.HiveFact h = new Board.HiveFact(1, OW, 0, 64, 0, 60);
        Board.HoldFact hold = new Board.HoldFact(2, OW, 0, 60, 0, 50, 3, 0, 7, false, false, false, -1);
        List<Board.Offer> big = Board.big(offers(new Board.Facts(List.of(h), List.of(hold), List.of(), List.of())));
        assertEquals(EnumSet.of(QuestKind.HUNT), kinds(big, 1));
        assertEquals(EnumSet.of(QuestKind.CUT), kinds(big, 2));
        // His price is no risk to pick on the board, and it pays half again.
        assertFalse(Modifier.RISKS.contains(Modifier.BARGAIN));
        assertTrue(Pay.of(QuestKind.HUNT, 60, 1, EnumSet.of(Modifier.BARGAIN)).renown() >= Pay.of(QuestKind.HUNT, 60, 1, Set.of()).renown() * 1.4);
        assertTrue(BargainerStock.forRank(0).size() < BargainerStock.forRank(3).size());
        assertEquals(BargainerStock.ALL.size(), BargainerStock.forRank(Renown.RANKS.length - 1).size());
        for (BargainerStock.Ware w : BargainerStock.ALL) assertTrue(w.price() > 0 && w.price() <= 64, w.id());
    }

    @Test
    void aHivesQuarryKeepsItsName() {
        assertEquals(Quarry.name(42), Quarry.name(42));
        Set<String> names = new java.util.HashSet<>();
        for (long h = 0; h < 40; h++) names.add(Quarry.name(h));
        assertTrue(names.size() > 20, "quarries aren't all alike: " + names.size());
    }

    @Test
    void risksAreOfferedOnlyWhereTheyBite() {
        long day = 40, seed = 1234;
        Map<QuestKind, Board.Offer> errands = new java.util.EnumMap<>(QuestKind.class);
        for (Board.Offer o : Errands.daily(day, seed)) errands.putIfAbsent(o.kind(), o);
        // Bench work: nothing near it to fight, nothing to die of; only the rush.
        for (QuestKind k : List.of(QuestKind.FORGE, QuestKind.TEMPER, QuestKind.ARMOURER, QuestKind.COMMISSION, QuestKind.REQUISITION, QuestKind.BREW))
            assertEquals(List.of(Modifier.RUSHED), Modifier.risks(errands.get(k)), k.name());
        // The Backrooms: everything bites there.
        assertEquals(Modifier.RISKS, Modifier.risks(errands.get(QuestKind.CHART)));
        // A bounty is a fight with no one place to it: one life and the rush.
        assertEquals(List.of(Modifier.ONE_LIFE, Modifier.RUSHED), Modifier.risks(errands.get(QuestKind.BOUNTY)));
        // A trap or a structure: a place to fight, but no Hive to hunt you.
        assertEquals(List.of(Modifier.NO_HEALING, Modifier.ONE_LIFE, Modifier.RUSHED), Modifier.risks(Errands.trap(OW, 0, 40, 0, 20)));
        assertEquals(List.of(Modifier.NO_HEALING, Modifier.ONE_LIFE, Modifier.RUSHED), Modifier.risks(Errands.delve("minecraft:stronghold", OW, 0, 30, 0)));
        // The Blight's own work takes them all, but the night (and the Crucible) sets the pace, not you.
        Board.HoldFact h = new Board.HoldFact(1, OW, 0, 60, 0, 30, 3, 0, 7, false, false, false, -1);
        for (Board.Offer o : offers(new Board.Facts(List.of(), List.of(h), List.of(), List.of()))) assertEquals(Modifier.RISKS, Modifier.risks(o), o.kind().name());
        Board.Offer line = new Board.Offer(Board.key(QuestKind.HOLD_LINE, Board.TargetType.VILLAGE, 3), QuestKind.HOLD_LINE, Board.TargetType.VILLAGE, 3, OW, 0, 60, 0, 40, 3, 1, 1);
        assertEquals(List.of(Modifier.NO_HEALING, Modifier.ONE_LIFE, Modifier.HUNTED), Modifier.risks(line));
        // A contract saved with a risk that doesn't fit drops it (and its pay).
        Contract old = new Contract(errands.get(QuestKind.FORGE), Modifier.bits(EnumSet.of(Modifier.NO_HEALING, Modifier.HUNTED, Modifier.RUSHED)), 0, 0);
        assertEquals(EnumSet.of(Modifier.RUSHED), old.modifiers());
        assertEquals(Pay.of(QuestKind.FORGE, old.offer().strain(), 1, EnumSet.of(Modifier.RUSHED)), old.pay());
        // Bargains still come along whatever the kind.
        assertTrue(new Contract(line, Modifier.bits(EnumSet.of(Modifier.BARGAIN, Modifier.RUSHED)), 0, 0).modifiers().equals(EnumSet.of(Modifier.BARGAIN)));
    }

    @Test
    void theBookOffersAForgeErrandOnlyTheRush() {
        Board.Offer forge = null;
        for (Board.Offer o : Errands.daily(40, 1234)) if (o.kind() == QuestKind.FORGE) forge = o;
        LedgerView v = new LedgerView(new LedgerView.Data(0, List.of(forge), List.of(), null, Map.of(), List.of(), OW, 0, 0, ""));
        v.draw(new Blank(), 0, 0, -1, -1, 0);
        // Click down the side panel: only one risk row turns anything on, and it's the rush.
        for (int y = 46; y < LedgerView.H - 30; y++) {
            v.click(200, y);
            v.draw(new Blank(), 0, 0, -1, -1, 0);
        }
        assertTrue(v.risks().stream().allMatch(m -> m == Modifier.RUSHED), "only the rush: " + v.risks());
        assertFalse(v.risks().isEmpty(), "the rush row is there");
    }

    @Test
    void payGrowsWithStrainAndRisk() {
        Pay low = Pay.of(QuestKind.CUT, 20, 3, Set.of()), high = Pay.of(QuestKind.CUT, 200, 3, Set.of());
        assertTrue(high.renown() > low.renown() && high.xp() > low.xp());
        Pay risky = Pay.of(QuestKind.CUT, 20, 3, EnumSet.allOf(Modifier.class));
        assertTrue(risky.renown() > low.renown() * 2.5);
        assertTrue(risky.relics() > low.relics(), "all three risks add a relic");
        assertTrue(Pay.of(QuestKind.UNMAKE, 150, 1, Set.of()).renown() > Pay.of(QuestKind.DETHRONE, 150, 1, Set.of()).renown() * 2);
        assertEquals(EnumSet.of(Modifier.HUNTED, Modifier.ONE_LIFE), Modifier.of(Modifier.bits(EnumSet.of(Modifier.HUNTED, Modifier.ONE_LIFE))));
    }

    @Test
    void renownOpensHarderContracts() {
        assertEquals(0, Renown.rank(0));
        assertEquals(1, Renown.rank(Renown.AT[1]));
        assertEquals(Renown.AT.length - 1, Renown.rank(1_000_000));
        for (int r = 1; r < Renown.AT.length; r++) {
            assertTrue(Renown.maxStrain(r) > Renown.maxStrain(r - 1));
            assertTrue(Renown.slots(r) >= Renown.slots(r - 1));
        }
        assertEquals(0, Renown.needed(10));
        assertTrue(Renown.needed(500) >= 5);
        assertEquals(0, Renown.toNext(1_000_000));
    }

    /** A canvas that only measures (text 6 px a letter). */
    private static final class Blank implements Canvas {
        public void fill(int x0, int y0, int x1, int y1, int argb) {}
        public int text(String key, int x, int y, int argb, Object... args) { return width(key, args); }
        public int width(String key, Object... args) { return key.length() * 6; }
        public void scaled(String key, float x, float y, float scale, int argb, Object... args) {}
        public int paragraph(String key, int x, int y, int w, int argb) { return 30; }
        public void icon(Icon icon, int x, int y, float scale) {}
        public void tip(int x, int y, int w, int h, String key, Object... args) {}
    }

    @Test
    void theBooksClicksTakeAContractWithItsRisks() {
        Board.HoldFact h = new Board.HoldFact(1, OW, 0, 60, 0, 30, 3, 0, 7, false, false, false, -1);
        List<Board.Offer> os = offers(new Board.Facts(List.of(), List.of(h), List.of(), List.of()));
        LedgerView v = new LedgerView(new LedgerView.Data(0, os, List.of(), null, Map.of(), List.of(), OW, 0, 0, ""));
        v.draw(new Blank(), 0, 0, -1, -1, 0);
        // The first risk row: toggle it, then take the contract.
        Integer riskY = null;
        for (int y = 46; y < LedgerView.H && riskY == null; y++) {
            v.click(200, y);
            v.draw(new Blank(), 0, 0, -1, -1, 0);
            if (!v.risks().isEmpty()) riskY = y;
        }
        assertNotNull(riskY, "a risk row to click");
        assertEquals(List.of(Modifier.NO_HEALING), v.risks());
        LedgerView.Action a = v.click(200, LedgerView.H - 20);
        assertNotNull(a);
        assertEquals(LedgerView.Action.Kind.ACCEPT, a.kind());
        assertEquals(os.get(0).key(), a.key());
        assertEquals(Modifier.bits(EnumSet.of(Modifier.NO_HEALING)), a.mods());
        // Too strong a target for an unknown: nothing to take.
        Board.HoldFact strong = new Board.HoldFact(2, OW, 0, 60, 0, 300, 3, 0, 7, false, false, false, -1);
        LedgerView w = new LedgerView(new LedgerView.Data(0, offers(new Board.Facts(List.of(), List.of(strong), List.of(), List.of())), List.of(), null,
                Map.of(), List.of(), OW, 0, 0, ""));
        w.draw(new Blank(), 0, 0, -1, -1, 0);
        assertNull(w.click(200, LedgerView.H - 20));
        // Tabs switch.
        v.click(6 + 82 + 10, 30);
        assertEquals(LedgerView.Tab.CONTRACTS, v.tab());
    }

    @Test
    void theCompassReadsLikeMinecraft() {
        assertEquals("N", LedgerView.compass(0, -100));
        assertEquals("S", LedgerView.compass(0, 100));
        assertEquals("E", LedgerView.compass(100, 0));
        assertEquals("W", LedgerView.compass(-100, 0));
        assertEquals("NE", LedgerView.compass(100, -100));
    }
}
