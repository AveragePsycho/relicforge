package com.jams.relicforge.core;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.puppet.Frame;
import com.jams.relicforge.core.puppet.Puppet;
import com.jams.relicforge.core.puppet.PuppetSpec;
import com.jams.relicforge.core.puppet.Rigs;
import com.jams.relicforge.core.puppet.Troupe;
import com.jams.relicforge.core.puppet.TroupePanel;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.PuppetryRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.summon.ThrallRecipe;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Cornerstone puppetry: the rite's rolls and cast actions, the troupe on the relic, and its panel page. */
class PuppetryTest {

    private static RiteContext ctx(Rarity r, String delivery, List<String> parts, List<String> elements) {
        List<String> comps = new ArrayList<>(parts);
        comps.add(delivery);
        return Rites.context(7, r, List.of("active"), elements, Signature.Side.BLESSING, delivery, comps);
    }

    private static Rite roll(Rarity r, String delivery, String... parts) {
        return Rites.roll(ctx(r, delivery, List.of(parts), List.of("psychic")), new SeededRandom(3), 1);
    }

    private static Frame frame(int i, boolean boss) {
        return new Frame(new Remains("minecraft:zombie", "entity.minecraft.zombie", 20 + i, 3, 0.6, 1.95, Remains.LAND, "", 100 + i), boss);
    }

    private static Troupe bench(int n) {
        Troupe t = Troupe.EMPTY;
        for (int i = 0; i < n; i++) t = t.withFrame(frame(i, false), 10);
        return t;
    }

    private static PuppetSpec spec(int fingers, int rank, boolean boss) {
        return new PuppetSpec(fingers, 0.5, 12, 6, 2, rank, boss, false);
    }

    @Test
    void pullStringsRollsPuppetryWithAFingerPerRank() {
        assertTrue(roll(Rarity.UNCOMMON, "pull_strings").none(), "puppetry starts at Rare");
        Rite rare = roll(Rarity.RARE, "pull_strings"), fabled = roll(Rarity.FABLED, "pull_strings"), mythic = roll(Rarity.MYTHIC, "pull_strings");
        for (Rite r : List.of(rare, fabled, mythic)) {
            assertEquals(PuppetryRite.ID, r.kind());
            assertEquals(Rite.CAST, r.trigger());
        }
        assertEquals(2, PuppetSpec.of(rare).fingers());
        assertEquals(5, PuppetSpec.of(fabled).fingers());
        assertEquals(10, PuppetSpec.of(mythic).fingers());
        assertFalse(PuppetSpec.of(fabled).boss());
        assertTrue(PuppetSpec.of(mythic).boss(), "Mythic builds boss puppets");
        assertTrue(PuppetSpec.of(rare).power() < PuppetSpec.of(mythic).power());
    }

    @Test
    void companionsOnlyMatterOnAPuppeteer() {
        Rite nimble = roll(Rarity.RARE, "pull_strings", "nimble_fingers");
        assertEquals(3, PuppetSpec.of(nimble).fingers());
        assertTrue(PuppetSpec.of(roll(Rarity.RARE, "pull_strings", "hidden_blade")).hiddenBlade());
        // The string payload binds puppetry to a relic that casts something else: its hits steer the troupe.
        Rite hit = roll(Rarity.RARE, "bolt", "string");
        assertEquals(PuppetryRite.ID, hit.kind());
        assertEquals(Rite.HIT, hit.trigger());
        // The motif and modifier ask for the puppetry tag, which only the delivery and the payload give.
        var pool = com.jams.relicforge.core.axis.DefaultAxisPool.create();
        assertEquals(Set.of("puppetry"), pool.get(com.jams.relicforge.core.axis.AxisType.MOTIF, "hidden_blade").orElseThrow().requiresAny());
        assertEquals(Set.of("puppetry"), pool.get(com.jams.relicforge.core.axis.AxisType.MODIFIER, "nimble_fingers").orElseThrow().requiresAny());
    }

    @Test
    void everyCastActionIsReachable() {
        var none = CastBindings.assign(PuppetryRite.actions(false, true));
        assertEquals(PuppetryRite.UNFURL, none.idFor(CastBindings.Input.CAST));
        var out = CastBindings.assign(PuppetryRite.actions(true, true));
        assertEquals(PuppetryRite.STRIKE, out.idFor(CastBindings.Input.CAST));
        assertEquals(PuppetryRite.RECALL, out.idFor(CastBindings.Input.SNEAK_CAST));
        assertTrue(PuppetryRite.actions(false, false).isEmpty(), "nothing to drop: the press stays free");
    }

