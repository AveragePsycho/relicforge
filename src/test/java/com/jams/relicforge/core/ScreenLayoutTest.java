package com.jams.relicforge.core;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.guide.GuideChapter;
import com.jams.relicforge.core.guide.GuideView;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.ui.CharacterSheetArt;
import com.jams.relicforge.core.ui.SettingsArt;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Visual QA layer 2 (2026-12-07): the screens drawn through the mod's art classes, laid out with the real font and the
 * shipped English text, keep every line inside their window and clear of every other line. ScreenRulesTest checks how
 * a screen is built; this checks what it shows. Covered: the settings screen (every tab, scrolled, with the Defaults
 * confirm), the character sheet (no, few and very many unspent points, scrolled), and every spread of the Smith's
 * Guide, for a full reader and a new one. The window sizes they must fit are in {@link #windowsFitEveryGuiScale}.
 * Faults found before this test are listed in {@code src/test/resources/layout_allowlist.txt}, which only shrinks.
 */
class ScreenLayoutTest {
    static final Path ALLOW = Path.of("src/test/resources/layout_allowlist.txt");

    /**
     * The smallest screen a player gets at the automatic GUI scale on the common windows (854x480, 1280x720, 1366x768,
     * 1920x1080 and 2560x1440 all come to 426-480 by 240-270 GUI pixels). A window that is bigger must scale itself
     * down, as the Smith's Guide does.
     */
    static final int MIN_W = 426, MIN_H = 240;

    @Test
    void windowsFitEveryGuiScale() {
        assertTrue(SettingsArt.W <= MIN_W && SettingsArt.H <= MIN_H, "settings window " + SettingsArt.W + "x" + SettingsArt.H);
        assertTrue(CharacterSheetArt.W <= MIN_W && CharacterSheetArt.H <= MIN_H,
                "character sheet " + CharacterSheetArt.W + "x" + CharacterSheetArt.H);
        // The guide (GuideView.W x H) is drawn scaled to fit by client.guide.GuideScreen.
    }

    @Test
    void textStaysInItsWindowAndClearOfOtherText() throws IOException {
        Set<String> found = new TreeSet<>();
        found.addAll(settings());
        found.addAll(characterSheet());
        found.addAll(guide());
        Set<String> allowed = allowList();
        List<String> bad = found.stream().filter(p -> !allowed.contains(p)).toList();
        List<String> fixed = allowed.stream().filter(a -> !found.contains(a)).toList();
        assertTrue(bad.isEmpty(), bad.size() + " lines of text run out of their window or into other text (fix the layout "
                + "or the words; tools/ui_preview renders the screen):\n  " + String.join("\n  ", bad));
        assertTrue(fixed.isEmpty(), fixed.size() + " layout allow-list lines no longer happen: take them out of " + ALLOW
                + ":\n  " + String.join("\n  ", fixed));
    }

    static Set<String> settings() {
        LayoutCanvas c = new LayoutCanvas(0, 0, SettingsArt.W, SettingsArt.H);
        for (SettingsArt.Tab tab : SettingsArt.Tab.values()) {
            List<SettingsArt.Row> rows = new ArrayList<>();
            for (ClientConfig.Option o : ClientConfig.options(tab)) rows.add(o.row(o.row(0).on() ? 1 : 0));
            for (int scroll = 0; scroll <= SettingsArt.maxScroll(rows.size()); scroll++) {
                for (int hover = -1; hover < Math.min(rows.size(), 3); hover++) {
                    int[] cb = hover < 0 ? null : SettingsArt.controlBox(0, 0, rows.get(hover), hover, scroll);
                    if (cb == null) cb = new int[]{-50, -50, 0, 0};
                    c.frame("settings " + tab.id() + " scrolled " + scroll + (hover < 0 ? "" : " hovering row " + hover));
                    SettingsArt.draw(c, new SettingsArt.View(tab, rows, scroll, -1, false, cb[0] + 2, cb[1] + 2), 0, 0, 11);
                }
            }
            c.frame("settings " + tab.id() + " Defaults confirm");
            SettingsArt.draw(c, new SettingsArt.View(tab, rows, 0, -1, true, -50, -50), 0, 0, 11);
        }
        c.frame("");
        return c.problems;
    }

    static Set<String> characterSheet() {
        Map<Attribute, Double> attrs = new EnumMap<>(Attribute.class);
        List<CharacterSheetArt.Attr> rows = new ArrayList<>();
        for (Attribute a : Attribute.values()) {
            attrs.put(a, 12.0);
            rows.add(new CharacterSheetArt.Attr(a, a.id(), 10, 12));
        }
        List<CharacterSheetArt.Line> lines = new ArrayList<>();
        for (StatSheet.Line l : StatSheet.of(attrs, StatRules.fromAttributes(attrs))) lines.add(new CharacterSheetArt.Line(l, l.stat(), Double.NaN));
        LayoutCanvas c = new LayoutCanvas(0, 0, CharacterSheetArt.W, CharacterSheetArt.H);
        for (int unspent : new int[]{0, 3, 3104}) for (int scroll = 0; scroll < 40; scroll += 5) for (boolean shift : new boolean[]{false, true}) {
            c.frame("character sheet, " + unspent + " unspent, scrolled " + scroll + (shift ? ", shift held" : ""));
            CharacterSheetArt.draw(c, new CharacterSheetArt.Sheet(35, 104, 1529, 0.07, unspent, rows, lines), 0, 0, 1, scroll, shift, 0);
        }
        c.frame("");
        return c.problems;
    }

    static Set<String> guide() {
        LayoutCanvas c = new LayoutCanvas(0, 0, GuideView.W, GuideView.H);
        GuideBook book = GuideBook.fresh(), fresh = book.shownTo(id -> false);
        for (GuideBook b : new GuideBook[]{book, fresh}) {
            String reader = b == book ? "" : "new reader's ";
            for (int ch = 0; ch < b.chapters().size(); ch++) {
                GuideChapter chapter = b.chapters().get(ch);
                for (int p = 0; p < Math.max(1, chapter.pages().size()); p++) {
                    c.frame("guide " + reader + chapter.id + " page " + (p + 1));
                    new GuideView(b, ch, p).draw(c, 0, 0, -50, -50, 0);
                }
            }
        }
        // Hover hints: the mouse walked over every full spread in 10 px steps, so each hovered entry's hint is laid out.
        for (int ch = 0; ch < book.chapters().size(); ch++) {
            GuideChapter chapter = book.chapters().get(ch);
            for (int p = 0; p < chapter.pages().size(); p++) {
                GuideView v = new GuideView(book, ch, p);
                for (int my = 0; my < GuideView.H; my += 10) for (int mx = 0; mx < GuideView.W; mx += 10) {
                    c.frame("guide " + chapter.id + " page " + (p + 1) + " hovering " + mx + "," + my);
                    v.draw(c, 0, 0, mx, my, 0);
                }
            }
        }
        c.frame("");
        return c.problems;
    }

    static Set<String> allowList() throws IOException {
        Set<String> out = new TreeSet<>();
        if (Files.exists(ALLOW)) for (String l : Files.readAllLines(ALLOW)) if (!l.isBlank() && !l.startsWith("#")) out.add(l.strip());
        return out;
    }
}
