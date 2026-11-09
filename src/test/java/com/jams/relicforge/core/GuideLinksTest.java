package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.guide.GuideChapter;
import com.jams.relicforge.core.guide.GuideLinks;
import com.jams.relicforge.core.guide.GuidePage;
import com.jams.relicforge.core.guide.GuideView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Smith's Guide's keyword links (STYLE.md, Links): every term points at a real page, and links land where they should. */
public class GuideLinksTest {
    private static Set<String> captions() {
        Set<String> out = new HashSet<>();
        for (GuideChapter c : GuideBook.fresh().chapters()) for (GuidePage p : c.pages()) out.add(p.caption());
        return out;
    }

    @Test
    void everyTermOpensARealPage() {
        Set<String> pages = captions();
        List<String> bad = new ArrayList<>();
        for (Map.Entry<String, String> e : GuideLinks.get().terms().entrySet())
            if (!pages.contains(e.getValue())) bad.add(e.getKey() + " -> " + e.getValue());
        assertFalse(GuideLinks.get().terms().isEmpty(), "links.json didn't load");
        assertTrue(bad.isEmpty(), "Links to pages that don't exist: " + bad);
    }

    private static final GuideLinks LINKS = new GuideLinks(Map.of("kiln", "workshop.kiln", "Mana Kiln", "runes.mana", "writ", "runes.writ",
            "Hive", "blight.hives"));

    private static List<String> linked(String text, String self, Set<String> has) {
        List<String> out = new ArrayList<>();
        for (GuideLinks.Span s : LINKS.find(text, self, has::contains)) out.add(text.substring(s.start(), s.end()));
        return out;
    }

    private static final Set<String> ALL = Set.of("guide.relicforge.page.workshop.kiln", "guide.relicforge.page.runes.mana",
            "guide.relicforge.page.runes.writ", "guide.relicforge.page.blight.hives");

    @Test
    void longestTermFirstAndOnlyTheFirstMention() {
        assertEquals(List.of("Mana Kiln", "kiln"), linked("A Mana Kiln is not the workshop kiln, and a kiln melts metal.", "x", ALL));
        assertEquals(List.of("Writs", "Hives"), linked("Writs run. Hives grow; Hive Hearts beat.", "x", ALL));
    }

    @Test
    void noLinkToItsOwnPageOrAPageNotYetFound() {
        assertEquals(List.of(), linked("The kiln melts.", "guide.relicforge.page.workshop.kiln", ALL));
        assertEquals(List.of(), linked("The kiln melts.", "x", Set.of()));
    }

    @Test
    void wholeWordsOnlyAndNothingInsideColour() {
        assertEquals(List.of(), linked("Kilnsmith writings", "x", ALL));
        assertEquals(List.of("writ"), linked("§6Kiln walls:§r a writ", "x", ALL));
    }

    @Test
    void followingALinkOpensItsPage() {
        GuideView view = new GuideView(GuideBook.fresh(), 0, 0);
        String target = GuideLinks.get().terms().get("Athanor");
        assertTrue(view.follow(target));
        assertEquals(target, view.current().caption());
        assertFalse(view.follow(target), "already there");
    }
}