    @Test
    void buildingSpendsFramesAndKeepsThePuppet() {
        PuppetSpec spec = spec(2, 3, false);
        Troupe t = bench(4).withDraft(ThrallRecipe.NONE.withBase(1).withGraft(Grafting.HEAD, 3)).withDraftRig(Rigs.SHIELD);
        Troupe built = t.build(spec, "{}");
        assertEquals(1, built.puppets().size());
        assertEquals(2, built.frames().size(), "the body and its donor are spent");
        Puppet p = built.puppets().get(0);
        assertEquals(Rigs.SHIELD, p.rig());
        assertEquals(21, p.frame().health(), 1e-9);
        assertTrue(built.draft().none());
        // Fingers full: nothing more is built.
        Troupe full = built.build(spec, "{}").build(spec, "{}");
        assertEquals(2, full.puppets().size());
        assertEquals("no_fingers", full.refusal(spec));
        // A rig the rank can't fit is refused.
        assertEquals("rig", bench(2).withDraftRig(Rigs.GRAPNEL).refusal(spec(2, 3, false)));
    }

    @Test
    void framesAreKeptOnceAndTheOldestLeave() {
        Troupe t = Troupe.EMPTY.withFrame(frame(0, false), 2).withFrame(frame(0, false), 2);
        assertEquals(1, t.frames().size(), "the same creature twice is one frame");
        t = t.withFrame(frame(1, false), 2).withDraft(ThrallRecipe.NONE.withBase(1)).withFrame(frame(2, false), 2);
        assertEquals(2, t.frames().size());
        assertEquals(101, t.frames().get(0).remains().seed());
        assertEquals(0, t.draft().base(), "the draft follows its frame down");
    }

    @Test
    void onlyAMythicTroupeBuildsABossAndOnlyOne() {
        Troupe t = Troupe.EMPTY.withFrame(frame(0, true), 6).withFrame(frame(1, true), 6).withDraft(ThrallRecipe.NONE.withBase(0));
        assertEquals("boss", t.refusal(spec(10, 3, false)));
        PuppetSpec mythic = spec(10, 4, true);
        Troupe one = t.build(mythic, "{}");
        assertEquals(1, one.puppets().size());
        assertEquals("one_boss", one.refusal(mythic));
    }

    @Test
    void puppetsBreakMendAndScrap() {
        Troupe t = bench(3).build(spec(3, 2, false), "{}");
        long id = t.puppets().get(0).id();
        Troupe broken = t.withCondition(id, 0);
        assertTrue(broken.puppet(id).broken());
        assertFalse(broken.playable(0, spec(3, 2, false)));
        assertEquals(Puppet.MEND_STRING, broken.puppet(id).mendCost());
        assertEquals(3, t.withCondition(id, 0.75).puppet(id).mendCost());
        assertEquals(0, t.puppet(id).mendCost());
        Troupe scrapped = broken.scrap(0, 6);
        assertTrue(scrapped.puppets().isEmpty());
        assertEquals(3, scrapped.frames().size(), "its frame goes back on the bench");
    }

    @Test
    void troupeSurvivesJson() {
        Troupe t = bench(3).withDraftRig(Rigs.LAUNCHER).build(spec(3, 2, false), "{\"x\":1}");
        t = t.withPuppet(0, t.puppets().get(0).withName("Pinocchio").withCondition(0.4)).withDraft(ThrallRecipe.NONE.withBase(1));
        assertEquals(t, Troupe.fromJson(t.toJson()));
        assertEquals(Troupe.EMPTY, Troupe.fromJson("not json"));
    }

    // --- the panel ------------------------------------------------------------------------------------------

