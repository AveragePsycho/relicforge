package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.guide.GuideChapter;
import com.jams.relicforge.core.guide.GuidePage;
import com.jams.relicforge.core.guide.GuideView;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.guide.Visual;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Smith's Guide, drawn offline: every page's picture stays inside its box for its whole loop,
 * every caption fits under it, and every lang key the book uses exists. Text widths follow the
 * vanilla font closely enough (most glyphs 6 px, narrow ones less) with a little slack.
 */
public class GuideTest {
    private static final Map<String, String> LANG = lang();

    private static Map<String, String> lang() {
        try {
            String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
            Map<String, String> out = new HashMap<>();
            Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
            while (m.find()) out.put(m.group(1), m.group(2).replace("\\\"", "\""));
            return out;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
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
            String v = LANG.get(key);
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

    @Test
    void everyCaptionFitsUnderItsPicture() {
        List<String> tooLong = new ArrayList<>();
        Set<String> missing = new HashSet<>();
        for (GuideChapter ch : GuideBook.fresh().chapters()) {
            if (!LANG.containsKey(ch.title())) missing.add(ch.title());
            for (GuidePage p : ch.pages()) {
                String text = LANG.get(p.caption());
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

    @Test
    void theWholeSpreadDrawsInsideThePanel() {
        GuideBook book = GuideBook.fresh();
        Recorder r = new Recorder();
        r.x0 = 0;
        r.y0 = 0;
        r.x1 = GuideView.W + 1;
        r.y1 = GuideView.H + 1;
        r.x0 = -1;
        r.y0 = -1;
        for (int c = 0; c < book.chapters().size(); c++) {
            GuideView v = new GuideView(book, c, 0);
            r.where = "spread " + book.chapters().get(c).id;
            v.draw(r, 0, 0, 50, 50, 0);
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
        assertTrue(ids.size() >= 5, ids.toString());
        GuideBook unlocked = all.shownTo(ids::contains);
        assertEquals(all.chapters().size(), unlocked.chapters().size());
        for (int i = 0; i < all.chapters().size(); i++) {
            assertEquals(all.chapters().get(i).pages().size(), unlocked.chapters().get(i).pages().size(), all.chapters().get(i).id);
        }
        // Each is a real advancement the server can grant.
        for (String id : ids) {
            String[] parts = id.split(":", 2);
            assertTrue(new java.io.File("src/main/resources/data/" + parts[0] + "/advancements/" + parts[1] + ".json").isFile(), id);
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
        assertTrue(locked >= 10, "pages that wait on an advancement: " + locked);
        assertEquals(total - locked, shown);
        assertEquals(locked, unwritten);
        // The loose pages start with the one torn page; the Annex keeps its rules open.
        assertEquals(1, none.chapter("loose").pages().size());
        assertEquals(4, none.chapter("annex").pages().size());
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
                String[] id = p.unlock().split(":");
                assertTrue(Files.exists(Path.of("src/main/resources/data/" + id[0] + "/advancements/" + id[1] + ".json")),
                        p.caption() + " waits on " + p.unlock() + ", which doesn't exist");
            }
        }
    }

    @Test
    void aNewReadersSpreadDrawsInsideThePanel() {
        GuideBook book = GuideBook.fresh().shownTo(id -> false);
        Recorder r = new Recorder();
        r.x0 = -1;
        r.y0 = -1;
        r.x1 = GuideView.W + 1;
        r.y1 = GuideView.H + 1;
        for (int c = 0; c < book.chapters().size(); c++) {
            GuideChapter ch = book.chapters().get(c);
            GuideView v = new GuideView(book, c, ch.pages().size() - 1);
            r.where = "new reader's " + ch.id;
            v.draw(r, 0, 0, 50, 50, 0);
        }
        assertTrue(r.outside.isEmpty(), "Drawn outside the panel: " + r.outside);
        assertTrue(r.missing.isEmpty(), "Missing lang keys: " + r.missing);
    }
}
