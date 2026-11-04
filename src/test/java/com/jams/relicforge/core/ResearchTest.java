package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.research.Conduct;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.DeedRule;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Fund;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.Inquiry;
import com.jams.relicforge.core.research.Notability;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.ResearchBag;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.TitleProfile;
import com.jams.relicforge.core.research.TitleMark;
import com.jams.relicforge.core.research.TitleRoller;
import com.jams.relicforge.core.research.TitleTheme;
import com.jams.relicforge.core.research.Verb;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ResearchTest {
    static Deed deed(double base, int target, int level, Set<Qualifier> qs, Set<String> tags) {
        return new Deed(Verb.SLAY, "test:thing", "a Thing", base, target, level, qs, tags, 1, 1);
    }

    static Map<String, TitleTheme> shippedThemes() {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        Path dir = Path.of("src/main/resources/data/relicforge/relicforge/title");
        try (var s = Files.list(dir)) {
            for (Path p : s.toList()) files.add(new PoolLoader.RawFile("relicforge", "title/" + p.getFileName(), Files.readString(p)));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        TitleTheme.Result r = TitleTheme.load(files);
        assertEquals(List.of(), r.errors());
        return r.themes();
    }

    /** The test command's titles (/relicforge research title): every shipped theme gives one, at every rank. */
    @Test
    void everyThemeGivesATitleOfItself() {
        for (TitleTheme theme : shippedThemes().values()) {
            for (Grade g : List.of(Grade.FINDING, Grade.DISCOVERY, Grade.BREAKTHROUGH, Grade.LEGEND)) {
                Title t = TitleRoller.of(theme, g, 42, "a test subject", 10, "", 1);
                assertNotNull(t, theme.id() + " at " + g);
                assertEquals(theme.id(), t.theme());
                assertEquals(g.titleRank, t.rank());
            }
        }
    }

    @Test
    void gradesFromScore() {
        assertNull(Grade.of(Grade.NOTE.at - 0.1), "below a Note");
        Grade[] all = Grade.values();
        for (int i = 0; i < all.length; i++) {
            assertEquals(all[i], Grade.of(all[i].at));
            if (i > 0) assertEquals(all[i - 1], Grade.of(all[i].at - 0.1), "each band runs up to the next");
        }
        assertEquals(Grade.LEGEND, Grade.of(1e9));
    }

    @Test
    void threatDoublesEveryTenLevelsAndIsCapped() {
        assertEquals(1, Notability.threat(-1, 30));
        assertEquals(1, Notability.threat(20, 20), 1e-9);
        assertEquals(2, Notability.threat(30, 20), 1e-9);
        assertEquals(0.5, Notability.threat(10, 20), 1e-9);
        assertEquals(4, Notability.threat(60, 1), 1e-9);
        assertEquals(0.25, Notability.threat(1, 60), 1e-9);
    }

    @Test
    void qualifiersStackWithDiminishingReturns() {
        Deed one = deed(10, -1, 10, EnumSet.of(Qualifier.UNARMOURED), Set.of());
        assertEquals(2.0, Notability.qualifiers(one), 1e-9);
        Deed three = deed(10, -1, 10, EnumSet.of(Qualifier.UNARMOURED, Qualifier.HALF_HEART, Qualifier.BARE_HANDED), Set.of());
        // 2.5 in full, then sqrt(2) and sqrt(1.8)
        assertEquals(2.5 * Math.sqrt(2) * Math.sqrt(1.8), Notability.qualifiers(three), 1e-9);
        assertTrue(Notability.qualifiers(three) < 2.5 * 2 * 1.8);
    }

    @Test
    void signatureIsVerbSubjectAndTwoHeaviest() {
        Deed d = deed(10, -1, 10, EnumSet.of(Qualifier.UNARMOURED, Qualifier.HALF_HEART, Qualifier.DARKNESS), Set.of());
        assertEquals("slay|test:thing|half_heart|unarmoured", d.signature());
        // Doing it harder is a new deed.
        assertNotEquals(d.signature(), deed(10, -1, 10, EnumSet.of(Qualifier.UNARMOURED), Set.of()).signature());
    }

    @Test
    void farmedKillsAreNotNotable() {
        Dossier dz = new Dossier();
        Deed d = deed(40, 50, 10, EnumSet.of(Qualifier.UNARMOURED), Set.of()).withLegitimacy(0);
        Dossier.Outcome o = dz.record(d, 0, 1, 0, Map.of(), s -> true, "", 1, "");
        assertFalse(o.notable());
        assertTrue(dz.findings.isEmpty());
    }

    @Test
    void repeatsHalveAndCoolOverDays() {
        Dossier dz = new Dossier();
        Deed d = deed(20, -1, 1, Set.of(), Set.of());
        double a = dz.record(d, 0, 1, 0, Map.of(), s -> true, "", 1, "").score().total();
        double b = dz.record(d, 10, 1, 0, Map.of(), s -> true, "", 1, "").score().total();
        double c = dz.record(d, 20, 1, 0, Map.of(), s -> true, "", 1, "").score().total();
        assertEquals(a / 2, b, 0.01);
        assertEquals(a / 4, c, 0.01);
        // Three days later it is new again.
        double later = dz.record(d, 20 + 4 * 24000, 1, 0, Map.of(), s -> true, "", 1, "").score().total();
        assertEquals(a, later, 1e-6);
    }

    @Test
    void fundPaysWhatItCanAndOwesTheRest() {
        double cap = Fund.capacity(1);
        assertTrue(Fund.capacity(60) > cap, "the fund grows with level");
        Fund.Payment p = Fund.pay(cap, 100, 1);
        assertEquals(cap, p.paid(), 1e-9);
        assertEquals(100 - cap, p.owed(), 1e-9);
        // A third a day.
        assertEquals(cap / 3, Fund.refilled(0, Fund.DAY, 1), 1e-9);
        assertEquals(cap, Fund.refilled(0, 10 * Fund.DAY, 1), 1e-9);
    }

    @Test
    void aLegendDeedPaysALegendBagAndTheFundGoesIntoDeficit() {
        Dossier dz = new Dossier();
        // P13: a level 1 player does a Legend deed: the Legend bag now (it used to be capped at a Note's), the fund
        // a fund's worth below empty, nothing owed.
        Deed d = deed(600, -1, 1, Set.of(), Set.of("blight"));
        Dossier.Outcome o = dz.record(d, 0, 1, 0, Map.of(), s -> true, "", 1, "");
        assertEquals(Grade.LEGEND, o.grade());
        assertEquals(Grade.LEGEND, o.bag());
        assertEquals(0, dz.owed, 1e-9);
        assertEquals(-Fund.capacity(1), dz.fund, 1e-9);
        // The next small deed finds the fund in deficit: no bag now, and its debt is capped at one fund's worth.
        Dossier.Outcome next = dz.record(deed(28, -1, 1, Set.of(), Set.of("rain")), 10, 1, 0, Map.of(), s -> true, "", 1, "");
        assertNull(next.bag());
        assertTrue(dz.owed <= Fund.capacity(1) + 1e-9);
    }

    @Test
    void owedIsPaidWholeWhenTheFundCanHoldIt() {
        Dossier dz = new Dossier();
        // Level 20 (a fund of 100): a deed of 150 pays a Discovery's bag now and owes 50, paid whole once the fund holds it.
        Deed d = deed(150, -1, 20, Set.of(), Set.of("blight"));
        Dossier.Outcome o = dz.record(d, 0, 1, 0, Map.of(), s -> true, "", 1, "");
        assertEquals(Grade.DISCOVERY, o.bag());
        assertTrue(dz.owed > 0 && dz.owed <= Fund.capacity(20) + 1e-9);
        double owed = dz.owed;
        assertNull(dz.payOwed(100, 20)); // nothing in the fund yet
        assertEquals(Grade.of(owed), dz.payOwed(3 * 24000, 20));
        assertEquals(Set.of("blight"), dz.owedTags);
    }

    @Test
    void newPlayersGetThreeDistinctInquiriesFromTheirSeed() {
        List<String> a = Inquiry.first(42), b = Inquiry.first(42), c = Inquiry.first(43);
        assertEquals(3, new HashSet<>(a).size());
        assertEquals(a, b);
        assertNotEquals(a, c);
    }

    @Test
    void inquiriesScoreMoreAndCloseOnADiscovery() {
        Dossier dz = new Dossier();
        dz.start(7, 10, 0);
        String line = dz.inquiries.get(0);
        Set<String> tags = Inquiry.byId(line).tags();
        Deed d = deed(100, -1, 10, Set.of(), tags);
        Dossier.Outcome o = dz.record(d, 0, 7, 0, Map.of(), s -> true, "", 1, "");
        assertEquals(1.5, o.score().inquiry());
        assertEquals(line, o.closed());
        assertNotNull(o.opened());
        assertFalse(dz.inquiries.contains(line));
        assertEquals(3, dz.inquiries.size());
    }

    @Test
    void bagsNeverGiveMythicAndArtifactsStayAtRare() {
        SeededRandom r = new SeededRandom(5);
        int fabledArtifacts = 0;
        for (Grade g : Grade.values()) {
            for (int i = 0; i < 2000; i++) {
                ResearchBag b = ResearchBag.roll(g, r);
                for (Rarity x : b.relics()) assertNotEquals(Rarity.MYTHIC, x);
                for (Rarity x : b.artifacts()) {
                    assertNotEquals(Rarity.MYTHIC, x);
                    if (x == Rarity.FABLED) {
                        assertEquals(Grade.LEGEND, g);
                        fabledArtifacts++;
                    }
                }
                if (g == Grade.LEGEND) assertEquals(Rarity.FABLED, b.relics().get(0));
                if (!g.atLeast(Grade.BREAKTHROUGH)) for (Rarity x : b.relics()) assertNotEquals(Rarity.FABLED, x);
            }
        }
        assertTrue(fabledArtifacts > 100 && fabledArtifacts < 300, "about 10% of Legend bags: " + fabledArtifacts);
    }

    @Test
    void shippedThemesLoadAndEveryTitleBuildsAsAPiece() {
        Map<String, TitleTheme> themes = shippedThemes();
        boolean anyFallback = false;
        for (TitleTheme t : themes.values()) {
            anyFallback |= t.any();
            for (int b = 0; b < t.boons().size(); b++) {
                for (int q = 0; q < t.quirks().size(); q++) {
                    Title title = new Title("k" + b + q, t.id(), "the Test", b, List.of(q), Rarity.RARE, false, "s", "", 1);
                    ArtifactProfile p = TitleProfile.of(title, t, true);
                    assertNotNull(p, t.id());
                    assertTrue(p.affixes().size() >= 1, t.id());
                    assertTrue(p.genome().kind().trinket());
                }
            }
        }
        assertTrue(anyFallback, "one theme answers any deed, so a Breakthrough always earns a title");
    }

    @Test
    void aDangerousDeedEarnsATitleAndRepeatsGrowIt() {
        Map<String, TitleTheme> themes = shippedThemes();
        Dossier dz = new Dossier();
        Deed d = deed(60, -1, 30, EnumSet.of(Qualifier.UNARMOURED, Qualifier.HALF_HEART), Set.of("boss"));
        Dossier.Outcome o = dz.record(d, 0, 9, 0, themes, s -> true, "Slew a Thing", 1, "");
        assertTrue(o.grade().atLeast(Grade.BREAKTHROUGH));
        assertNotNull(o.earned());
        assertTrue(o.earned().first());
        assertTrue(o.earned().name().startsWith("First "));
        assertEquals(2, o.earned().quirks().size());
        assertEquals(List.of(o.earned().key()), dz.worn);
        // Same deed, far bigger, days later: the same title grows.
        Deed bigger = new Deed(Verb.SLAY, "test:thing", "a Thing", 3000, -1, 30, EnumSet.of(Qualifier.UNARMOURED, Qualifier.HALF_HEART),
                Set.of("boss"), 1, 1);
        Dossier.Outcome o2 = dz.record(bigger, 10 * 24000, 9, 0, themes, s -> false, "", 11, "");
        assertNull(o2.earned());
        assertNotNull(o2.grown());
        assertEquals(Rarity.MYTHIC, o2.grown().rank());
        assertEquals(1, dz.titles.size());
    }

    @Test
    void unarmouredThemeMatchesUnarmouredDeeds() {
        Map<String, TitleTheme> themes = shippedThemes();
        TitleTheme t = themes.get("unarmoured");
        assertNotNull(t);
        assertEquals("unarmoured", t.conduct());
        assertTrue(t.fit(Set.of("unarmoured"), Verb.SLAY) > 0);
    }

    @Test
    void conductsAndTheBoonSleeping() {
        Conduct.State bare = new Conduct.State(0, true, 0, 1);
        Conduct.State armed = new Conduct.State(2, false, 3, 0.5);
        for (Conduct c : Conduct.values()) {
            assertTrue(c.kept(bare), c.id());
            assertFalse(c.kept(armed), c.id());
        }
        Map<String, TitleTheme> themes = shippedThemes();
        TitleTheme t = themes.get("unarmoured");
        Title title = new Title("k", t.id(), "the Unarmoured", 0, List.of(0), Rarity.RARE, false, "s", "", 1);
        assertTrue(TitleProfile.of(title, t, true).affixes().size() > TitleProfile.of(title, t, false).affixes().size());
    }

    @Test
    void wornSlotsFollowRenownAndCoolDown() {
        assertEquals(1, Dossier.slots(0));
        assertEquals(2, Dossier.slots(2));
        assertEquals(3, Dossier.slots(4));
        Dossier dz = new Dossier();
        dz.titles.add(new Title("a", "x", "A", 0, List.of(0), Rarity.RARE, false, "s1", "", 1));
        dz.titles.add(new Title("b", "x", "B", 0, List.of(0), Rarity.RARE, false, "s2", "", 1));
        assertFalse(dz.wear(1, "a", 0, 0)); // a second slot needs trusted
        assertTrue(dz.wear(0, "a", 0, 0));
        assertFalse(dz.wear(0, "b", 0, 100)); // cooling down
        assertTrue(dz.wear(0, "b", 0, 24000));
        assertEquals("B", dz.shown(0).name());
        assertFalse(dz.wear(0, "nope", 0, 99999));
    }

    @Test
    void writeupsRoundTrip() {
        Deed d = deed(10, -1, 10, EnumSet.of(Qualifier.UNARMOURED, Qualifier.HALF_HEART), Set.of());
        com.jams.relicforge.core.research.Writeup w = com.jams.relicforge.core.research.Writeup.of(d);
        assertEquals("slay|a Thing|half_heart,unarmoured", w.encode());
        assertEquals(w, com.jams.relicforge.core.research.Writeup.decode(w.encode()));
        assertNull(com.jams.relicforge.core.research.Writeup.decode("nonsense"));
    }

    /** rf402: every theme rolls one of three quirks and carries marks; marks grow in number and size with rank. */
    @Test
    void themesHaveThreeQuirksAndMarksThatGrowWithRank() {
        Map<String, TitleTheme> themes = shippedThemes();
        assertTrue(themes.size() >= 45, "themes: " + themes.size());
        for (TitleTheme t : themes.values()) {
            assertEquals(3, t.quirks().size(), t.id());
            assertTrue(t.marks().size() >= 3, t.id());
            Title low = new Title("mark-key", t.id(), "the Test", 0, List.of(0), Rarity.UNCOMMON, false, "s", "", 1);
            Title high = new Title("mark-key", t.id(), "the Test", 0, List.of(0), Rarity.MYTHIC, false, "s", "", 1);
            Title first = new Title("mark-key", t.id(), "the Test", 0, List.of(0), Rarity.FABLED, true, "s", "", 1);
            List<TitleMark.Worn> a = TitleMark.of(low, t), b = TitleMark.of(high, t);
            assertEquals(1, a.size(), t.id());
            assertEquals(3, b.size(), t.id());
            assertEquals(3, TitleMark.of(first, t).size(), t.id());
            // Growing keeps the marks it had and makes them stronger.
            assertEquals(a.get(0).of(), b.get(0).of(), t.id());
            assertEquals(a.get(0).share() * 3.6, b.get(0).share(), 1e-9, t.id());
            for (TitleMark m : t.marks()) {
                if (m.kind() == TitleMark.Kind.ATTRIBUTE) {
                    assertTrue(m.of().startsWith("minecraft:generic.") || m.of().startsWith("relicforge:"), m.of());
                    assertTrue(m.min() > 0 && m.max() <= 0.16, t.id() + " " + m.of());
                } else if (m.kind() == TitleMark.Kind.DEALT) {
                    // All damage stays modest; one kind, or one kind of foe, can run higher.
                    assertTrue(m.min() > 0 && m.max() <= (m.of().equals("any") ? 0.08 : 0.16), t.id() + " " + m.of());
                } else {
                    // A narrow kind (wither, fall) may near immunity at Mythic; all damage, or a kind of foe, stays modest.
                    boolean broad = m.of().equals("any") || m.of().startsWith("from:") || m.of().equals("melee") || m.of().equals("projectile");
                    assertTrue(m.max() < 0 && m.min() >= (broad ? -0.12 : -0.6), t.id() + " " + m.of());
                }
            }
        }
    }

    /** rf402: the advancements the Ledger notes all load, and every tag they carry finds a theme. */
    @Test
    void shippedDeedsLoadAndFindThemes() {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        Path dir = Path.of("src/main/resources/data/relicforge/relicforge/deed");
        try (var s = Files.list(dir)) {
            for (Path p : s.toList()) files.add(new PoolLoader.RawFile("relicforge", "deed/" + p.getFileName(), Files.readString(p)));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        DeedRule.Result r = DeedRule.load(files);
        assertEquals(List.of(), r.errors());
        assertTrue(r.byAdvancement().size() >= 40, "deeds: " + r.byAdvancement().size());
        Map<String, TitleTheme> themes = shippedThemes();
        for (DeedRule d : r.byAdvancement().values()) {
            assertEquals(Verb.ACHIEVE, d.verb());
            for (String tag : d.tags())
                assertTrue(themes.values().stream().anyMatch(t -> t.fit(Set.of(tag), d.verb()) > 0 && !t.any()), d.id() + " " + tag);
        }
    }
}
