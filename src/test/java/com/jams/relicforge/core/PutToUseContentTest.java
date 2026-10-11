package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.cast.PressRules.Press;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.IllusionRules;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.resource.ResourceRules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Mob control, senses, healing, inputs and resources put to use: new shapes, senses, a ring of decoys, toggled and
 * held healing, kits and aims, two more resources with their spenders, and finisher motifs.
 */
class PutToUseContentTest {
    private final AxisPool pool = DefaultAxisPool.create();

    static final List<String> PAYLOADS = List.of("batform", "creeper_cloak", "endermask", "peacebringer", "soul_sight", "debris_sense",
            "spawner_sense", "hall_of_mirrors", "soothing_aura", "final_stand", "grim_bargain", "blade_flurry", "assassinate",
            "meteor_strike", "sanctum", "mending_hand", "stomp", "eviscerate", "arcane_nova", "berserk", "reapers_toll", "flashpoint", "unload");
    static final List<String> MOTIFS = List.of("overclocked", "patient", "soul_eater", "spellweaving", "unrelenting", "finale", "thunderclap");

    @Test
    void everyNewEntryIsSoundNamedAndHasADemo() throws IOException {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> demos = Set.copyOf(DemoRelics.ids());
        for (String id : PAYLOADS) {
            AxisEntry e = pool.require(AxisType.PAYLOAD, id);
            assertNull(AxisJson.problem(e), id);
            assertTrue(lang.contains("\"relicforge.payload." + id + "\""), "no name for " + id);
            assertTrue(demos.contains(id), "no demo for " + id);
        }
        for (String id : MOTIFS) {
            AxisEntry e = pool.require(AxisType.MOTIF, id);
            assertNull(AxisJson.problem(e), id);
            assertTrue(lang.contains("\"relicforge.motif." + id + "\""), "no name for " + id);
            assertTrue(demos.contains(id), "no demo for " + id);
        }
    }

