package com.jams.relicforge.core.research;

import java.util.List;
import java.util.Map;

/**
 * Research (rf398): what the Ledger's Research and Titles pages show a player. The server fills the facts; the client
 * fills {@code words} and {@code lines} (text that needs translating: write-ups, place names, the titles' boon and
 * quirk lines) before the book draws, since the book itself draws offline too.
 *
 * @param readyIn  per title slot, ticks until it may change again (0: now)
 * @param awake    per title key, whether its boon is awake (its conduct kept)
 * @param words    "f&lt;i&gt;": finding i's write-up, "p&lt;i&gt;": its place, "t:&lt;key&gt;": a title's deed
 * @param lines    per title key, its boon line(s) then its quirks'
 */
public record ResearchPage(double fund, double capacity, double owed, List<String> inquiries, List<Finding> findings, List<Title> titles,
                           List<String> worn, int slots, List<Long> readyIn, Map<String, Boolean> awake, List<FirstNote> firsts,
                           Map<String, String> words, Map<String, List<Line>> lines) {
    public ResearchPage {
        inquiries = List.copyOf(inquiries);
        findings = List.copyOf(findings);
        titles = List.copyOf(titles);
        worn = List.copyOf(worn);
        readyIn = List.copyOf(readyIn);
        awake = Map.copyOf(awake);
        firsts = List.copyOf(firsts);
        words = Map.copyOf(words);
        lines = Map.copyOf(lines);
    }

    public static final ResearchPage EMPTY = new ResearchPage(0, 0, 0, List.of(), List.of(), List.of(), List.of(), 1, List.of(), Map.of(),
            List.of(), Map.of(), Map.of());

    /** A deed first done on this server, and who did it. */
    public record FirstNote(String title, String player, long day) {}

    /** One line of a title's effects: its text, and whether it is the boon (else a quirk). */
    public record Line(String text, boolean boon) {}

    public ResearchPage withWords(Map<String, String> w, Map<String, List<Line>> l) {
        return new ResearchPage(fund, capacity, owed, inquiries, findings, titles, worn, slots, readyIn, awake, firsts, w, l);
    }

    /** The slot a title is worn in, or -1. */
    public int slotOf(String key) {
        for (int i = 0; i < Math.min(worn.size(), slots); i++) if (worn.get(i).equals(key)) return i;
        return -1;
    }

    public String wornIn(int slot) {
        return slot < worn.size() ? worn.get(slot) : "";
    }

    public long readyIn(int slot) {
        return slot < readyIn.size() ? readyIn.get(slot) : 0;
    }

    public Title title(String key) {
        for (Title t : titles) if (t.key().equals(key)) return t;
        return null;
    }
}
