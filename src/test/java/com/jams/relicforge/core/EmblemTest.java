package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.emblem.EmblemRules;
import com.jams.relicforge.core.emblem.Purpose;
import com.jams.relicforge.core.emblem.PurposeTable;
import com.jams.relicforge.core.emblem.Seats;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.random.Seeds;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Emblems steps 1-2: purposes, binding rules, resonance and the seat layout. */
class EmblemTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    static PurposeTable shipped() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        Path root = Path.of("src/main/resources/data/relicforge/relicforge");
        try (var walk = Files.walk(root.resolve("purpose"))) {
            for (Path f : walk.filter(Files::isRegularFile).toList()) {
                files.add(new PoolLoader.RawFile("relicforge", root.relativize(f).toString().replace('\\', '/'), Files.readString(f)));
            }
        }
        PurposeTable.Result r = PurposeTable.load(files);
        assertEquals(List.of(), r.errors());
        return r.table();
    }

    private RelicGenome with(AxisType axis, String id, long seed) {
        var entry = pool.get(axis, id).orElseThrow(() -> new AssertionError("no " + id));
        Rarity rarity = entry.minRarity().ordinal() > Rarity.RARE.ordinal() ? entry.minRarity() : Rarity.RARE;
        return generator.generateWith(rarity, seed, Set.of(), entry);
    }

    @Test
    void shippedPurposesLoad() throws Exception {
        PurposeTable t = shipped();
        assertEquals(Purpose.SHIPPED, t.all().stream().map(Purpose::id).toList());
        for (Purpose p : t.all()) assertFalse(p.resonance().isEmpty(), p.id() + " has a resonance");
    }

    @Test
    void relicsServeWhatTheirPartsDo() throws Exception {
        PurposeTable t = shipped();
        RelicGenome map = with(AxisType.BOON, "minimap", 11);
        assertEquals("insight", t.purposesOf(map, pool).get(0));
        RelicGenome dash = with(AxisType.BOON, "double_jump", 12);
        assertEquals("passage", t.purposesOf(dash, pool).get(0));
        RelicGenome skin = with(AxisType.BOON, "stoneskin", 13);
        assertEquals("bulwark", t.purposesOf(skin, pool).get(0));
        for (RelicGenome g : List.of(map, dash, skin)) assertTrue(t.purposesOf(g, pool).size() <= PurposeTable.MOST);
    }

    @Test
    void nearlyEveryRelicHasAPurposeAndEveryPurposeHasRelics() throws Exception {
        PurposeTable t = shipped();
        Map<String, Integer> count = new LinkedHashMap<>();
        int unaligned = 0, n = 3000;
        for (int i = 0; i < n; i++) {
            Rarity r = Rarity.values()[i % Rarity.values().length];
            RelicGenome g = generator.generate(r, Seeds.mix(i + 7_000L), Set.of());
            List<String> ps = t.purposesOf(g, pool);
            if (ps.isEmpty()) unaligned++;
            for (String p : ps) count.merge(p, 1, Integer::sum);
        }
        assertTrue(unaligned < n / 10, unaligned + " of " + n + " unaligned");
        for (String p : Purpose.SHIPPED) assertTrue(count.getOrDefault(p, 0) > n / 100, p + " has " + count.get(p) + " relics");
    }

    @Test
    void bindingRules() throws Exception {
        PurposeTable t = shipped();
        RelicGenome a = with(AxisType.BOON, "double_jump", 21), b = with(AxisType.BOON, "glide", 22), c = with(AxisType.BOON, "minimap", 23);
        assertNull(EmblemRules.refusal(List.of(a, b), "passage", t, pool));
        assertEquals("too_few", EmblemRules.refusal(List.of(a), "passage", t, pool));
        assertEquals("off_purpose", EmblemRules.refusal(List.of(a, c), "passage", t, pool));
        assertEquals("no_purpose", EmblemRules.refusal(List.of(a, b), "nonsense", t, pool));
        List<RelicGenome> seven = new ArrayList<>();
        for (int i = 0; i < 7; i++) seven.add(a);
        assertEquals("too_many", EmblemRules.refusal(seven, "passage", t, pool));
    }

    @Test
    void resonanceGrowsPerMemberAndOnlyTouchesTheMembers() throws Exception {
        PurposeTable t = shipped();
        assertEquals(0, EmblemRules.resonance(0.03, 1), 1e-9);
        assertEquals(0.15, EmblemRules.resonance(0.03, 6), 1e-9);
        assertEquals(0.15, EmblemRules.resonance(0.03, 9), 1e-9, "never past six members");
        assertTrue(EmblemRules.Grade.S.perMember > EmblemRules.Grade.D.perMember);

        RelicGenome bolt = null, other = null;
        for (int i = 0; bolt == null || other == null; i++) {
            RelicGenome g = generator.generate(Rarity.RARE, Seeds.mix(9_000L + i), Set.of());
            if (!g.isActive() || !t.serves(g, "assault", pool)) continue;
            if (bolt == null) bolt = g;
            else if (g.seed() != bolt.seed()) other = g;
        }
        RuleBook book = EmblemRules.book("assault", 0.04, List.of(bolt.seed(), 123L, 456L), t);
        assertFalse(book.isEmpty());
        double plain = CastProfile.of(bolt, pool).damage(), lifted = CastProfile.of(bolt, pool, book).damage();
        if (plain > 0) assertEquals(plain * 1.08, lifted, plain * 1e-6, "three members at 4%: +8%");
        assertEquals(CastProfile.of(other, pool).damage(), CastProfile.of(other, pool, book).damage(), 1e-9, "outsiders untouched");
    }

    @Test
    void everySeatHasOneSlotAndMemberAndFitsInAMask() {
        assertTrue(Seats.SEATS <= 64, "a mask is one long");
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int slot = 0; slot < Seats.SLOTS; slot++) {
            for (int m = 0; m < Seats.MEMBERS; m++) {
                int seat = Seats.seat(slot, m);
                assertTrue(Seats.valid(seat) && seen.add(seat), slot + "/" + m);
                assertEquals(slot, Seats.slot(seat));
                assertEquals(m, Seats.member(seat));
                assertNotEquals(0, Seats.slotMask(slot) & Seats.bit(seat));
                assertEquals(0, Seats.slotMask(slot == 0 ? 1 : 0) & Seats.bit(seat), "masks don't overlap");
            }
        }
        assertEquals(Seats.bit(Seats.first(0)) | Seats.bit(Seats.first(2)), Seats.fromSlotMask(0b101));
        int a = Seats.seat(1, 0), b = Seats.seat(1, 2), other = Seats.seat(2, 1);
        long reactive = Seats.bit(a) | Seats.bit(b) | Seats.bit(other);
        assertEquals(List.of(b), EmblemRules.reactiveSiblings(a, true, reactive), "only its own slot's");
        assertEquals(List.of(), EmblemRules.reactiveSiblings(a, false, reactive));
    }
}
