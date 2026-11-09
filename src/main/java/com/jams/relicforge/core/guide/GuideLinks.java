package com.jams.relicforge.core.guide;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Keyword links in the Smith's Guide (STYLE.md, Links; Jams 2026-11-09): a term in a caption that has its own page
 * elsewhere in the book is drawn as a link, and clicking it opens that page. The terms and their pages are one table,
 * {@code assets/relicforge/guide/links.json}: term to page id ({@code guide.relicforge.page.<id>}).
 *
 * <p>A term links at its first mention in a caption only, never to the page it's on, and only when the reader has the
 * page it points at (a page still to be found stays a secret). Plurals with -s match, and a lowercase term also matches
 * capitalised at the start of a sentence. Words already coloured with a {@code §} code are left alone: they're names
 * the page itself is introducing.
 */
public final class GuideLinks {
    public static final String PAGE = "guide.relicforge.page.";

    /** One link: characters [start, end) of the caption's text open the page whose caption is {@code target}. */
    public record Span(int start, int end, String target) {}

    private static GuideLinks loaded;

    /** Term to page caption key, longest terms first (so "Mana Kiln" wins over "kiln"). */
    private final Map<String, String> terms = new LinkedHashMap<>();

    public GuideLinks(Map<String, String> table) {
        List<String> keys = new ArrayList<>();
        for (String k : table.keySet()) if (!k.startsWith("_")) keys.add(k);
        keys.sort(Comparator.comparingInt(String::length).reversed());
        for (String k : keys) terms.put(k, PAGE + table.get(k));
    }

    /** The table shipped with the mod. */
    public static GuideLinks get() {
        if (loaded == null) {
            Map<String, String> table = Map.of();
            var in = GuideLinks.class.getResourceAsStream("/assets/relicforge/guide/links.json");
            if (in != null) {
                try (var r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    table = new Gson().fromJson(r, new TypeToken<Map<String, String>>() {}.getType());
                } catch (Exception e) {
                    table = Map.of();
                }
            }
            loaded = new GuideLinks(table);
        }
        return loaded;
    }

    /** Every term and the caption key of the page it opens. */
    public Map<String, String> terms() {
        return terms;
    }

    /**
     * The links in {@code text} (a caption as the reader sees it, {@code §} codes and all), on the page whose caption is
     * {@code self}; {@code has} says whether the reader's book has the page with a given caption key.
     */
    public List<Span> find(String text, String self, Predicate<String> has) {
        List<Span> out = new ArrayList<>();
        Set<String> done = new HashSet<>();
        boolean coloured = false;
        int i = 0;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch == '§' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(i + 1));
                coloured = code != 'r' && (coloured || (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f'));
                i += 2;
                continue;
            }
            if (coloured || !Character.isLetter(ch) || (i > 0 && Character.isLetterOrDigit(text.charAt(i - 1)))) {
                i++;
                continue;
            }
            Span hit = null;
            for (Map.Entry<String, String> e : terms.entrySet()) {
                int end = match(text, i, e.getKey());
                if (end < 0) continue;
                String target = e.getValue();
                if (target.equals(self) || done.contains(target) || !has.test(target)) continue;
                hit = new Span(i, end, target);
                break;
            }
            if (hit != null) {
                out.add(hit);
                done.add(hit.target());
                i = hit.end();
            } else i++;
        }
        return out;
    }

    /** Where {@code term} (or its plural, or its capitalised form) ends if it starts at {@code at}, else -1. */
    private static int match(String text, int at, String term) {
        if (!text.regionMatches(at + 1, term, 1, term.length() - 1) || at + term.length() > text.length()) return -1;
        char first = text.charAt(at), want = term.charAt(0);
        if (first != want && !(Character.isLowerCase(want) && first == Character.toUpperCase(want))) return -1;
        int end = at + term.length();
        if (end < text.length() && text.charAt(end) == 's') end++;
        else if (end + 1 < text.length() && text.charAt(end) == 'e' && text.charAt(end + 1) == 's') end += 2;
        if (end < text.length() && Character.isLetterOrDigit(text.charAt(end))) return -1;
        return end;
    }
}
