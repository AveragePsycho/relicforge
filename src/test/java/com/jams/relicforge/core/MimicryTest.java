package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.mimicry.Library;
import com.jams.relicforge.core.mimicry.LibraryPanel;
import com.jams.relicforge.core.mimicry.MimicryRules;
import com.jams.relicforge.core.mimicry.MimicrySpec;
import com.jams.relicforge.core.mimicry.MoveBook;
import com.jams.relicforge.core.mimicry.Technique;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.MimicryRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf443: Mimicry, the copy-library cornerstone. */
class MimicryTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static final MimicrySpec RARE = new MimicrySpec(3, 2, 3, 24, 0.9, false, false);
    private static final MimicrySpec MYTHIC = new MimicrySpec(4, 3, 3, 32, 1.0, true, true);

    private static Technique mob(String id) {
        return new Technique(id, "entity.minecraft.zombie", false, "arrow", Technique.MOB, "bolt", "", List.of("burst_damage"),
                List.of("force"), 0, List.of());
    }

    private static Technique boss(String id) {
        return new Technique(id, "entity.minecraft.wither", false, "wither_skull", Technique.BOSS, "death_orb", "",
                List.of("damage_over_time"), List.of("necrotic"), 0, List.of());
    }

    @Test
    void theRiteIsRegisteredAndOnlyFromRare() {
        assertTrue(Rites.get(MimicryRite.ID).isPresent());
        assertEquals(Rarity.RARE, new MimicryRite().minRarity());
        RelicGenerator gen = new RelicGenerator(pool);
        for (Rarity r : List.of(Rarity.COMMON, Rarity.UNCOMMON)) {
            for (long seed = 0; seed < 1500; seed++) {
                RelicGenome g = gen.generate(r, Seeds.mix(seed), Set.of());
                assertNotEquals(MimicryRite.ID, g.signature().rite().kind(), r + " " + seed);
                assertNotEquals("mimic", g.delivery());
            }
        }
    }

    @Test
    void theMimicDeliveryAlwaysMimicsAndReadRelicsAnswerOnAHit() {
        RelicGenerator gen = new RelicGenerator(pool);
        int mimics = 0, readers = 0;
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 4000; seed++) {
                RelicGenome g = gen.generate(r, Seeds.mix(seed), Set.of());
                Rite rite = g.signature().rite();
                if (g.delivery().equals("mimic")) {
                    mimics++;
                    assertEquals(MimicryRite.ID, rite.kind(), "seed " + seed);
                    assertEquals(Rite.CAST, rite.trigger());
                    MimicrySpec s = MimicrySpec.of(rite);
                    assertEquals(r.atLeast(Rarity.FABLED), s.bosses());
                    assertEquals(r == Rarity.MYTHIC, s.fuse());
                    assertTrue(s.readied() >= (r == Rarity.MYTHIC ? 5 : 3));
                } else if (rite.kind().equals(MimicryRite.ID)) {
                    readers++;
                    assertEquals(Rite.HIT, rite.trigger());
                    assertTrue(rite.num("chance", 0) > 0 && rite.cooldownSeconds() > 0);
                }
                if (g.modifiers().contains("perfect_copy")) {
                    assertTrue(g.delivery().equals("mimic") || g.payloads().contains("read") || g.motifs().contains("counterfeit"),
                            "perfect_copy without anything mimicking: " + g);
                }
            }
        }
        assertTrue(mimics > 0, "no mimic relics rolled");
        assertTrue(readers > 0, "no read/counterfeit relics took the rite");
    }

    @Test
    void standingAloneKeepsMoreAndLearnsFaster() {
        MimicryRite kind = new MimicryRite();
        var ctx = Rites.context(5, Rarity.FABLED, List.of("active"), List.of("psychic"), com.jams.relicforge.core.signature.Signature.Side.BLESSING,
                "mimic", List.of("mimic", "burst_damage"));
        MimicrySpec with = MimicrySpec.of(kind.compose(ctx, new com.jams.relicforge.core.random.SeededRandom(1), 1));
        MimicrySpec alone = MimicrySpec.of(kind.compose(ctx.alone(), new com.jams.relicforge.core.random.SeededRandom(1), 1));
        assertTrue(alone.library() > with.library());
        assertTrue(alone.readied() > with.readied());
        assertTrue(alone.sightings() < with.sightings());
        assertTrue(alone.power() > with.power());
    }

    @Test
    void theLibraryReadiesEvictsTheOldestAndKeepsTrophies() {
        Library lib = Library.EMPTY;
        lib = lib.learn(mob("a"), RARE).learn(mob("b"), RARE).learn(mob("c"), RARE);
        assertEquals(List.of("a", "b"), lib.readiedIds(), "new copies are readied while there's room");
        assertEquals(3, lib.counted());
        lib = lib.learn(mob("d"), RARE);
        assertFalse(lib.has("c"), "the oldest unreadied copy makes room");
        assertTrue(lib.has("a") && lib.has("b") && lib.has("d"));
        for (int i = 0; i < MimicryRules.TROPHIES + 2; i++) lib = lib.learn(boss("boss" + i), RARE);
        assertEquals(MimicryRules.TROPHIES, lib.trophies());
        assertEquals(3, lib.counted(), "trophies don't count against the library");
        // Seen again: mastery grows, nothing is added.
        Library again = lib.learn(mob("a"), RARE);
        assertEquals(1, again.get("a").mastery());
        assertEquals(lib.techniques().size(), again.techniques().size());
        // Mastery is capped.
        for (int i = 0; i < 40; i++) again = again.practised("a");
        assertEquals(MimicryRules.MASTERY_MAX, again.get("a").mastery());
    }

    @Test
    void castsStepThroughTheReadiedCopies() {
        Library lib = Library.EMPTY.learn(mob("a"), MYTHIC).learn(mob("b"), MYTHIC).learn(mob("c"), MYTHIC);
        assertEquals("a", lib.current().id());
        assertEquals("b", lib.advance().current().id());
        assertEquals("a", lib.advance().advance().advance().current().id());
        assertEquals("c", lib.withNext(2).current().id());
        Library none = lib.withReady("a", false, MYTHIC).withReady("b", false, MYTHIC).withReady("c", false, MYTHIC);
        assertNull(none.current());
        // Readying past the spec's count is refused.
        Library full = Library.EMPTY.learn(mob("a"), RARE).learn(mob("b"), RARE).learn(mob("c"), RARE);
        assertFalse(full.withReady("c", true, RARE).isReadied("c"));
    }

    @Test
    void theLibraryRoundTripsThroughJson() {
        Library lib = Library.EMPTY.learn(mob("a"), MYTHIC).learn(boss("w"), MYTHIC).practised("a").practised("a").advance();
        Technique f = MimicryRules.fuse(lib.get("a").withMastery(9), lib.get("w").withMastery(9));
        lib = lib.withFused(f, MYTHIC);
        assertEquals(lib, Library.fromJson(lib.toJson()));
        assertEquals(Library.EMPTY, Library.fromJson("not json"));
    }

    @Test
    void onlyMasteredPlainCopiesFuseAndOnlyAtMythic() {
        Technique a = mob("a"), b = boss("w");
        assertFalse(MimicryRules.fusable(a, b), "unmastered");
        a = a.withMastery(MimicryRules.FUSE_MASTERY);
        b = b.withMastery(MimicryRules.FUSE_MASTERY);
        assertTrue(MimicryRules.fusable(a, b));
        assertFalse(MimicryRules.fusable(a, a));
        Technique f = MimicryRules.fuse(a, b);
        assertTrue(f.fused());
        assertEquals("bolt", f.delivery());
        assertTrue(f.payloads().containsAll(List.of("burst_damage", "damage_over_time")));
        assertEquals(List.of("force", "necrotic"), f.elements());
        assertFalse(MimicryRules.fusable(f.withMastery(12), a), "fused copies don't fuse again");
        assertEquals(Library.EMPTY, Library.EMPTY.withFused(f, RARE), "only a Mythic library fuses");
        Library lib = Library.EMPTY;
        for (int i = 0; i < MimicryRules.FUSED_MAX + 2; i++) {
            lib = lib.withFused(MimicryRules.fuse(mob("x" + i).withMastery(9), mob("y" + i).withMastery(9)),
                    new MimicrySpec(20, 5, 3, 32, 1, true, true));
        }
        assertEquals(MimicryRules.FUSED_MAX, lib.fusedCount());
    }

    @Test
    void powerGrowsWithMasteryAndPerfectCopiesStartFull() {
        Technique t = mob("a");
        double raw = MimicryRules.power(RARE, t, false, false);
        double mastered = MimicryRules.power(RARE, t.withMastery(MimicryRules.MASTERY_MAX), false, false);
        assertTrue(raw < mastered);
        assertEquals(mastered, MimicryRules.power(RARE, t, true, false), 1e-9);
        assertTrue(MimicryRules.power(RARE, t, false, true) > raw, "counterfeit hits harder");
        assertTrue(MimicryRules.power(RARE, boss("w"), false, false) > raw, "trophies hit harder");
        assertEquals(List.of("psychic", "force"), MimicryRules.elements(t, List.of("psychic"), true));
        assertEquals(List.of("force"), MimicryRules.elements(t, List.of("psychic"), false));
        assertEquals(3, MimicryRules.sightingsNeeded(RARE, Technique.MOB, false));
        assertEquals(4, MimicryRules.sightingsNeeded(RARE, Technique.BOSS, false));
        assertEquals(2, MimicryRules.sightingsNeeded(RARE, Technique.MOB, true));
        assertFalse(MimicryRules.canCopy(RARE, Technique.BOSS));
        assertFalse(MimicryRules.canCopy(RARE, Technique.PLAYER));
        assertTrue(MimicryRules.canCopy(MYTHIC, Technique.BOSS));
    }

    @Test
    void everyCopyableMoveCastsRealEntriesAndHasAName() throws IOException {
        Map<String, String> lang = lang();
        List<MoveBook.Template> all = new ArrayList<>();
        for (String key : MoveBook.vanillaKeys()) {
            String[] parts = key.split("/");
            all.add(MoveBook.vanilla(parts[0], MoveBook.Event.valueOf(parts[1].toUpperCase(java.util.Locale.ROOT))));
        }
        for (FacsimileKit.Move m : FacsimileKit.Move.values()) {
            assertNotNull(MoveBook.facsimile(m.id), "facsimile move " + m.id);
            all.add(MoveBook.facsimile(m.id));
        }
        for (var m : com.jams.relicforge.core.blight.hegemon.HegemonMoves.Move.values()) {
            String id = m.name().toLowerCase(java.util.Locale.ROOT);
            assertNotNull(MoveBook.hegemon(id), "hegemon move " + id);
            all.add(MoveBook.hegemon(id));
        }
        for (String m : BossSheet.LeviathanMoves.ALL) {
            assertNotNull(MoveBook.leviathan(m), "leviathan move " + m);
            all.add(MoveBook.leviathan(m));
        }
        for (BossSheet sheet : BossSheet.ALL.values()) {
            assertTrue(lang.containsKey("mimicry.relicforge.who." + sheet.role()), "who " + sheet.role());
            if (sheet == BossSheet.ABYSS) continue; // the Leviathan isn't a Department Head: its moves are its own, above
            Set<String> moves = new java.util.HashSet<>(sheet.partMoves().values());
            if (sheet.signature() != null && !sheet.signature().isEmpty()) moves.add(sheet.signature());
            for (String m : moves) {
                all.add(MoveBook.head(sheet.level(), m, id -> pool.get(AxisType.DELIVERY, id).isPresent()
                        && java.util.Collections.disjoint(pool.get(AxisType.DELIVERY, id).get().provides(), Set.of("rite_cast", "set_piece", "channel", "toggle")),
                        id -> pool.get(AxisType.PAYLOAD, id).isPresent()));
            }
        }
        for (MoveBook.Template t : all) {
            assertTrue(pool.get(AxisType.DELIVERY, t.delivery()).isPresent(), t + " delivery");
            Set<String> tags = pool.get(AxisType.DELIVERY, t.delivery()).get().provides();
            assertFalse(tags.contains("rite_cast") || tags.contains("channel") || tags.contains("toggle"), t + " isn't an instant delivery");
            for (String p : t.payloads()) assertTrue(pool.get(AxisType.PAYLOAD, p).isPresent(), t + " payload " + p);
            for (String e : t.elements()) assertTrue(pool.get(AxisType.ELEMENT, e).isPresent(), t + " element " + e);
            assertTrue(lang.containsKey("mimicry.relicforge.move." + t.move()), "no name for move " + t.move());
        }
        assertTrue(lang.containsKey("mimicry.relicforge.move.relic_cast"));
    }

    @Test
    void aRelicCastCopiesWithoutUsurpOrRead() {
        Technique t = MoveBook.relic(7, "Ember Lance", Technique.PLAYER, "bolt", "", List.of("usurp", "ignite", "read", "slow", "weaken", "freeze"),
                List.of("fire", "ice", "void"));
        assertEquals(List.of("ignite", "slow", "weaken"), t.payloads());
        assertEquals(List.of("fire", "ice"), t.elements());
        assertEquals("relic:7", t.id());
    }

    @Test
    void everyPanelActionDoesWhatItSays() {
        Library lib = Library.EMPTY.learn(mob("a").withMastery(9), MYTHIC).learn(boss("w"), MYTHIC).learn(mob("c"), MYTHIC)
                .learn(mob("d"), MYTHIC);
        for (int i = 0; i < 9; i++) lib = lib.practised("a").practised("w");
        Map<String, String> view = new HashMap<>();
        Page page = LibraryPanel.page(lib, MYTHIC, List.of(new LibraryPanel.Learning(mob("z").label(), 1, 3)), view);
        assertEquals(LibraryPanel.PAGE, page.id());
        // A full readied list refuses another toggle on (the page draws it disabled too).
        assertEquals(3, lib.readiedIds().size());
        assertFalse(LibraryPanel.apply(lib, MYTHIC, act(LibraryPanel.READY + 3, "true"), view).isReadied("d"));
        Library off = LibraryPanel.apply(lib, MYTHIC, act(LibraryPanel.READY + 0, "false"), view);
        assertFalse(off.isReadied("a"));
        assertTrue(LibraryPanel.apply(off, MYTHIC, act(LibraryPanel.READY + 3, "true"), view).isReadied("d"));
        assertEquals(2, LibraryPanel.apply(lib, MYTHIC, act(LibraryPanel.NEXT, "2"), view).next());
        view.put(LibraryPanel.FORGET_PICK, "2");
        assertFalse(LibraryPanel.apply(lib, MYTHIC, act(LibraryPanel.FORGET, ""), view).has("c"));
        view.put(LibraryPanel.FUSE_A, "0");
        view.put(LibraryPanel.FUSE_B, "1");
        Library fused = LibraryPanel.apply(lib, MYTHIC, act(LibraryPanel.FUSE, ""), view);
        assertEquals(1, fused.fusedCount());
        // Junk changes nothing.
        assertEquals(lib, LibraryPanel.apply(lib, MYTHIC, act(LibraryPanel.READY + 99, "true"), view));
        assertEquals(lib, LibraryPanel.apply(lib, RARE, act(LibraryPanel.FUSE, ""), view));
    }

    @Test
    void stepOnIsReachableWheneverThereIsSomethingToStepTo() {
        for (int readied = 0; readied <= 6; readied++) {
            for (boolean secondary : List.of(false, true)) {
                var acts = new ArrayList<>(MimicryRite.actions(readied));
                if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST));
                var b = CastBindings.assign(acts);
                assertEquals(MimicryRite.COPY, b.idFor(CastBindings.Input.CAST));
                if (readied >= 2) assertEquals(MimicryRite.NEXT, b.idFor(CastBindings.Input.SNEAK_CAST));
            }
        }
    }

    private static PanelAction act(String widget, String value) {
        return new PanelAction(LibraryPanel.PAGE, widget, value);
    }

    private static Map<String, String> lang() throws IOException {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<String, String> out = new HashMap<>();
        var m = java.util.regex.Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(json);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }
}
