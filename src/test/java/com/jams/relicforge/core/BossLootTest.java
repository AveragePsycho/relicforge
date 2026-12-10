package com.jams.relicforge.core;

import com.google.gson.JsonParser;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * rf292 (Backrooms bosses, step 5): every level's Department Head leaves a material that is a Fixtures artifact
 * material and makes its Requisition the same way as every other level's; the Fixtures stay modest and drop off nothing
 * else; the Ledger's row of name badges stays on its page.
 */
class BossLootTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(POOL);

    private static ArtifactMaterial materialOf(BossSheet sheet) {
        List<ArtifactMaterial> ms = POOL.materials().stream().filter(m -> m.repair().equals(sheet.material())).toList();
        assertEquals(1, ms.size(), sheet.level() + ": one artifact material made of " + sheet.material());
        return ms.get(0);
    }

    @Test
    void everyBossMaterialIsAFixture() {
        Set<String> seen = new HashSet<>();
        for (BossSheet sheet : BossSheet.ALL.values()) {
            ArtifactMaterial m = materialOf(sheet);
            assertTrue(DefaultArtifactPool.FIXTURES.contains(m.id()), m.id());
            assertEquals("relicforge:" + m.id(), sheet.material(), "a Fixture is named after its item");
            assertTrue(seen.add(m.id()));
            assertEquals("fixtures", m.set());
            assertEquals(Set.of(DefaultArtifactPool.DEPARTMENT_HEAD), m.sources());
            assertEquals(sheet.relic(), m.minRarity(), m.id() + " comes at its boss's relic rank");
            assertTrue(m.elements().isEmpty(), m.id() + ": one Fixtures set, not one per element");
            // Modest: no better than the Mutant's carapace, tier 3 at most.
            assertTrue(m.number("power", 1) <= 1.25 && m.number("power", 1) >= 1.1, m.id());
            assertTrue(m.tier() <= 3, m.id());
            assertTrue(m.weight() <= 1, m.id());
            assertFalse(m.leanings().isEmpty(), m.id());
        }
        assertEquals(new HashSet<>(DefaultArtifactPool.FIXTURES), seen);
    }

    /** rf321: the Fixtures count levels, every level's material has its own perk, and all eight can be worn at once. */
    @Test
    void fixturesGiveAPerkPerLevel() {
        com.jams.relicforge.core.artifact.ArtifactSet set = POOL.set("fixtures").orElseThrow();
        assertTrue(set.byMaterial(), "two locker keys are one level");
        assertEquals(new HashSet<>(DefaultArtifactPool.FIXTURES), set.materials().keySet());
        for (var e : set.materials().entrySet()) {
            var b = e.getValue();
            assertFalse(b.stats().isEmpty() && b.modifiers().isEmpty() && b.rules().isEmpty(), e.getKey() + " has a perk");
            for (var r : b.rules()) assertNull(com.jams.relicforge.core.data.AxisJson.problem(r), e.getKey());
            assertNotNull(com.jams.relicforge.core.artifact.ArtifactProfile.materialBonus(POOL, "fixtures", e.getKey(), true));
        }
        assertEquals(Set.of(4, 8), set.bonuses().keySet());
        // Eight levels fit at once without Curios: three armour pieces, one main-hand piece and four trinkets.
        int armour = 0, hand = 0, trinket = 0;
        java.util.List<String> left = new java.util.ArrayList<>(DefaultArtifactPool.FIXTURES);
        left.sort(java.util.Comparator.comparingInt(id -> POOL.material(id).orElseThrow().categories().size()));
        for (String id : left) {
            var cats = POOL.material(id).orElseThrow().categories();
            if (cats.contains(com.jams.relicforge.core.artifact.ArtifactCategory.TRINKET) && trinket < 4 && cats.size() == 1) trinket++;
            else if (cats.contains(com.jams.relicforge.core.artifact.ArtifactCategory.ARMOR) && armour < 4) armour++;
            else if ((cats.contains(com.jams.relicforge.core.artifact.ArtifactCategory.WEAPON) || cats.contains(com.jams.relicforge.core.artifact.ArtifactCategory.TOOL)) && hand < 1) hand++;
            else if (cats.contains(com.jams.relicforge.core.artifact.ArtifactCategory.TRINKET) && trinket < 4) trinket++;
            else fail(id + " has no slot left");
        }
        // And the shipped file says the same as the code.
        var json = com.jams.relicforge.core.artifact.ArtifactJson.write(set);
        assertEquals(json, com.jams.relicforge.core.artifact.ArtifactJson.write(com.jams.relicforge.core.artifact.ArtifactJson.set("fixtures", json)));
        assertTrue(com.jams.relicforge.core.artifact.ArtifactJson.set("fixtures", json).byMaterial());
    }

    @Test
    void fixturesForgeIntoWhatTheyFitAndDropOffNothingElse() {
        for (String id : DefaultArtifactPool.FIXTURES) {
            ArtifactMaterial m = POOL.material(id).orElseThrow();
            for (ArtifactKind k : ArtifactKind.values()) {
                if (!m.fits(k)) continue;
                Optional<ArtifactGenome> g = GEN.generate(id.hashCode() * 31L + k.ordinal(),
                        ArtifactGenerator.Request.of(m.minRarity(), ArtifactGenerator.Source.FORGE).kind(k).material(id));
                assertTrue(g.isPresent(), id + " " + k);
                ArtifactProfile p = ArtifactProfile.of(g.get(), POOL);
                assertEquals("fixtures", p.setKey());
            }
        }
        for (ArtifactGenerator.Source src : ArtifactGenerator.Source.values()) {
            if (src == ArtifactGenerator.Source.FORGE) continue;
            for (long seed = 0; seed < 1500; seed++) {
                Optional<ArtifactGenome> g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.MYTHIC, src));
                g.ifPresent(a -> assertFalse(DefaultArtifactPool.FIXTURES.contains(a.material()), src + " rolled " + a.material()));
            }
        }
    }

    @Test
    void theFixturesSpreadAcrossTheKinds() {
        // Between them they make armour, weapons, tools, trinkets and utility pieces. Frames (Assemblies) are forged of
        // metal only (DefaultArtifactPool.FRAME_MATERIALS), never of a fixture.
        Set<ArtifactCategory> cats = new HashSet<>();
        for (String id : DefaultArtifactPool.FIXTURES) cats.addAll(POOL.material(id).orElseThrow().categories());
        assertEquals(java.util.EnumSet.complementOf(java.util.EnumSet.of(ArtifactCategory.FRAME)), cats);
    }

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path));
    }

    /** The source file with every space and line break taken out, so a reformat changes nothing. */
    private static String code(String path) throws IOException {
        return read(path).replaceAll("\\s+", "");
    }

    @Test
    void everyRequisitionIsMadeAndNamedTheSameWay() throws IOException {
        String items = code("src/main/java/com/jams/relicforge/registry/ModItems.java");
        String tabs = code("src/main/java/com/jams/relicforge/registry/ModCreativeTabs.java");
        String lobby = read("src/main/resources/data/relicforge/recipes/requisition_lobby.json");
        for (BossSheet sheet : BossSheet.ALL.values()) {
            String lv = sheet.level(), mat = sheet.material().substring("relicforge:".length());
            String recipe = read("src/main/resources/data/relicforge/recipes/requisition_" + lv + ".json");
            assertEquals(JsonParser.parseString(lobby.replace("ceiling_tile_scrap", mat).replace("requisition_lobby", "requisition_" + lv)),
                    JsonParser.parseString(recipe),
                    lv + "'s Requisition is the Lobby's recipe with its own material");
            TestLang.assertHas("item.relicforge.requisition_" + lv, "item.relicforge.requisition_" + lv + ".desc",
                    "item.relicforge.requisition_" + lv + ".wrong_level", "item.relicforge.name_badge.level." + lv,
                    "item.relicforge." + mat, "item.relicforge." + mat + ".desc", "artifact.relicforge.material." + mat,
                    "entity.relicforge.department_head." + sheet.role(),
                    "guide.relicforge.drop." + mat, "guide.relicforge.drop." + mat + ".name",
                    "message.relicforge.backrooms.boss.wake." + lv);
            assertTrue(TestLang.map().get("item.relicforge.requisition_" + lv).startsWith("Requisition (the "), lv + ": named by its place");
            assertTrue(TestLang.map().get("item.relicforge.requisition_" + lv + ".wrong_level").startsWith("This form is for the "), lv);
            for (String model : List.of("requisition_" + lv, mat)) {
                assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/models/item/" + model + ".json")), model + " model");
            }
            assertTrue(items.contains("ITEMS.register(\"requisition_" + lv + "\""), lv);
            assertTrue(items.contains("newcom.jams.relicforge.item.RequisitionItem(\"" + lv + "\""), lv);
            assertTrue(items.contains("ITEMS.register(\"" + mat + "\",()->newcom.jams.relicforge.item.BossMaterialItem("), mat);
            String req = "output.accept(ModItems.REQUISITION_" + lv.toUpperCase(Locale.ROOT) + ".get());";
            String m = "output.accept(ModItems." + mat.toUpperCase(Locale.ROOT) + ".get());";
            assertTrue(tabs.contains(req + m), lv + ": its Requisition then its material in the creative tab");
            assertTrue(FloorStock.of(lv) != null || FloorStock.colour(lv) != FloorStock.LOBBY.colour(), lv + " has a colour for its badge");
        }
    }

    /** Draws nothing, but keeps every box drawn and every tip asked for. */
    private static final class Boxes implements Canvas {
        final List<int[]> badges = new ArrayList<>();

        public void fill(int x0, int y0, int x1, int y1, int argb) {}

        public int text(String key, int x, int y, int argb, Object... args) {
            return width(key, args);
        }

        public int width(String key, Object... args) {
            return key.length() * 5;
        }

        public void scaled(String key, float x, float y, float scale, int argb, Object... args) {}

        public int paragraph(String key, int x, int y, int w, int argb) {
            return 20;
        }

        public void icon(Icon icon, int x, int y, float scale) {}

        public void tip(int x, int y, int w, int h, String key, Object... args) {
            if (key.equals("ledger.relicforge.badge_tip")) badges.add(new int[] {x, y, x + w, y + h});
        }
    }

    @Test
    void theLedgersBadgesStayOnTheUnmadePage() {
        List<LedgerView.Badge> badges = new ArrayList<>();
        for (int i = 0; i < 20; i++) badges.add(new LedgerView.Badge("the Custodian of Floor " + i, 0xE8D44D, i));
        for (List<LedgerView.Badge> bs : List.of(List.<LedgerView.Badge>of(), badges.subList(0, 3), badges)) {
            LedgerView v = new LedgerView(new LedgerView.Data(0, List.of(), List.of(), null, java.util.Map.of(), List.of(),
                    "minecraft:overworld", 0, 0, "").withBadges(bs));
            v.tab(LedgerView.Tab.UNMADE);
            Boxes c = new Boxes();
            v.draw(c, 0, 0, -1, -1, 0);
            assertEquals(Math.min(LedgerView.BADGES, bs.size()), c.badges.size());
            // Inside the book's frame, in the right-hand column, and not over one another.
            int lastRight = 0;
            for (int[] f : c.badges) {
                assertTrue(f[0] >= 180 && f[1] >= 40 && f[2] <= LedgerView.W - 10 && f[3] <= LedgerView.H - 10, java.util.Arrays.toString(f));
                assertTrue(f[0] >= lastRight, "badges overlap");
                lastRight = f[2];
            }
        }
    }
}
