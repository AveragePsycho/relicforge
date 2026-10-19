package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.patron.Pact;
import com.jams.relicforge.core.patron.PatronKind;
import com.jams.relicforge.core.patron.PatronPanel;
import com.jams.relicforge.core.patron.PatronRequest;
import com.jams.relicforge.core.patron.PatronSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PatronRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Widget;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Cornerstone 16, the Patron: who binds, what its rite rolls, how a pact gains, spends, fades and does deeds, and its page. */
class PatronTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static String lang() throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    private static Rite compose(Rarity r, String delivery, boolean alone, Set<String> components, List<String> elements, long seed) {
        RiteContext ctx = Rites.context(seed, r, List.of("active"), elements, Signature.Side.BLESSING, delivery, components);
        if (alone) ctx = ctx.alone();
        return new PatronRite().compose(ctx, new SeededRandom(seed), 1);
    }

    private static PatronSpec spec(Rarity r, boolean alone) {
        return PatronSpec.of(compose(r, "beseech", alone, Set.of("beseech"), List.of("water"), 7));
    }

    @Test
    void beseechAlwaysBindsThePatronFromRare() {
        assertEquals(Set.of(PatronRite.ID), Rites.castKinds("beseech"));
        for (String id : List.of("beseech")) {
            assertTrue(pool.require(AxisType.DELIVERY, id).minRarity().atLeast(Rarity.RARE));
        }
        assertTrue(pool.require(AxisType.PAYLOAD, "offering").minRarity().atLeast(Rarity.RARE));
        assertTrue(pool.require(AxisType.MOTIF, "invocation").minRarity().atLeast(Rarity.RARE));
        assertTrue(pool.require(AxisType.MODIFIER, "faithful").minRarity().atLeast(Rarity.RARE));
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, "beseech", List.of("heal"), List.of(), List.of(), List.of("radiance")).signature().rite();
                assertEquals(PatronRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                Rite viaPayload = relic(seed, r, "bolt", List.of("offering"), List.of(), List.of(), List.of("fire")).signature().rite();
                assertEquals(PatronRite.ID, viaPayload.kind());
                assertEquals(Rite.KILL, viaPayload.trigger(), "a bolt's patron answers kills");
                Rite viaMotif = relic(seed, r, "bolt", List.of("burst_damage"), List.of("invocation"), List.of(), List.of("ice")).signature().rite();
                assertEquals(PatronRite.ID, viaMotif.kind());
            }
        }
    }

    @Test
    void aPassivesPatronSavesYouFromKillingBlows() {
        Rite r = compose(Rarity.RARE, "", false, Set.of(), List.of("radiance"), 3);
        assertEquals(Rite.FATAL, r.trigger());
        assertTrue(r.cooldownSeconds() > 0);
        assertTrue(PatronSpec.of(r).saveCost() > PatronSpec.of(r).boonCost());
    }

    @Test
    void ranksAddDeedsGiftsAndTheCall() {
        PatronSpec rare = spec(Rarity.RARE, false), fabled = spec(Rarity.FABLED, false), mythic = spec(Rarity.MYTHIC, false);
        assertFalse(rare.requests());
        assertEquals(0, rare.gifts());
        assertFalse(rare.callable());
        assertTrue(fabled.requests());
        assertEquals(2, fabled.gifts());
        assertFalse(fabled.callable());
        assertTrue(mythic.requests());
        assertEquals(4, mythic.gifts());
        assertTrue(mythic.callable());
        assertEquals(1, mythic.boonBoost());
        assertTrue(fabled.boonCost() < rare.boonCost() && mythic.boonCost() < fabled.boonCost());
    }

    @Test
    void aLonePatronIsStronger() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            PatronSpec with = spec(r, false), alone = spec(r, true);
            assertTrue(alone.boonCost() < with.boonCost(), r.name());
            assertTrue(alone.boonSeconds() > with.boonSeconds(), r.name());
            assertTrue(alone.gain() > with.gain(), r.name());
            assertTrue(alone.gifts() >= with.gifts(), r.name());
        }
        assertEquals(3, spec(Rarity.FABLED, true).gifts());
    }

    @Test
    void faithfulSlowsTheFadingAndSweetensTheGiving() {
        PatronSpec plain = PatronSpec.of(compose(Rarity.FABLED, "beseech", false, Set.of("beseech"), List.of("water"), 1));
        PatronSpec faithful = PatronSpec.of(compose(Rarity.FABLED, "beseech", false, Set.of("beseech", "faithful"), List.of("water"), 1));
        assertEquals(plain.decay() / 2, faithful.decay(), 1e-9);
        assertEquals(plain.gain() + 0.25, faithful.gain(), 1e-9);
    }

    @Test
    void elementsDrawTheirPatronsAndEveryPatronCanBeDrawn() {
        Set<String> seen = new HashSet<>();
        int drowned = 0;
        for (long seed = 0; seed < 300; seed++) {
            if (PatronSpec.of(compose(Rarity.RARE, "beseech", false, Set.of("beseech"), List.of("water"), seed)).patron() == PatronKind.DROWNED_GOD) {
                drowned++;
            }
            seen.add(PatronSpec.of(compose(Rarity.RARE, "beseech", false, Set.of("beseech"), List.of("metal"), seed)).patron().id());
            seen.add(PatronSpec.of(compose(Rarity.RARE, "beseech", false, Set.of("beseech"), List.of("force"), seed)).patron().id());
        }
        assertTrue(drowned > 200, "water leans hard to the Drowned God: " + drowned);
        for (PatronKind k : PatronKind.ALL) assertTrue(seen.contains(k.id()) || k.pull(List.of("metal")) == 0, k.id());
        assertEquals(PatronKind.ALL.size(), PatronKind.ALL.stream().map(PatronKind::id).distinct().count());
    }

    @Test
    void favourCapsFadesAndBuysMood() {
        PatronSpec s = spec(Rarity.FABLED, false);
        Pact p = Pact.NEW.gain(500, 1000, s);
        assertEquals(PatronSpec.MAX, p.favourAt(1000, s), 1e-9);
        assertEquals(Pact.Mood.EXALTED, p.mood(1000, s));
        assertEquals(PatronSpec.MAX - s.decay(), p.favourAt(1000 + 24000, s), 1e-6, "a day untended fades it");
        assertNull(Pact.NEW.spend(1, 0, s), "nothing to spend");
        Pact spent = p.spend(s.boonCost(), 1000, s);
        assertEquals(PatronSpec.MAX - s.boonCost(), spent.favourAt(1000, s), 1e-9);
        assertEquals(Pact.Mood.RESTLESS, Pact.NEW.mood(0, s));
        Pact aggrieved = new Pact(20, 0, 2, 2, 0, null);
        assertEquals(Pact.Mood.WRATHFUL, aggrieved.mood(0, s));
        assertEquals(0, aggrieved.giftsActive(0, s), "a wrathful patron withholds its gifts");
        assertEquals(2, new Pact(60, 0, 0, 2, 0, null).giftsActive(0, s));
        assertEquals(0, new Pact(10, 0, 0, 2, 0, null).giftsActive(0, s), "nor does a restless one grant them");
    }

    @Test
    void deedsAreOfferedTakenOnDoneAndGrantGifts() {
        PatronSpec s = spec(Rarity.FABLED, false);
        assertSame(Pact.Event.NONE, Pact.NEW.petition(spec(Rarity.RARE, false), 1).event(), "a Rare patron asks nothing");
        Pact.Outcome asked = Pact.NEW.petition(s, 42);
        assertEquals(Pact.Event.OFFERED, asked.event());
        PatronRequest r = asked.pact().request();
        assertFalse(r.accepted());
        Pact.Outcome taken = asked.pact().accept(100);
        assertEquals(Pact.Event.ACCEPTED, taken.event());
        assertEquals(100 + PatronRequest.TIME, taken.pact().request().deadline());

        // A slaying deed done kill by kill.
        Pact slay = new Pact(10, 0, 1, 0, 0, new PatronRequest(PatronRequest.SLAY, "undead", 3, 0, 0, 0, 20, false)).accept(0).pact();
        assertEquals(Pact.Event.NONE, slay.killed("beast", 10, s).event(), "the wrong kind doesn't count");
        Pact.Outcome one = slay.killed("undead", 10, s);
        assertEquals(Pact.Event.ADVANCED, one.event());
        Pact.Outcome last = one.pact().killed("undead", 20, s).pact().killed("undead", 30, s);
        assertEquals(Pact.Event.GIFT, last.event());
        assertNull(last.pact().request());
        assertEquals(1, last.pact().gifts());
        assertEquals(1, last.pact().done());
        assertEquals(0, last.pact().grievance(), "a deed done makes up for a grievance");
        assertTrue(last.pact().favourAt(30, s) > 25);

        // Gifts stop at the rite's count; deeds still pay.
        Pact full = new Pact(0, 0, 0, 2, 5, new PatronRequest(PatronRequest.VISIT, "nether", 1, 0, 0, 0, 20, false)).accept(0).pact();
        Pact.Outcome visited = full.visited("nether", 5, s);
        assertEquals(Pact.Event.DONE, visited.event());
        assertEquals(2, visited.pact().gifts());
    }

    @Test
    void deedsRunOutAndRulesBreak() {
        PatronSpec s = spec(Rarity.FABLED, false);
        Pact keep = new Pact(50, 0, 0, 0, 0, new PatronRequest(PatronRequest.KEEP, "fasting", 120, 0, 0, 0, 20, false)).accept(0).pact();
        assertEquals(0, keep.request().fraction(60 * 20), 1e-9, "time alone keeps nothing: the runtime counts kept seconds");
        for (int i = 0; i < 60; i++) keep = keep.kept("fasting", i * 20, s).pact();
        assertEquals(0.5, keep.request().fraction(60 * 20), 1e-9);
        assertSame(keep, keep.kept("unscathed", 10, s).pact(), "another rule isn't this one");
        Pact broken = keep.broke("fasting", 60 * 20).pact();
        assertEquals(0, broken.request().fraction(60 * 20), 1e-9, "a broken fast starts over");
        assertSame(keep, keep.broke("unscathed", 10).pact(), "another rule isn't this one");
        Pact.Outcome o = new Pact.Outcome(broken, Pact.Event.NONE);
        for (int i = 0; i < 120; i++) o = o.pact().kept("fasting", 2000 + i * 20, s);
        assertEquals(Pact.Event.GIFT, o.event(), "kept long enough, it's done");
        Pact overdue = new Pact(50, 0, 0, 0, 0, new PatronRequest(PatronRequest.KEEP, "fasting", 1, 1, 0, 100, 20, true));
        assertEquals(Pact.Event.FAILED, overdue.check(100, s).event(), "done but past the deadline doesn't pay");

        // A slaying deed left undone runs out.
        Pact slay = new Pact(50, 0, 0, 0, 0, new PatronRequest(PatronRequest.SLAY, "undead", 5, 0, 0, 0, 20, false)).accept(0).pact();
        Pact.Outcome failed = slay.check(PatronRequest.TIME, s);
        assertEquals(Pact.Event.FAILED, failed.event());
        assertEquals(1, failed.pact().grievance());
        assertNull(failed.pact().request());
        assertTrue(failed.pact().favourAt(PatronRequest.TIME, s) < 50 - Pact.FAILED + 1e-9);

        Pact.Outcome refused = Pact.NEW.gain(30, 0, s).petition(s, 3).pact().refuse(0, s);
        assertEquals(Pact.Event.REFUSED, refused.event());
        assertEquals(30 * s.gain() - Pact.REFUSED, refused.pact().favourAt(0, s), 1e-9);
        assertEquals(Pact.Event.FAILED, slay.abandon(10, s).event());
    }

    @Test
    void everyDeedIsOneThatCanBeDone() {
        for (PatronKind k : PatronKind.ALL) {
            assertEquals(2, k.likes().size(), k.id());
            assertFalse(k.boon().isEmpty(), k.id());
            assertTrue(k.gifts().size() >= 4, k.id());
            assertTrue(k.offerings().size() >= 3, k.id());
            for (String like : k.likes()) assertTrue(PatronKind.Categories.ALL.contains(like), like);
            for (PatronKind.Ask a : k.asks()) {
                switch (a.type()) {
                    case PatronRequest.SLAY -> assertTrue(PatronKind.Categories.ALL.contains(a.target()), a.target());
                    case PatronRequest.VISIT -> assertTrue(PatronKind.Places.ALL.contains(a.target()), a.target());
                    case PatronRequest.KEEP -> assertTrue(PatronKind.Rules.ALL.contains(a.target()), a.target());
                    case PatronRequest.OFFER -> assertTrue(k.offerings().containsKey(a.target()), k.id() + " asks for what it won't take: " + a.target());
                    default -> fail(a.type());
                }
            }
            for (int done = 0; done < 10; done++) {
                PatronRequest r = PatronRequest.next(k, 99, done);
                assertTrue(r.needed() >= 1 && r.reward() > 0);
            }
        }
        // Deeds grow as more are done.
        assertTrue(PatronRequest.next(PatronKind.STARVED_SAINT, 5, 6).reward() > PatronRequest.next(PatronKind.STARVED_SAINT, 5, 0).reward());
    }

    @Test
    void pactsRoundTrip() {
        Pact p = new Pact(42.5, 1234, 1, 2, 3, new PatronRequest(PatronRequest.OFFER, "minecraft:cod", 9, 4, 0, 99999, 24, true));
        assertEquals(p, Pact.fromJson(p.toJson()));
        assertEquals(Pact.NEW, Pact.fromJson("not json"));
        assertEquals(new Pact(1, 2, 0, 0, 0, null), Pact.fromJson(new Pact(1, 2, 0, 0, 0, null).toJson()));
    }

    @Test
    void everyPressIsReachable() {
        for (boolean canCall : List.of(false, true))
            for (boolean requests : List.of(false, true))
                for (boolean secondary : List.of(false, true)) {
                    var acts = new ArrayList<>(PatronRite.actions(canCall, requests));
                    if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST));
                    var b = CastBindings.assign(acts);
                    for (var a : acts) if (!a.id().equals(CastBindings.SECONDARY)) assertTrue(b.reachable(a.id()), a.id());
                    assertEquals(PatronRite.BOON, b.idFor(CastBindings.Input.CAST));
                }
    }

    @Test
    void everyLineAndPanelTextHasWords() throws Exception {
        String lang = lang();
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (String delivery : List.of("beseech", "bolt", "")) {
                for (boolean alone : List.of(false, true)) {
                    Rite rite = compose(r, delivery, alone, Set.of("faithful"), List.of("shadow"), 11);
                    for (SignatureText.Line line : new PatronRite().explain(rite, "x", 40)) {
                        assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                    }
                }
            }
        }
        long now = 5000;
        for (PatronKind k : PatronKind.ALL) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                PatronSpec base = spec(r, false);
                PatronSpec s = new PatronSpec(k, "Ves", base.boonCost(), base.boonSeconds(), base.boonBoost(), base.gain(), base.decay(),
                        base.gifts(), base.requests(), base.callCost(), base.callSeconds(), base.chance(), base.saveCost());
                List<Pact> pacts = new ArrayList<>(List.of(Pact.NEW, new Pact(90, now, 0, 1, 1, null), new Pact(10, now, 3, 2, 2, null)));
                for (PatronKind.Ask a : k.asks()) {
                    PatronRequest req = new PatronRequest(a.type(), a.target(), 5, 0, 0, 0, 20, false);
                    pacts.add(new Pact(50, now, 0, 0, 0, req));
                    pacts.add(new Pact(50, now, 0, 0, 0, req.accept(now - 400)));
                }
                for (Pact p : pacts) {
                    for (List<PatronPanel.Carried> carried : List.of(List.<PatronPanel.Carried>of(),
                            List.of(new PatronPanel.Carried(k.offerings().keySet().iterator().next(), 12, 2)))) {
                        Page page = PatronPanel.page(s, p, now, carried, false);
                        Set<String> ids = new HashSet<>();
                        walk(page.body(), lang, ids);
                        assertTrue(ids.contains(PatronPanel.BOON));
                        assertEquals(s.callable(), ids.contains(PatronPanel.CALL));
                        if (s.requests() && p.request() == null) assertTrue(ids.contains(PatronPanel.PETITION));
                        if (!carried.isEmpty()) assertTrue(ids.contains(PatronPanel.OFFER + 0));
                    }
                }
            }
        }
        assertTrue(lang.contains("\"panel.relicforge.patron\""));
    }

    /** Every widget's own texts have lang lines (vanilla items, effects and levels aside); collects the ids that act. */
    private static void walk(Widget w, String lang, Set<String> ids) {
        if (!w.id().isEmpty()) ids.add(w.id());
        for (Object v : w.props().values()) texts(v, lang);
        for (Widget c : w.children()) walk(c, lang, ids);
    }

    private static void texts(Object v, String lang) {
        if (v instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k && !k.startsWith("item.") && !k.startsWith("effect.") && !k.startsWith("enchantment.")) {
                assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
            }
            for (Object o : m.values()) texts(o, lang);
        } else if (v instanceof List<?> l) {
            for (Object o : l) texts(o, lang);
        }
    }

    @Test
    void theNamesComeFromThePatron() {
        for (long seed = 0; seed < 50; seed++) {
            RelicGenome g = relic(seed, Rarity.FABLED, "beseech", List.of("heal"), List.of(), List.of(), List.of("fire"));
            Rite rite = g.signature().rite();
            PatronSpec s = PatronSpec.of(rite);
            assertTrue(s.fullName().endsWith(s.patron().title()), s.fullName());
            assertFalse(s.name().isBlank());
        }
        AxisEntry beseech = pool.require(AxisType.DELIVERY, "beseech");
        assertTrue(beseech.provides().contains("rite:patron"));
    }
}
