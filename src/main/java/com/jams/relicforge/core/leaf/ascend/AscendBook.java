package com.jams.relicforge.core.leaf.ascend;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A player's Ascendancy for this run (kept with their New Leaf pages): the trials cleared, how far along the rest are,
 * and the nodes taken with the Marks they paid. A page turn starts it over (every Mark back, every blot dark again);
 * the capstones ever taken are kept, for the Paths that borrow from walked ones. Rules in {@link Ascends}.
 */
public final class AscendBook {
    private final List<String> taken = new ArrayList<>();
    private final Map<String, Integer> progress = new LinkedHashMap<>();
    private final Set<String> done = new LinkedHashSet<>();
    private final Set<String> capstones = new LinkedHashSet<>();
    /** This run's tallies the rules keep (casts of a relic, kills with forged steel...), by key. */
    private final Map<String, Integer> counters = new LinkedHashMap<>();
    /** Unbound's Borrower: kept Crowns worn this run, in the order chosen. */
    private final List<String> borrowed = new ArrayList<>();
    /** Unbound's Every Page: the Echo lent for this run ("" for none). */
    private String lent = "";
    /** The crewmate bound to this run (Bonded), as a UUID string, or "". */
    private String bond = "";

    /** The nodes taken this run, in the order taken. */
    public List<String> taken() {
        return Collections.unmodifiableList(taken);
    }

    public boolean has(String id) {
        return taken.contains(id);
    }

    /** How far each trial not yet cleared has come. */
    public Map<String, Integer> progress() {
        return Collections.unmodifiableMap(progress);
    }

    public int progress(String trial) {
        return progress.getOrDefault(trial, 0);
    }

    /** The trials cleared this run, in the order cleared. */
    public Set<String> done() {
        return Collections.unmodifiableSet(done);
    }

    public boolean cleared(String trial) {
        return done.contains(trial);
    }

    /** Every capstone ever taken, on any page. */
    public Set<String> capstones() {
        return Collections.unmodifiableSet(capstones);
    }

    public Map<String, Integer> counters() {
        return Collections.unmodifiableMap(counters);
    }

    public int counter(String key) {
        return counters.getOrDefault(key, 0);
    }

    /** Adds to a tally; returns the new count. */
    public int count(String key, int by) {
        int to = (int) Math.min(Integer.MAX_VALUE / 2, (long) counter(key) + by);
        counters.put(key, to);
        // Keep the book small: past 64 tallies, the smallest go.
        if (counters.size() > 64) {
            String least = null;
            for (Map.Entry<String, Integer> e : counters.entrySet()) if (least == null || e.getValue() < counters.get(least)) least = e.getKey();
            counters.remove(least);
        }
        return to;
    }

    /** Kept Crowns borrowed this run (Unbound), in the order chosen. */
    public List<String> borrowed() {
        return Collections.unmodifiableList(borrowed);
    }

    /** The Echo lent for this run by Every Page, or "". */
    public String lent() {
        return lent;
    }

    public void lend(String echo) {
        lent = echo == null ? "" : echo;
    }

    public String bond() {
        return bond;
    }

    public void bond(String id) {
        bond = id == null ? "" : id;
    }

    void borrow(String id, boolean on) {
        if (on && !borrowed.contains(id)) borrowed.add(id);
        if (!on) borrowed.remove(id);
    }

    void take(String id, boolean capstone) {
        if (!taken.contains(id)) taken.add(id);
        if (capstone) capstones.add(id);
    }

    void advance(String trial, int to) {
        if (to <= 0) progress.remove(trial);
        else progress.put(trial, to);
    }

    void clear(String trial) {
        progress.remove(trial);
        done.add(trial);
    }

    /** A fresh page: a fresh Ascendancy (the capstones remembered). */
    public void newRun() {
        taken.clear();
        progress.clear();
        done.clear();
        counters.clear();
        borrowed.clear();
        lent = "";
        bond = "";
    }

    /** Blank again (the test command). */
    public void clear() {
        newRun();
        capstones.clear();
    }

    /** Loads a book back (from a save). */
    public void restore(List<String> took, Map<String, Integer> along, Set<String> cleared, Set<String> kept) {
        restore(took, along, cleared, kept, Map.of());
    }

    public void restore(List<String> took, Map<String, Integer> along, Set<String> cleared, Set<String> kept, Map<String, Integer> tallies) {
        restore(took, along, cleared, kept, tallies, List.of(), "");
    }

    public void restore(List<String> took, Map<String, Integer> along, Set<String> cleared, Set<String> kept, Map<String, Integer> tallies,
                        List<String> borrowing, String lentEcho) {
        clear();
        for (String id : borrowing) if (!borrowed.contains(id)) borrowed.add(id);
        lent = lentEcho == null ? "" : lentEcho;
        counters.putAll(tallies);
        for (String t : took) if (!taken.contains(t)) taken.add(t);
        along.forEach((k, v) -> { if (v > 0) progress.put(k, v); });
        done.addAll(cleared);
        progress.keySet().removeAll(done);
        capstones.addAll(kept);
    }

    public void copyFrom(AscendBook o) {
        restore(o.taken, o.progress, o.done, o.capstones, o.counters, o.borrowed, o.lent);
        bond = o.bond;
    }
}