    @Test
    void theNewEntriesAllRoll() {
        Set<String> wanted = new java.util.HashSet<>(PAYLOADS);
        wanted.addAll(MOTIFS);
        Set<String> rolled = new java.util.HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 40000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                rolled.addAll(g.payloads());
                rolled.addAll(g.motifs());
            }
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).sorted().toList());
    }

    @Test
    void everyResourceHasAtLeastTwoUses() {
        Map<String, Integer> uses = new HashMap<>();
        for (AxisType axis : AxisType.values()) {
            if (axis == AxisType.RESOURCE) continue;
            for (AxisEntry e : pool.entries(axis)) for (String r : ResourceRules.named(e)) uses.merge(r, 1, Integer::sum);
        }
        for (AxisEntry r : pool.entries(AxisType.RESOURCE)) {
            assertTrue(uses.getOrDefault(r.id(), 0) >= 2, r.id() + " is used by " + uses.getOrDefault(r.id(), 0) + " entries");
        }
    }

    @Test
    void finishersAreTheLastStepOrAHold() {
        List<EffectSpec> kit = pool.require(AxisType.PAYLOAD, "blade_flurry").effects();
        List<EffectSpec> hold = pool.require(AxisType.PAYLOAD, "heavy_hand").effects();
        List<EffectSpec> plain = pool.require(AxisType.PAYLOAD, "renewal").effects();
        assertTrue(PressRules.finisher(new Press(PressRules.TAP, 3), kit));
        assertFalse(PressRules.finisher(new Press(PressRules.TAP, 2), kit));
        assertFalse(PressRules.finisher(new Press(PressRules.HOLD, 1), kit), "a hold on a kit's first step isn't its finisher");
        assertTrue(PressRules.finisher(new Press(PressRules.HOLD, 1), hold));
        assertFalse(PressRules.finisher(new Press(PressRules.HOLD, 1), plain), "an overcharged release on a relic without holds isn't one");
        assertFalse(PressRules.finisher(Press.PLAIN, hold), "a plain cast is no finisher");
        assertTrue(pool.require(AxisType.PAYLOAD, "blade_flurry").provides().contains(PressRules.FINISHER_TAG));
        assertTrue(pool.require(AxisType.PAYLOAD, "heavy_hand").provides().contains(PressRules.FINISHER_TAG));
        assertFalse(pool.require(AxisType.PAYLOAD, "feint").provides().contains(PressRules.FINISHER_TAG), "a sneak move isn't a finisher");
    }

    @Test
    void finisherMotifsOnlyRollWhereThereIsAFinisher() {
        RelicGenerator gen = new RelicGenerator(pool);
        int seen = 0;
        for (long seed = 0; seed < 6000; seed++) {
            RelicGenome g = gen.generate(Rarity.FABLED, seed, Set.of());
            if (!g.motifs().contains("finale") && !g.motifs().contains("thunderclap")) continue;
            seen++;
            boolean finisher = false;
            for (String p : g.payloads()) finisher |= pool.require(AxisType.PAYLOAD, p).provides().contains(PressRules.FINISHER_TAG);
            assertTrue(finisher, "finisher motif without a kit or hold on seed " + seed);
        }
        assertTrue(seen > 0, "the finisher motifs never rolled");
    }

    @Test
    void healingAndKitsRollOnlyWhereTheyCanBePressed() {
        AxisEntry aura = pool.require(AxisType.PAYLOAD, "soothing_aura");
        assertEquals(Set.of("toggle"), aura.requiresAny(), "the soothing aura is kept on");
        for (String id : List.of("blade_flurry", "assassinate", "meteor_strike", "sanctum", "mending_hand", "stomp")) {
            Set<String> ex = pool.require(AxisType.PAYLOAD, id).excludes();
            assertTrue(ex.contains("toggle") && ex.contains("channel"), id + " never pulses");
        }
        assertTrue(pool.require(AxisType.PAYLOAD, "peacebringer").excludes().contains("self_only"));
        EffectSpec blood = pool.require(AxisType.PAYLOAD, "grim_bargain").effects().get(0);
        assertEquals("self", blood.target(), "the bargain's price is paid once a cast, hit or miss");
        // A spender that needs more than a relic alone could have gathered before its first cast waits on a hold, its tap
        // building the resource.
        for (String id : List.of("eviscerate", "arcane_nova", "reapers_toll", "flashpoint")) {
            for (EffectSpec e : pool.require(AxisType.PAYLOAD, id).effects()) {
                if (e.type().equals("spend")) assertEquals("hold", e.params().get("input"), id);
            }
        }
    }

    @Test
    void aRingOfDecoysStandsEvenlyAboutWhereItLands() {
        assertArrayEquals(new double[]{0, 0}, IllusionRules.decoyOffset(0, 1, 0.3), 1e-9);
        for (int i = 0; i < 3; i++) {
            double[] o = IllusionRules.decoyOffset(i, 3, 0);
            assertEquals(IllusionRules.DECOY_RING, Math.hypot(o[0], o[1]), 1e-9);
        }
        double[] a = IllusionRules.decoyOffset(0, 3, 0), b = IllusionRules.decoyOffset(1, 3, 0);
        assertEquals(IllusionRules.DECOY_RING * Math.sqrt(3), Math.hypot(a[0] - b[0], a[1] - b[1]), 1e-9);
        assertNotNull(IllusionRules.problem(EffectSpec.of("decoy", "count", 9, "target", "point")));
        assertNull(IllusionRules.problem(EffectSpec.of("decoy", "count", 3, "target", "point")));
        assertEquals(3, IllusionRules.decoyCap(1), "single doubles keep their old cap");
        assertEquals(IllusionRules.MAX_DECOYS, IllusionRules.decoyCap(3));
    }

    @Test
    void bearersPickTheirPresses() {
        assertEquals(PressRules.TAP, BearerRules.input(0.1, false, false));
        assertEquals(PressRules.HOLD, BearerRules.input(0.1, true, false));
        assertEquals(PressRules.TAP, BearerRules.input(0.9, true, false));
        assertEquals(PressRules.SNEAK, BearerRules.input(0.1, true, true));
        assertEquals(PressRules.HOLD, BearerRules.input(0.4, true, true));
        assertEquals(PressRules.TAP, BearerRules.input(0.99, true, true));
    }
}
