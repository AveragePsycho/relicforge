package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.release.ReleaseRules;
import com.jams.relicforge.core.release.SpiritBond;
import com.jams.relicforge.core.release.SpiritPanel;
import com.jams.relicforge.core.rite.ReleaseRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.PanelAction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Release cornerstone (2026-10-19): a sealed blade, stages learned by duelling its spirit, techniques, presses, page. */
class ReleaseTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome blade(long seed, Rarity r, List<String> modifiers, String element) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, ReleaseRite.DELIVERY, "", List.of("burst_damage"), List.of(), modifiers,
                List.of(element), List.of(), List.of(), "Test", List.of("active"), "", "");
    }

    private static String lang() throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    @Test
    void theBladeAlwaysPerformsItsRiteAndStagesFollowRarity() {
        assertEquals(Set.of(ReleaseRite.ID), Rites.castKinds(ReleaseRite.DELIVERY));
        assertEquals(Rarity.RARE, pool.require(AxisType.DELIVERY, ReleaseRite.DELIVERY).minRarity());
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = blade(seed, r, List.of(), "water").signature().rite();
                assertEquals(ReleaseRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                int want = r == Rarity.RARE ? ReleaseRules.RELEASE : r == Rarity.FABLED ? ReleaseRules.FULL : ReleaseRules.UNION;
                assertEquals(want, ReleaseRite.stages(rite), r + " stages");
                assertFalse(rite.str("name", "").isBlank(), "the spirit has a name");
                assertFalse(rite.str("call", "").isBlank(), "and a release call");
                assertTrue(ReleaseRules.RELEASE_ARTS.contains(ReleaseRite.firstArt(rite, ReleaseRules.RELEASE)));
                assertTrue(ReleaseRules.FULL_ARTS.contains(ReleaseRite.firstArt(rite, ReleaseRules.FULL)));
                assertNotEquals(ReleaseRite.form(rite, 0), ReleaseRite.form(rite, 1), "it changes shape when it wakes");
                assertTrue(ReleaseRite.ticks(rite, 1) >= 20 * 30 && ReleaseRite.ticks(rite, 2) >= 20 * 20);
                assertTrue(ReleaseRite.damage(rite, 2) > ReleaseRite.damage(rite, 1));
            }
        }
        // The same relic always holds the same spirit.
        Rite a = blade(7, Rarity.MYTHIC, List.of(), "fire").signature().rite(), b = blade(7, Rarity.MYTHIC, List.of(), "fire").signature().rite();
        assertEquals(a.str("name", ""), b.str("name", ""));
    }

    @Test
    void everyTechniqueIsAMartialArt() {
        for (int s = ReleaseRules.RELEASE; s <= ReleaseRules.UNION; s++) {
            for (String id : ReleaseRules.arts(s)) assertNotNull(MartialArt.byId(id), id);
        }
    }

    @Test
    void modifiersBendTheRelease() {
        for (long seed = 0; seed < 100; seed++) {
            Rite plain = blade(seed, Rarity.FABLED, List.of(), "ice").signature().rite();
            Rite quick = blade(seed, Rarity.FABLED, List.of("quick_release"), "ice").signature().rite();
            Rite sustained = blade(seed, Rarity.FABLED, List.of("sustained_release"), "ice").signature().rite();
            if (plain.flag("alone") != sustained.flag("alone")) continue;
            assertTrue(quick.flag("quick"));
            assertTrue(ReleaseRite.ticks(sustained, 1) > ReleaseRite.ticks(plain, 1));
            assertTrue(ReleaseRite.exhaustion(sustained) < ReleaseRite.exhaustion(plain));
        }
        assertTrue(ReleaseRules.restTicks(1, true) < ReleaseRules.restTicks(1, false));
    }

    @Test
    void everyPressStateReachesWhatItLists() {
        for (int active = 0; active <= ReleaseRules.UNION; active++)
            for (boolean drawn : List.of(false, true))
                for (int learned = 0; learned <= ReleaseRules.UNION; learned++)
                    for (boolean rested : List.of(false, true))
                        for (boolean quick : List.of(false, true))
                            for (boolean secondary : List.of(false, true))
                                for (boolean relicSecondary : List.of(false, true)) {
                                    if (active > learned) continue;
                                    var p = new ReleaseRite.Press(active, drawn, learned, rested, quick, secondary);
                                    var acts = new ArrayList<>(ReleaseRite.actions(p));
                                    if (relicSecondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
                                    var b = CastBindings.assign(acts);
                                    String state = p + " relic secondary " + relicSecondary;
                                    assertNotNull(b.idFor(Input.CAST), "cast always does something at " + state);
                                    if (active > 0) {
                                        // Released, cast is always the stage's technique, and you can always climb if you know how.
                                        assertTrue(b.idFor(Input.CAST).startsWith("release_tech"), state);
                                        if (active == ReleaseRules.RELEASE && learned >= ReleaseRules.FULL) assertEquals(ReleaseRite.FULL, b.idFor(Input.SNEAK_CAST), state);
                                        if (active == ReleaseRules.FULL && learned >= ReleaseRules.UNION) assertEquals(ReleaseRite.UNION, b.idFor(Input.SNEAK_CAST), state);
                                    } else {
                                        boolean ready = learned > 0 && rested && (drawn || quick);
                                        assertEquals(ready ? ReleaseRite.RELEASE : ReleaseRite.DRAW, b.idFor(Input.CAST), state);
                                        if (ready && learned >= ReleaseRules.FULL) assertEquals(ReleaseRite.FULL, b.idFor(Input.SNEAK_CAST), state);
                                        // A quick blade with both stages releases straight from the sheath, so it needn't draw.
                                        if (!drawn && !(ready && learned >= ReleaseRules.FULL)) assertTrue(b.reachable(ReleaseRite.DRAW), state);
                                    }
                                }
        // The Release's second technique is never lost: once sneak-cast climbs out of the Release, it moves up.
        var climbing = CastBindings.assign(ReleaseRite.actions(new ReleaseRite.Press(ReleaseRules.FULL, true, ReleaseRules.FULL, true, false, true)));
        assertEquals(ReleaseRite.TECH_SECOND, climbing.idFor(Input.SNEAK_CAST));
    }

    @Test
    void duelsTeachStagesAndSparsTeachTechniques() {
        Rite rite = blade(3, Rarity.MYTHIC, List.of(), "fire").signature().rite();
        boolean alone = rite.flag("alone");
        SpiritBond b = SpiritBond.NEW;
        assertFalse(b.named());
        assertEquals(ReleaseRules.RELEASE, SpiritPanel.nextStage(b, rite));
        b = b.won(ReleaseRules.RELEASE, ReleaseRite.firstArt(rite, 1), 3, alone);
        assertTrue(b.named());
        assertEquals(1, b.learned());
        assertEquals(List.of(ReleaseRite.firstArt(rite, 1)), b.release());
        // Sparring fills the Release's slots with techniques it hasn't taught yet, then stops.
        Set<String> seen = new HashSet<>(b.release());
        while (b.sparStage(alone) == ReleaseRules.RELEASE) {
            b = b.won(ReleaseRules.RELEASE, "", 3, alone);
            assertTrue(seen.addAll(b.release()) || b.release().size() == seen.size());
        }
        assertEquals(ReleaseRules.slots(ReleaseRules.RELEASE, alone), b.release().size());
        assertEquals(seen.size(), b.release().size(), "no technique twice");
        b = b.won(ReleaseRules.FULL, ReleaseRite.firstArt(rite, 2), 3, alone).won(ReleaseRules.UNION, ReleaseRite.firstArt(rite, 3), 3, alone);
        assertEquals(ReleaseRules.UNION, b.learned());
        assertEquals(0, SpiritPanel.nextStage(b, rite));
        assertEquals(List.of("thousand_cuts"), b.union());
        // Losing rests it, and the bond survives a save.
        b = b.lost(500).withPrimary(b.release().get(1)).withSecondary(b.release().get(0));
        assertTrue(b.resting(499) && !b.resting(500));
        assertEquals(b, SpiritBond.fromJson(b.toJson()));
        assertEquals(SpiritBond.NEW, SpiritBond.fromJson("{not json"));
    }

    @Test
    void theSpiritPageRefusesUntilItsTimeAndHandsBackDuels() {
        Rite rite = blade(5, Rarity.FABLED, List.of(), "earth").signature().rite();
        SpiritBond b = SpiritBond.NEW;
        var ready = new SpiritPanel.Info(1, 0, 0, true);
        assertEquals("", SpiritPanel.challengeRefusal(b, rite, ready));
        assertEquals("unlearned", SpiritPanel.sparRefusal(b, rite, ready));
        assertEquals("here", SpiritPanel.challengeRefusal(b, rite, new SpiritPanel.Info(1, 0, 0, false)));
        assertEquals("released", SpiritPanel.challengeRefusal(b, rite, new SpiritPanel.Info(1, 0, 1, true)));
        assertEquals(SpiritPanel.DO_CHALLENGE + 1, SpiritPanel.apply(b, rite, new PanelAction(SpiritPanel.PAGE, SpiritPanel.CHALLENGE, ""), ready).command());
        b = b.won(1, ReleaseRite.firstArt(rite, 1), 5, false);
        assertEquals("level", SpiritPanel.challengeRefusal(b, rite, ready), "the Full Release waits on level 6");
        var six = new SpiritPanel.Info(ReleaseRules.STAGE_LEVEL[2], 0, 0, true);
        assertEquals(SpiritPanel.DO_CHALLENGE + 2, SpiritPanel.apply(b, rite, new PanelAction(SpiritPanel.PAGE, SpiritPanel.CHALLENGE, ""), six).command());
        assertEquals(SpiritPanel.DO_SPAR + 1, SpiritPanel.apply(b, rite, new PanelAction(SpiritPanel.PAGE, SpiritPanel.SPAR, ""), six).command());
        assertEquals("resting", SpiritPanel.challengeRefusal(b.lost(100), rite, six));
        b = b.won(2, ReleaseRite.firstArt(rite, 2), 5, false);
        assertEquals("mastered", SpiritPanel.challengeRefusal(b, rite, six), "Fabled has no Union");
        // Seal only does something while released; a technique the spirit never taught can't be picked.
        assertEquals("", SpiritPanel.apply(b, rite, new PanelAction(SpiritPanel.PAGE, SpiritPanel.SEAL, ""), six).command());
        assertEquals(SpiritPanel.DO_SEAL, SpiritPanel.apply(b, rite, new PanelAction(SpiritPanel.PAGE, SpiritPanel.SEAL, ""), new SpiritPanel.Info(6, 0, 1, true)).command());
        assertEquals(b, SpiritPanel.apply(b, rite, new PanelAction(SpiritPanel.PAGE, SpiritPanel.PRIMARY, "not_an_art"), six).bond());
        assertNotNull(SpiritPanel.page(b, rite, six));
    }

    @Test
    void everyLineAndPageKeyHasText() throws Exception {
        String lang = lang();
        for (long seed = 0; seed < 60; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                for (List<String> mods : List.of(List.<String>of(), List.of("quick_release"), List.of("sustained_release"))) {
                    for (SignatureText.Line line : SignatureText.explain(blade(seed, r, mods, "lightning").signature(), 40)) {
                        assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                    }
                }
            }
        }
        for (String s : ReleaseRules.STAGES) assertTrue(lang.contains("\"release.relicforge.stage." + s + "\""), s);
        for (String why : List.of("mastered", "level", "released", "resting", "here", "unlearned", "full")) {
            assertTrue(lang.contains("\"panel.relicforge.spirit.why." + why + "\""), why);
        }
    }

    @Test
    void theSupportingEntriesOnlyMatterBesideTheBlade() {
        for (String m : List.of("quick_release", "sustained_release")) {
            assertTrue(pool.require(AxisType.MODIFIER, m).requiresAny().contains("release"), m);
        }
        assertTrue(pool.require(AxisType.MOTIF, "kindred_edge").excludes().contains("release"), "it rides the rest of the kit");
        assertTrue(pool.require(AxisType.PAYLOAD, "spirit_cut").excludes().contains("release"));
    }
}
