package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Regalia;
import com.jams.relicforge.core.blight.TornPageSet;
import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.guide.GuideChapter;
import com.jams.relicforge.core.guide.GuidePage;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Mid-game D1 and E1 (project files midgame/midgame-gap-brainstorm.md): every Aspect has its Regalia, a tier 5 material
 * under the Kernel that never makes a sure Fabled piece; the Encroachment pages are found in order, and each writes its
 * own loose page into the guide.
 */
class MidgameLootTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();

    @Test
    void everyAspectHasItsRegalia() {
        ArtifactMaterial kernel = POOL.material("hegemon_kernel").orElseThrow();
        Set<Integer> tints = new HashSet<>();
        for (Aspect a : Aspect.values()) {
            ArtifactMaterial m = POOL.material(Regalia.id(a)).orElseThrow(() -> new AssertionError(a + " has no Regalia"));
            assertEquals(5, m.tier(), m.id());
            assertTrue(m.minRarity().ordinal() <= Rarity.RARE.ordinal(), m.id() + " must not be a sure Fabled route");
            assertEquals(Set.of(Regalia.SOURCE), m.sources(), m.id() + " only comes off a Sovereign");
            assertEquals("hive", m.set(), m.id());
            assertEquals("relicforge:" + Regalia.id(a), m.repair(), m.id());
            assertTrue(m.number("power", 0) <= kernel.number("power", 0), m.id() + " stays under the Kernel");
            assertFalse(m.leanings().isEmpty(), m.id());
            assertTrue(tints.add(m.tint()), m.id() + " has its own colour");
        }
    }

    @Test
    void everyRegaliaHasAModelAndAName() throws IOException {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        for (String id : Regalia.ids()) {
            assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/models/item/" + id + ".json")), id);
            assertTrue(lang.contains("\"item.relicforge." + id + "\""), id);
        }
    }

    @Test
    void pagesAreFoundInOrder() {
        int found = 0;
        for (int n = 1; n <= TornPageSet.PAGES; n++) {
            assertEquals(n, TornPageSet.next(found));
            found = TornPageSet.with(found, n);
        }
        assertEquals(0, TornPageSet.next(found));
        // One found out of order (a page given by command) doesn't skip the ones before it.
        assertEquals(1, TornPageSet.next(TornPageSet.with(0, 3)));
        assertEquals(4, TornPageSet.next(TornPageSet.with(TornPageSet.with(TornPageSet.with(0, 1), 2), 3)));
    }

    @Test
    void eachPageWritesItsOwnLoosePage() throws IOException {
        GuideChapter loose = GuideBook.fresh().chapter("loose");
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        String adv = Files.readString(Path.of("src/main/resources/data/relicforge/advancements/" + TornPageSet.ADVANCEMENT + ".json"));
        for (int n = 1; n <= TornPageSet.PAGES; n++) {
            String unlock = TornPageSet.unlock(n);
            long pages = loose.pages().stream().map(GuidePage::unlock).filter(unlock::equals).count();
            assertEquals(1, pages, unlock);
            assertTrue(adv.contains("\"" + TornPageSet.criterion(n) + "\""), unlock);
            for (int l = 1; l <= 5; l++) assertTrue(lang.contains("\"guide.relicforge.ui.torn.encroach_" + n + "_" + l + "\""), n + "/" + l);
            assertTrue(lang.contains("\"guide.relicforge.page.facsimiles.torn_encroach_" + n + "\""), unlock);
        }
        // Read nothing, and none of them shows; read page 2, and only it does.
        int before = GuideBook.fresh().shownTo(id -> !id.startsWith("relicforge:" + TornPageSet.ADVANCEMENT)).chapter("loose").pages().size();
        int after = GuideBook.fresh().shownTo(id -> !id.startsWith("relicforge:" + TornPageSet.ADVANCEMENT) || id.equals(TornPageSet.unlock(2)))
                .chapter("loose").pages().size();
        assertEquals(before + 1, after);
    }
}
