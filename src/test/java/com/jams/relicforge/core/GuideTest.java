package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.guide.GuideChapter;
import com.jams.relicforge.core.guide.GuidePage;
import com.jams.relicforge.core.guide.GuideView;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.guide.Visual;
import com.jams.relicforge.core.guide.visual.QuillDemo;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Smith's Guide, drawn offline: every page's picture stays inside its box for its whole loop,
 * every caption fits under it, and every lang key the book uses exists. Text widths follow the
 * vanilla font closely enough (most glyphs 6 px, narrow ones less) with a little slack.
 */
public class GuideTest {
    private static String langText(String key) {
        String v = TestLang.map().get(key);
        return v == null ? null : v.replace("\\\"", "\"");
    }

    static int glyph(char ch) {
        if ("i!.,:;'|".indexOf(ch) >= 0) return 2;
        if (ch == 'l' || ch == '`') return 3;
        if ("It[] ".indexOf(ch) >= 0) return 4;
        if ("fk<>\"()*{}".indexOf(ch) >= 0) return 5;
        if ("@~".indexOf(ch) >= 0) return 7;
        return 6;
    }

    static int width(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '§') {
                i++;
                continue;
            }
            w += glyph(s.charAt(i));
        }
        return w;
    }

    static List<String> wrap(String text, int w) {
        List<String> out = new ArrayList<>();
        for (String para : text.split("\\\\n|\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String cand = line.length() == 0 ? word : line + " " + word;
                if (width(cand) > w && line.length() > 0) {
                    out.add(line.toString());
                    line = new StringBuilder(word);
                } else line = new StringBuilder(cand);
            }
            out.add(line.toString());
        }
        return out;
    }

    /** Records what's drawn: anything outside the box, and every key that's missing. */
    static final class Recorder implements Canvas {
        int x0, y0, x1, y1;
        final List<String> outside = new ArrayList<>();
        final Set<String> missing = new HashSet<>();
        String where = "";
        boolean sparks;

        String resolve(String key, Object... args) {
            if (key.startsWith("=")) return key.substring(1);
            String v = langText(key);
            if (v == null) {
                missing.add(key);
                return key;
            }
            v = v.replaceAll("\\{key\\.[a-z0-9_.]+\\}", "B");   // a key name, as the player has it bound (rf313)
            for (Object a : args) v = v.replaceFirst("%s", Matcher.quoteReplacement(String.valueOf(a)));
            return v;
        }

        void check(String what, double a, double b, double c, double d) {
            if (a < x0 || b < y0 || c > x1 || d > y1) {
                if (outside.size() < 6) outside.add(where + ": " + what + " at " + (int) a + "," + (int) b + ".." + (int) c + "," + (int) d);
            }
        }

        @Override
        public void fill(int a, int b, int c, int d, int argb) {
            if ((argb >>> 24) == 0 || a == c || b == d) return;
            // Sparks and specks may fly past the edge: the page clips them.
            if (sparks && Math.abs(c - a) <= 3 && Math.abs(d - b) <= 3) return;
            check("fill", Math.min(a, c), Math.min(b, d), Math.max(a, c), Math.max(b, d));
        }

        @Override
        public int text(String key, int x, int y, int argb, Object... args) {
            int w = GuideTest.width(resolve(key, args));
            check("text " + key, x, y, x + w, y + 8);
            return w;
        }

        @Override
        public int width(String key, Object... args) {
            return GuideTest.width(resolve(key, args));
        }

        @Override
        public void scaled(String key, float x, float y, float scale, int argb, Object... args) {
            check("text " + key, x, y, x + GuideTest.width(resolve(key, args)) * scale, y + 8 * scale);
        }

        @Override
        public int paragraph(String key, int x, int y, int w, int argb) {
            return wrap(resolve(key), w).size() * 10;
        }

        @Override
        public void icon(Icon icon, int x, int y, float scale) {
            check("icon " + icon.item(), x, y, x + 16 * scale, y + 16 * scale);
            if (!icon.note().isEmpty()) resolve(icon.note());
        }

        @Override
        public void tip(int x, int y, int w, int h, String key, Object... args) {
            resolve(key, args);
        }
    }

    @Test
    void everyShapeModelForms() {
        assertTrue(com.jams.relicforge.core.guide.visual.ShapeModels.problems().isEmpty(),
                "Shape models that wouldn't form: " + com.jams.relicforge.core.guide.visual.ShapeModels.problems());
    }

    @Test
    void everyPictureStaysInItsBox() {
        GuideBook book = GuideBook.fresh();
        Recorder r = new Recorder();
        r.sparks = true;
        int x = 10, y = 20;
        r.x0 = x;
        r.y0 = y;
        r.x1 = x + GuideBook.VISUAL_W;
        r.y1 = y + GuideBook.VISUAL_H;
        for (GuideChapter ch : book.chapters()) {
            for (int p = 0; p < ch.pages().size(); p++) {
                r.where = ch.id + " page " + (p + 1);
                Visual v = ch.pages().get(p).visual().get();
                for (int t = 0; t < 900; t++) {
                    if (t % 3 == 0) v.draw(r, x, y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, t % 2 == 0 ? 0 : 0.5f);
                    v.tick();
                }
            }
        }
        assertTrue(r.outside.isEmpty(), "Drawn outside the picture's box: " + r.outside);
        assertTrue(r.missing.isEmpty(), "Missing lang keys: " + r.missing);
    }

    /**
     * The writ pages drawn with the shipped words (the test above draws them with none): the cutting, the marks and the
     * grand writs for their whole loop, and every module's writ on every tier, each in its box with every word named.
     */
    @Test
    void writPagesStayInTheirBoxWithTheShippedWords() throws IOException {
        List<com.jams.relicforge.core.data.PoolLoader.RawFile> data = new ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) data.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        var runes = com.jams.relicforge.core.rune.RuneData.load(data).book();
        var writs = com.jams.relicforge.core.rune.works.WritBook.load(data).book();
        com.jams.relicforge.core.guide.visual.WritDemo.source(() -> runes, () -> writs);
        try {
            Recorder r = new Recorder();
            int x = 10, y = 20;
            r.x0 = x;
            r.y0 = y;
            r.x1 = x + GuideBook.VISUAL_W;
            r.y1 = y + GuideBook.VISUAL_H;
            for (int mode : new int[] {com.jams.relicforge.core.guide.visual.WritDemo.STEPS, com.jams.relicforge.core.guide.visual.WritDemo.CUTTING,
                    com.jams.relicforge.core.guide.visual.WritDemo.MARKS, com.jams.relicforge.core.guide.visual.WritDemo.GRAND,
                    com.jams.relicforge.core.guide.visual.WritDemo.BLOTS, com.jams.relicforge.core.guide.visual.WritDemo.FIRST}) {
                r.where = "writ page " + mode;
                Visual v = new com.jams.relicforge.core.guide.visual.WritDemo(mode);
                for (int t = 0; t < 1200; t++) {
                    if (t % 3 == 0) v.draw(r, x, y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, 0);
                    v.tick();
                }
            }
            for (var kind : com.jams.relicforge.core.rune.works.ModuleKind.ordinary()) {
                for (int tier = 0; tier <= 2; tier++) {
                    r.where = "writ of " + kind.id + " tier " + tier;
                    new com.jams.relicforge.core.guide.visual.WritDemo(com.jams.relicforge.core.guide.visual.WritDemo.MODULES).showing(kind.id, tier)
                            .draw(r, x, y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, 0);
                }
            }
            // The writ language's pages (design automation/writ-language), each for its whole loop, every module's own glyphs.
            for (int mode : new int[] {QuillDemo.FIRST, QuillDemo.GLYPHS, QuillDemo.RUN, QuillDemo.GRAND}) {
                r.where = "quill page " + mode;
                Visual v = new QuillDemo(mode);
                for (int t = 0; t < 1600; t++) {
                    if (t % 3 == 0) v.draw(r, x, y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, 0);
                    v.tick();
                }
            }
            for (var kind : com.jams.relicforge.core.rune.works.ModuleKind.ordinary()) {
                r.where = "own glyphs of " + kind.id;
                new QuillDemo(QuillDemo.MODULES).showing(kind.id).draw(r, x, y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, 0);
            }
            assertTrue(r.outside.isEmpty(), "Drawn outside the picture's box: " + r.outside);
            assertTrue(r.missing.isEmpty(), "Missing lang keys: " + r.missing);
        } finally {
            com.jams.relicforge.core.guide.visual.WritDemo.source(com.jams.relicforge.core.rune.RuneBook::new,
                    () -> com.jams.relicforge.core.rune.works.WritBook.EMPTY);
        }
    }

    @Test
    void everyCaptionFitsUnderItsPicture() {
        List<String> tooLong = new ArrayList<>();
        Set<String> missing = new HashSet<>();
        for (GuideChapter ch : GuideBook.fresh().chapters()) {
            if (!TestLang.has(ch.title())) missing.add(ch.title());
            for (GuidePage p : ch.pages()) {
                String text = langText(p.caption());
                if (text == null) {
                    missing.add(p.caption());
                    continue;
                }
                // A few pixels' slack for the real font.
                int lines = wrap(text.replaceAll("\\{key\\.[a-z0-9_.]+\\}", "B"), GuideBook.VISUAL_W - 8).size();
                if (lines > GuideBook.CAPTION_LINES) tooLong.add(p.caption() + " (" + lines + " lines)");
            }
        }
        assertTrue(missing.isEmpty(), "Missing captions: " + missing);
        assertTrue(tooLong.isEmpty(), "Captions too long: " + tooLong);
    }

    /** Every chapter's opening spread, and a new reader's last spread (pages left out, unwritten slots shown). */
    @Test
    void everySpreadDrawsInsideThePanel() {
        Recorder r = new Recorder();
        r.x0 = -1;
        r.y0 = -1;
        r.x1 = GuideView.W + 1;
        r.y1 = GuideView.H + 1;
        GuideBook book = GuideBook.fresh(), fresh = book.shownTo(id -> false);
        for (int c = 0; c < book.chapters().size(); c++) {
            r.where = "spread " + book.chapters().get(c).id;
            new GuideView(book, c, 0).draw(r, 0, 0, 50, 50, 0);
        }
        for (int c = 0; c < fresh.chapters().size(); c++) {
            GuideChapter ch = fresh.chapters().get(c);
            r.where = "new reader's " + ch.id;
            new GuideView(fresh, c, ch.pages().size() - 1).draw(r, 0, 0, 50, 50, 0);
        }
        assertTrue(r.outside.isEmpty(), "Drawn outside the panel: " + r.outside);
        assertTrue(r.missing.isEmpty(), "Missing lang keys: " + r.missing);
    }

    @Test
    void pagesTurnAcrossChaptersBothWays() {
        GuideBook book = GuideBook.fresh();
        GuideView v = new GuideView(book, 0, 0);
        int total = 0;
        for (GuideChapter ch : book.chapters()) total += ch.pages().size();
        int turns = 0;
        while (v.turn(1)) turns++;
        assertEquals(total - 1, turns);
        assertEquals(book.chapters().size() - 1, v.chapter());
        while (v.turn(-1)) turns--;
        assertEquals(0, turns);
        assertEquals(0, v.chapter());
        assertEquals(0, v.page());
    }

    @Test
    void featuresCanAddPagesAndChapters() {
        GuideBook book = GuideBook.fresh();
        int before = book.chapter("relics").pages().size();
        book.chapter("relics").page(com.jams.relicforge.core.guide.visual.SignatureDepth::new, "guide.relicforge.page.signatures.depth");
        assertEquals(before + 1, book.chapter("relics").pages().size());
        book.addChapter("gear", Icon.of("minecraft:iron_ingot"), "artifacts");
        int at = 0;
        for (int i = 0; i < book.chapters().size(); i++) if (book.chapters().get(i).id.equals("gear")) at = i;
        assertEquals("artifacts", book.chapters().get(at - 1).id);
    }

    @Test
    void theUnlockCommandGrantsEveryPageInTheBook() {
        GuideBook all = GuideBook.fresh();
        java.util.Set<String> ids = all.unlocks();
        GuideBook unlocked = all.shownTo(ids::contains);
        assertEquals(all.chapters().size(), unlocked.chapters().size());
        for (int i = 0; i < all.chapters().size(); i++) {
            assertEquals(all.chapters().get(i).pages().size(), unlocked.chapters().get(i).pages().size(), all.chapters().get(i).id);
        }
    }

    @Test
    void aNewReadersBookLeavesOutThePagesStillToFind() {
        GuideBook all = GuideBook.fresh(), none = all.shownTo(id -> false);
        int locked = 0;
        for (GuideChapter ch : all.chapters()) for (GuidePage p : ch.pages()) if (p.unlock() != null) locked++;
        int shown = 0, unwritten = 0;
        for (GuideChapter ch : none.chapters()) {
            shown += ch.pages().size();
            unwritten += ch.unwritten();
            for (GuidePage p : ch.pages()) assertNull(p.unlock(), ch.id + " shows a page that waits: " + p.caption());
        }
        int total = 0;
        for (GuideChapter ch : all.chapters()) total += ch.pages().size();
        // A chapter with nothing written in yet drops out whole (rf558: Cornerstones until you use one): its pages wait too.
        for (GuideChapter ch : all.chapters()) {
            boolean dropped = none.chapters().stream().noneMatch(n -> n.id.equals(ch.id));
            if (dropped) unwritten += ch.pages().size();
        }
        assertTrue(none.chapters().stream().noneMatch(n -> n.id.equals("cornerstones")), "Cornerstones shows before any is used");
        assertTrue(locked >= 10, "pages that wait on an advancement: " + locked);
        assertEquals(total - locked, shown);
        assertEquals(locked, unwritten);
        // The loose pages start with the one torn page; guide pass 2026-10-27 (Q1 A): the Annex keeps one teaser open (the
        // Breach), and the places with no teaser stay out until you've been.
        assertEquals(1, none.chapter("loose").pages().size());
        assertEquals(1, none.chapter("annex").pages().size());
        for (String place : new String[] {"plenum", "interstice", "backrooms"})
            assertTrue(none.chapters().stream().noneMatch(n -> n.id.equals(place)), place + " shows before anyone's been");
        // Earning everything gives the whole book back, sections and all.
        GuideBook every = all.shownTo(id -> true);
        assertEquals(all.chapters().size(), every.chapters().size());
        for (int c = 0; c < all.chapters().size(); c++) {
            GuideChapter a = all.chapters().get(c), b = every.chapters().get(c);
            assertEquals(a.pages().size(), b.pages().size());
            for (int p = 0; p < a.pages().size(); p++) assertEquals(a.sectionOf(p), b.sectionOf(p), a.id + " page " + p);
        }
    }

    @Test
    void sectionsReflowRoundPagesLeftOut() {
        GuideBook book = GuideBook.fresh();
        GuideChapter ch = book.addChapter("test", Icon.of("minecraft:paper"))
                .section("guide.relicforge.section.relics.reading")
                .page(com.jams.relicforge.core.guide.visual.SignatureDepth::new, "a", "relicforge:main/x")
                .page(com.jams.relicforge.core.guide.visual.SignatureDepth::new, "b")
                .section("guide.relicforge.section.relics.ranks")
                .page(com.jams.relicforge.core.guide.visual.SignatureDepth::new, "c", "relicforge:main/x")
                .page(com.jams.relicforge.core.guide.visual.SignatureDepth::new, "d", "relicforge:main/x");
        GuideChapter mine = ch.shownTo(id -> false);
        assertEquals(1, mine.pages().size());
        assertEquals("guide.relicforge.section.relics.reading", mine.sectionOf(0).title());
        assertEquals(1, mine.sectionOf(0).count());
        assertEquals(3, mine.unwritten());
    }

    @Test
    void everyWaitingPageNamesARealAdvancement() throws IOException {
        for (GuideChapter ch : GuideBook.fresh().chapters()) {
            for (GuidePage p : ch.pages()) {
                if (p.unlock() == null) continue;
                // Create integration: a page for another mod's parts waits on that mod, then on what follows.
                String unlock = com.jams.relicforge.core.guide.GuidePage.afterMod(p.unlock());
                if (unlock == null) continue;
                // rf490: a named alloy's page waits on the reader having made that alloy.
                if (unlock.startsWith(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK)) {
                    String alloy = unlock.substring(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK.length());
                    assertTrue(com.jams.relicforge.core.artifact.DefaultArtifactPool.create().alloy(alloy).isPresent(),
                            p.caption() + " waits on alloy " + alloy + ", which doesn't exist");
                    continue;
                }
                // Mid-game E1: "advancement#criterion" waits on one criterion of it.
                String[] id = unlock.split("#")[0].split(":");
                assertTrue(Files.exists(Path.of("src/main/resources/data/" + id[0] + "/advancements/" + id[1] + ".json")),
                        p.caption() + " waits on " + p.unlock() + ", which doesn't exist");
            }
        }
    }
}
