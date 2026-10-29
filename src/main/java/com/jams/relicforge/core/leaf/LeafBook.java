package com.jams.relicforge.core.leaf;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A player's New Leaf pages (kept with their Assimilation, carried through death): how many pages they have turned,
 * the Path they walk now, the Echoes they carry, every page turned over, and what this run has leaned toward (which
 * weights the next page's Echoes).
 */
public final class LeafBook {
    /** A page turned over: its number, the Path chosen for the run after it, the Echo taken, Paragon banked, the day. */
    public record Page(int number, Path path, Echo echo, int paragon, long day) {}

    private Path path;
    private final List<Echo> echoes = new ArrayList<>();
    private final List<Page> pages = new ArrayList<>();
    private final int[] tally = new int[Echo.Family.values().length];
    /** The Margin (the depth pass): opened by the first page, kept through every page after. */
    private final com.jams.relicforge.core.leaf.margin.MarginBook margin = new com.jams.relicforge.core.leaf.margin.MarginBook();
    /** This run's Ascendancy (the depth pass, step 5): started over by every page. */
    private final com.jams.relicforge.core.leaf.ascend.AscendBook ascend = new com.jams.relicforge.core.leaf.ascend.AscendBook();

    public int leaves() {
        return pages.size();
    }

    /** The Path walked now; null before the first page. */
    public Path path() {
        return path;
    }

    /** Whether this run walks {@code p}. */
    public boolean walks(Path p) {
        return path == p;
    }

    public List<Echo> echoes() {
        return List.copyOf(echoes);
    }

    public boolean has(Echo e) {
        // Unbound's Every Page lends one for the run.
        return echoes.contains(e) || (e != null && path == Path.UNBOUND && ascend.has("every_page") && e.id().equals(ascend.lent()));
    }

    public List<Page> pages() {
        return List.copyOf(pages);
    }

    /** Every Path walked so far, the current one included. */
    public Set<Path> walked() {
        Set<Path> s = EnumSet.noneOf(Path.class);
        for (Page p : pages) s.add(p.path());
        return s;
    }

    public com.jams.relicforge.core.leaf.margin.MarginBook margin() {
        margin.extraKeystones(com.jams.relicforge.core.leaf.ascend.Ascends.extraKeystones(path, ascend));
        return margin;
    }

    public com.jams.relicforge.core.leaf.ascend.AscendBook ascend() {
        return ascend;
    }

    public int[] tally() {
        return tally.clone();
    }

    /** The run leaned {@code by} more toward {@code f}. */
    public void lean(Echo.Family f, int by) {
        if (f == null || by <= 0) return;
        tally[f.ordinal()] = (int) Math.min(Integer.MAX_VALUE / 2, (long) tally[f.ordinal()] + by);
    }

    /** Turns the page: the new Path, the Echo taken (null when none was offered), and a fresh tally. */
    public Page turn(Path chosen, Echo echo, int paragon, long day) {
        Page p = new Page(pages.size() + 1, chosen == null ? Path.UNBOUND : chosen, echo, paragon, day);
        pages.add(p);
        path = p.path();
        if (echo != null && !echoes.contains(echo)) echoes.add(echo);
        java.util.Arrays.fill(tally, 0);
        ascend.newRun();
        return p;
    }

    /** Loads a book back (from a save): pages in order; the current Path is the last page's. */
    public void restore(List<Page> saved, List<Echo> held, int[] leaned) {
        pages.clear();
        echoes.clear();
        pages.addAll(saved);
        for (Echo e : held) if (e != null && !echoes.contains(e)) echoes.add(e);
        path = pages.isEmpty() ? null : pages.get(pages.size() - 1).path();
        java.util.Arrays.fill(tally, 0);
        if (leaned != null) for (int i = 0; i < tally.length && i < leaned.length; i++) tally[i] = Math.max(0, leaned[i]);
    }

    /** Blank again (the test command). */
    public void clear() {
        restore(List.of(), List.of(), null);
        margin.clear();
        ascend.clear();
    }

    public void copyFrom(LeafBook o) {
        restore(o.pages, o.echoes, o.tally);
        margin.copyFrom(o.margin);
        ascend.copyFrom(o.ascend);
    }
}