    private static List<PanelAction> offered(Page page) {
        List<PanelAction> out = new ArrayList<>();
        for (Widget w : page.body().flatten()) {
            if (w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind()) || !w.enabled() || w.bool("view", false)) continue;
            switch (w.kind()) {
                case Widgets.BUTTON -> out.add(new PanelAction(page.id(), w.id(), ""));
                case Widgets.CHOICE, Widgets.STRIP -> {
                    for (Map<String, Object> o : w.options()) out.add(new PanelAction(page.id(), w.id(), String.valueOf(o.get("value"))));
                }
                case Widgets.INPUT -> out.add(new PanelAction(page.id(), w.id(), "Judy"));
                default -> {}
            }
        }
        return out;
    }

    @Test
    void everyOfferedActionKeepsTheRules() {
        PuppetSpec spec = spec(2, 3, false);
        Troupe t = bench(4).build(spec, "{}");
        for (String tab : List.of(TroupePanel.TROUPE, TroupePanel.BENCH)) {
            Map<String, String> view = new HashMap<>(Map.of(TroupePanel.TAB, tab));
            Page page = TroupePanel.page(t, spec, Set.of(), "{}", List.of(), 20, view);
            Panel panel = new Panel("relic:1", Txt.lit("Test"), 0xFFFFFF, List.of(page));
            List<PanelAction> actions = offered(page);
            assertFalse(actions.isEmpty());
            for (PanelAction a : actions) {
                assertNull(a.check(panel), a.toString());
                TroupePanel.Outcome o = TroupePanel.apply(t, spec, "{}", a, view);
                Troupe next = o.troupe();
                assertTrue(next.puppets().size() <= spec.fingers());
                assertTrue(next.draft().grafts().size() <= spec.parts());
                for (Puppet p : next.puppets()) assertTrue(Rigs.allowed(p.rig(), spec.rank()), p.rig());
                if (a.widget().equals(TroupePanel.BUILD)) assertEquals(t.puppets().size() + 1, next.puppets().size());
                if (a.widget().equals(TroupePanel.SCRAP)) assertEquals(Set.of(t.puppets().get(0).id()), o.stow());
                if (a.widget().equals(TroupePanel.MEND)) assertEquals(t.puppets().get(0).id(), o.mend());
                if (a.widget().equals(TroupePanel.NAME)) assertEquals("Judy", next.puppets().get(0).name());
            }
        }
        // A rig the rank can't fit never gets through.
        Page page = TroupePanel.page(t, spec, Set.of(), "{}", List.of(), 0, new HashMap<>());
        Panel panel = new Panel("relic:1", Txt.lit("Test"), 0xFFFFFF, List.of(page));
        assertNotNull(new PanelAction(TroupePanel.PAGE, TroupePanel.RIG, Rigs.GRAPNEL).check(panel));
        assertNotNull(new PanelAction(TroupePanel.PAGE, TroupePanel.MEND, "").check(panel), "a whole puppet needs no mending");
    }

    @Test
    void everyPanelTextIsTranslated() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> keys = new TreeSet<>();
        PuppetSpec spec = spec(2, 4, true);
        Troupe built = bench(4).withDraftRig(Rigs.POISON_TANK).build(spec, "{}");
        Troupe broken = built.withCondition(built.puppets().get(0).id(), 0);
        List<Page> pages = new ArrayList<>();
        for (String tab : List.of(TroupePanel.TROUPE, TroupePanel.BENCH)) {
            Map<String, String> view = Map.of(TroupePanel.TAB, tab);
            pages.add(TroupePanel.page(Troupe.EMPTY, spec, Set.of(), null, List.of(), 0, view));
            pages.add(TroupePanel.page(built, spec, Set.of(built.puppets().get(0).id()), "{}", List.of("x"), 3, view));
            pages.add(TroupePanel.page(broken.build(spec, "{}").build(spec, "{}"), spec, Set.of(), "{}", List.of(), 3, view));
            pages.add(TroupePanel.page(broken, spec(2, 2, false), Set.of(), null, List.of(), 3, view));
        }
        for (Page p : pages) collect(p.toMap(), keys);
        for (String rig : Rigs.ALL) {
            keys.add("panel.relicforge.troupe.rig." + rig);
            keys.add("panel.relicforge.troupe.rig." + rig + ".desc");
        }
        for (String why : List.of("no_frames", "no_fingers", "one_boss", "boss", "rig")) keys.add("panel.relicforge.troupe.why." + why);
        for (String m : List.of("frame", "empty", "broken", "snapped")) keys.add("message.relicforge.troupe." + m);
        keys.add("entity.relicforge.puppet.named");
        keys.removeIf(k -> k.startsWith("entity.minecraft."));
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
    }

    private static void collect(Object o, Set<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) collect(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) collect(v, out);
        }
    }
}
