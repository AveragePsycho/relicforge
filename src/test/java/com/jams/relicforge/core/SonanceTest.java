package com.jams.relicforge.core;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.SonanceRite;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.sonance.Notes;
import com.jams.relicforge.core.sonance.Tuning;
import com.jams.relicforge.core.sonance.TuningLibrary;
import com.jams.relicforge.core.sonance.TuningPanel;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Sonance cornerstone: the rite, its notes and harmony, the tuning library and its panel page. */
class SonanceTest {
    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static String lang() throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    @Test
    void sonarAlwaysPerformsSonanceWithItsTiers() {
        int[] chords = {1, 2, 3};
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, "sonar", List.of("burst_damage"), List.of(), List.of(), List.of("sound")).signature().rite();
                assertEquals(SonanceRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                int t = r.ordinal() - Rarity.RARE.ordinal();
                assertEquals(chords[t], rite.integer("chord", 0));
                assertEquals(r == Rarity.MYTHIC ? 1 : 0, rite.integer("world", -1), "only Mythic sounds the world's note");
                assertTrue(rite.integer("library", 0) >= 6);
                assertEquals(SonanceRite.NEED, rite.integer("need", 0));
            }
        }
        assertEquals(Set.of(SonanceRite.ID), Rites.castKinds("sonar"));
        assertTrue(com.jams.relicforge.core.axis.DefaultAxisPool.create().require(com.jams.relicforge.core.axis.AxisType.DELIVERY, "sonar")
                .minRarity().atLeast(Rarity.RARE));
    }

    @Test
    void resonateBindsARingOnHitToAnyRelic() {
        for (long seed = 0; seed < 200; seed++) {
            Rite rite = relic(seed, Rarity.RARE, "bolt", List.of("resonate"), List.of(), List.of(), List.of("fire")).signature().rite();
            assertEquals(SonanceRite.ID, rite.kind());
            assertEquals(Rite.HIT, rite.trigger());
            assertTrue(rite.num("chance", 0) > 0 && rite.num("cooldown", 0) > 0);
        }
    }

    @Test
    void soundLeansTowardSonanceButFireNever() {
        int sound = 0, fire = 0, n = 2000;
        for (long seed = 0; seed < n; seed++) {
            if (relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("sound")).signature().rite().kind()
                    .equals(SonanceRite.ID)) sound++;
            if (relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("fire")).signature().rite().kind()
                    .equals(SonanceRite.ID)) fire++;
        }
        // Sound reads as psychic too, so the hourglass and dominion share its pull.
        assertTrue(sound > n * 0.04 && sound < n * 0.3, "sound " + sound);
        int other = 0;
        for (long seed = 0; seed < n; seed++) {
            if (!relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("sound")).signature().rite().none()) other++;
        }
        assertTrue(sound * 4 > other, "sonance is a good share of what a sound relic leans to: " + sound + " of " + other);
        assertEquals(0, fire);
    }

    @Test
    void perfectPitchAndStandingAloneTuneTheNumbers() {
        for (long seed = 0; seed < 200; seed++) {
            Rite plain = relic(seed, Rarity.FABLED, "sonar", List.of("burst_damage"), List.of(), List.of(), List.of("sound")).signature().rite();
            Rite pitch = relic(seed, Rarity.FABLED, "sonar", List.of("burst_damage"), List.of(), List.of("perfect_pitch"), List.of("sound"))
                    .signature().rite();
            assertEquals(1, pitch.integer("need", 0));
            assertTrue(pitch.integer("library", 0) >= plain.integer("library", 0) + 4 - 2, "four more tunings (alone may add two to either)");
            Rite echo = relic(seed, Rarity.FABLED, "sonar", List.of("burst_damage"), List.of("echo"), List.of(), List.of("sound")).signature().rite();
            assertEquals(1, echo.integer("echo", 0));
        }
        // Alone is stronger: compare a lone rite with a stacked one of the same tier.
        int alone = 0;
        for (long seed = 0; seed < 400; seed++) {
            var s = relic(seed, Rarity.FABLED, "sonar", List.of("burst_damage"), List.of(), List.of(), List.of("sound")).signature();
            if (s.rite().integer("library", 0) == 12) {
                alone++;
                assertEquals(8, s.rite().integer("radius", 0));
            } else {
                assertEquals(10, s.rite().integer("library", 0));
                assertEquals(7, s.rite().integer("radius", 0));
            }
        }
        assertTrue(alone > 40, "some stand alone: " + alone);
    }

    @Test
    void notesAreFixedPerKindAndChordsGradeTheirHarmony() {
        assertEquals(Notes.of("minecraft:zombie"), Notes.of("minecraft:zombie"));
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (String id : List.of("minecraft:zombie", "minecraft:skeleton", "minecraft:creeper", "minecraft:glass", "minecraft:stone",
                "minecraft:spider", "minecraft:iron_ore", "minecraft:cow", "minecraft:pig", "minecraft:sheep")) {
            int n = Notes.of(id);
            assertTrue(n >= 0 && n < Notes.COUNT);
            seen.add(n);
        }
        assertTrue(seen.size() >= 5, "kinds spread over the notes");
        assertEquals("F#3", Notes.name(0));
        assertEquals("C4", Notes.name(6));
        assertEquals("C5", Notes.name(18));
        assertEquals(1.0f, Notes.pitch(12), 1e-6);
        // C, E, G: every pair consonant.
        assertEquals(1.0, Notes.harmony(List.of(6, 10, 13)), 1e-9);
        // C, C#: a second.
        assertEquals(0.0, Notes.harmony(List.of(6, 7)), 1e-9);
        assertEquals(0.0, Notes.harmony(List.of(6)));
        assertEquals(1.0, Notes.chordPower(List.of(6)), 1e-9);
        assertEquals(1.5, Notes.chordPower(List.of(6, 10)), 1e-9);
        assertEquals(1.15, Notes.chordPower(List.of(6, 7)), 1e-9);
        assertTrue(Notes.chordPower(List.of(6, 10, 13)) > Notes.chordPower(List.of(6, 7, 8)));
    }

    @Test
    void theLibraryLearnsFillsForgetsAndKeepsItsChord() {
        TuningLibrary lib = TuningLibrary.EMPTY;
        TuningLibrary.Result r = lib.hear(Tuning.CREATURE, "minecraft:zombie", "entity.minecraft.zombie", 3, 2);
        assertEquals(TuningLibrary.Heard.HEARING, r.heard());
        r = r.library().hear(Tuning.CREATURE, "minecraft:zombie", "entity.minecraft.zombie", 3, 2);
        assertEquals(TuningLibrary.Heard.HEARING, r.heard());
        r = r.library().hear(Tuning.CREATURE, "minecraft:zombie", "entity.minecraft.zombie", 3, 2);
        assertEquals(TuningLibrary.Heard.LEARNED, r.heard());
        assertEquals(Notes.of("minecraft:zombie"), r.tuning().note());
        lib = r.library();
        assertTrue(lib.knows(Tuning.CREATURE, "minecraft:zombie"));
        assertTrue(lib.hearing().isEmpty());
        assertEquals(TuningLibrary.Heard.KNOWN, lib.hear(Tuning.CREATURE, "minecraft:zombie", "z", 3, 2).heard());
        lib = lib.hear(Tuning.BLOCK, "minecraft:glass", "block.minecraft.glass", 1, 2).library();
        assertEquals(2, lib.learned().size());
        // Full: the next is held at the edge until a note is forgotten.
        TuningLibrary.Result full = lib.hear(Tuning.CREATURE, "minecraft:spider", "s", 1, 2);
        assertEquals(TuningLibrary.Heard.FULL, full.heard());
        assertEquals(2, full.library().learned().size());
        lib = full.library().toggle(0, 2).toggle(1, 2);
        assertEquals(List.of(0, 1), lib.chord());
        assertEquals(List.of(1, 2), lib.toggle(1, 2).toggle(1, 2).chord().stream().map(i -> i + 1).toList());
        TuningLibrary forgot = lib.forget(0);
        assertEquals(List.of(0), forgot.chord(), "the chord follows the glass down a slot");
        assertEquals("minecraft:glass", forgot.chordTunings().get(0).id());
        TuningLibrary learnt = forgot.hear(Tuning.CREATURE, "minecraft:spider", "s", 1, 2).library();
        assertTrue(learnt.knows(Tuning.CREATURE, "minecraft:spider"), "room again: the held note is learned");
        // A three-note chord on a two-note relic drops its first.
        TuningLibrary three = learnt.withChord(List.of()).toggle(0, 1).toggle(1, 1);
        assertEquals(List.of(1), three.chord());
        assertEquals(List.of(0), learnt.withChord(List.of(0, 1)).within(1).chord());
        // Resonance is capped, and the whole thing survives a round trip.
        TuningLibrary res = learnt.resonate(60).resonate(60);
        assertEquals(TuningLibrary.MAX_RESONANCE, res.resonance());
        assertTrue(res.resonant());
        assertEquals(res, TuningLibrary.fromJson(res.toJson()));
        assertEquals(TuningLibrary.EMPTY, TuningLibrary.fromJson("not json"));
        // A forged chord pointing past the list is dropped.
        assertEquals(List.of(), new TuningLibrary(List.of(), List.of(), List.of(3), 0).chord());
    }

    private static TuningLibrary sample() {
        TuningLibrary lib = TuningLibrary.EMPTY;
        for (String id : List.of("minecraft:zombie", "minecraft:skeleton", "minecraft:creeper")) {
            lib = lib.hear(Tuning.CREATURE, id, "entity." + id.replace(':', '.'), 1, 10).library();
        }
        lib = lib.hear(Tuning.BLOCK, "minecraft:glass", "block.minecraft.glass", 1, 10).library();
        return lib.hear(Tuning.CREATURE, "minecraft:spider", "entity.minecraft.spider", 3, 10).library();
    }

    private static Panel panel(Page page) {
        return new Panel("relic:1", Txt.lit("Test"), 0xFFFFFF, List.of(page));
    }

    @Test
    void thePanelOffersWhatTheTierAllowsAndDoesWhatItSays() {
        TuningLibrary lib = sample();
        Rite rare = Rite.of(SonanceRite.ID, Rite.CAST, "library", 6, "need", 3, "chord", 1, "world", 0);
        Rite fabled = Rite.of(SonanceRite.ID, Rite.CAST, "library", 10, "need", 3, "chord", 2, "world", 0);
        Rite mythic = Rite.of(SonanceRite.ID, Rite.CAST, "library", 16, "need", 3, "chord", 3, "world", 1);
        Rite hit = Rite.of(SonanceRite.ID, Rite.HIT, "library", 6, "need", 3, "chance", 0.15);
        Map<String, String> view = new HashMap<>();
        view.put(TuningPanel.PICK, "1");

        // Rare: one note, struck from the panel.
        Panel p = panel(TuningPanel.page(lib, rare, view));
        assertNull(new PanelAction(TuningPanel.PAGE, TuningPanel.ONLY, "").check(p));
        assertNotNull(new PanelAction(TuningPanel.PAGE, TuningPanel.TOGGLE, "").check(p), "no chords at Rare");
        TuningLibrary struck = TuningPanel.apply(lib, rare, new PanelAction(TuningPanel.PAGE, TuningPanel.ONLY, ""), view);
        assertEquals(List.of(1), struck.chord());
        assertNotNull(new PanelAction(TuningPanel.PAGE, TuningPanel.ONLY, "").check(panel(TuningPanel.page(struck, rare, view))),
                "already struck");
        assertNull(new PanelAction(TuningPanel.PAGE, TuningPanel.PICK, "3").check(p));
        assertNotNull(new PanelAction(TuningPanel.PAGE, TuningPanel.PICK, "9").check(p));

        // Fabled: a chord of two, toggled.
        TuningLibrary chord = TuningPanel.apply(lib, fabled, new PanelAction(TuningPanel.PAGE, TuningPanel.TOGGLE, ""), view);
        view.put(TuningPanel.PICK, "3");
        chord = TuningPanel.apply(chord, fabled, new PanelAction(TuningPanel.PAGE, TuningPanel.TOGGLE, ""), view);
        assertEquals(List.of(1, 3), chord.chord());
        view.put(TuningPanel.PICK, "0");
        chord = TuningPanel.apply(chord, fabled, new PanelAction(TuningPanel.PAGE, TuningPanel.TOGGLE, ""), view);
        assertEquals(List.of(3, 0), chord.chord(), "a third note pushes out the first");
        assertTrue(TuningPanel.page(chord, fabled, view).toMap().toString().contains("panel.relicforge.sonance.harmony"));

        // Forget, clear.
        TuningLibrary forgot = TuningPanel.apply(chord, fabled, new PanelAction(TuningPanel.PAGE, TuningPanel.FORGET, ""), view);
        assertEquals(3, forgot.learned().size());
        assertEquals(List.of(2), forgot.chord());
        assertEquals("0", view.get(TuningPanel.PICK));
        assertTrue(TuningPanel.apply(forgot, fabled, new PanelAction(TuningPanel.PAGE, TuningPanel.CLEAR, ""), view).chord().isEmpty());

        // Mythic shows the world's note; a hit rite has no chord at all.
        assertTrue(TuningPanel.page(lib.resonate(50), mythic, view).toMap().toString().contains("panel.relicforge.sonance.world"));
        Panel h = panel(TuningPanel.page(lib, hit, view));
        assertNotNull(new PanelAction(TuningPanel.PAGE, TuningPanel.ONLY, "").check(h));
        assertNotNull(new PanelAction(TuningPanel.PAGE, TuningPanel.CLEAR, "").check(h));
        assertNull(new PanelAction(TuningPanel.PAGE, TuningPanel.FORGET, "").check(h));
        assertEquals(lib, TuningPanel.apply(lib, hit, new PanelAction(TuningPanel.PAGE, TuningPanel.ONLY, ""), view));
        // An empty library is still a page (it says how to start).
        assertNotNull(TuningPanel.page(TuningLibrary.EMPTY, rare, new HashMap<>()));
    }

    @Test
    void pressesNeverShareAnInputAndStrikeIsAlwaysReachable() {
        for (boolean chord : List.of(false, true)) {
            for (boolean world : List.of(false, true)) {
                for (boolean secondary : List.of(false, true)) {
                    List<CastBindings.Action> acts = new ArrayList<>(SonanceRite.actions(chord, world));
                    if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
                    var b = CastBindings.assign(acts);
                    assertEquals(SonanceRite.PING, b.idFor(Input.CAST), "cast always pings");
                    if (world) assertEquals(SonanceRite.WORLD, b.idFor(Input.SNEAK_CAST));
                    else if (chord) assertEquals(SonanceRite.STRIKE, b.idFor(Input.SNEAK_CAST));
                    else if (secondary) assertEquals(CastBindings.SECONDARY, b.idFor(Input.SNEAK_CAST));
                }
            }
        }
    }

    @Test
    void everyLineAndPanelTextHasWords() throws Exception {
        String lang = lang();
        for (long seed = 0; seed < 120; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                for (RelicGenome g : List.of(
                        relic(seed, r, "sonar", List.of("burst_damage"), List.of(), List.of(), List.of("sound")),
                        relic(seed, r, "sonar", List.of("resonate"), List.of("echo"), List.of("perfect_pitch"), List.of("metal")),
                        relic(seed, r, "bolt", List.of("resonate"), List.of(), List.of(), List.of("earth")))) {
                    for (SignatureText.Line line : SignatureText.explain(g.signature(), 40)) {
                        assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                    }
                }
            }
        }
        Map<String, String> view = new HashMap<>();
        for (Rite rite : List.of(Rite.of(SonanceRite.ID, Rite.CAST, "chord", 3, "world", 1), Rite.of(SonanceRite.ID, Rite.HIT))) {
            for (TuningLibrary lib : List.of(TuningLibrary.EMPTY, sample(), sample().toggle(0, 3).toggle(1, 3).resonate(100))) {
                List<String> keys = new ArrayList<>();
                keys(TuningPanel.page(lib, rite, view).toMap(), keys);
                for (String k : keys) {
                    if (k.startsWith("entity.") || k.startsWith("block.")) continue;
                    assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
                }
            }
        }
        for (String k : List.of("relicforge.delivery.sonar", "relicforge.payload.resonate", "relicforge.motif.echo",
                "relicforge.modifier.perfect_pitch", "tooltip.relicforge.delivery_hint.sonar", "explain.relicforge.delivery.sonar",
                "message.relicforge.sonance.learned", "message.relicforge.sonance.hearing", "message.relicforge.sonance.full",
                "message.relicforge.sonance.world_ready", "message.relicforge.sonance.world")) {
            assertTrue(lang.contains("\"" + k + "\""), k);
        }
    }

    private static void keys(Object o, List<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) keys(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) keys(v, out);
        }
    }
}
