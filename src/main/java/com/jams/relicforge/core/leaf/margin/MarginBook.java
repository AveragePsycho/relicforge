package com.jams.relicforge.core.leaf.margin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A player's Margin (kept with their New Leaf pages, through death and every page turn): the Incipits they have
 * opened, the places they have written in the order they wrote them (their plan: as they level, it inks in from the
 * first), the choice made at each Hand, and when they last had a free Erasure. Rules in {@link Margins}.
 *
 * <p>Places written away from a Ledger board are pencil: they wait in the plan unlit until the next board inks them
 * in, and can be rubbed out for nothing. Each inked place remembers the page it was inked on, so it keeps that page's
 * Path ink.
 */
public final class MarginBook {
    private final List<Integer> incipits = new ArrayList<>();
    private final List<String> plan = new ArrayList<>();
    private final Map<String, Integer> hands = new LinkedHashMap<>();
    private final Map<String, String> sockets = new LinkedHashMap<>();
    private final Set<String> pencil = new LinkedHashSet<>();
    private final Map<String, Integer> inkedOn = new LinkedHashMap<>();
    private long freeEraseDay = Long.MIN_VALUE;

    /** The sectors whose Incipits are open (6 is the Gutter), in the order opened. */
    public List<Integer> incipits() {
        return Collections.unmodifiableList(incipits);
    }

    public boolean opened(int sector) {
        return incipits.contains(sector);
    }

    /** Every place written, in the order written. */
    public List<String> plan() {
        return Collections.unmodifiableList(plan);
    }

    public boolean planned(String key) {
        return plan.contains(key);
    }

    /** The choice made at a Hand (0-2), or -1. */
    public int hand(String key) {
        return hands.getOrDefault(key, -1);
    }

    public Map<String, Integer> hands() {
        return Collections.unmodifiableMap(hands);
    }

    /** What sits in a Well or Binding (an item's saved form, kept as text), by the socket's key. */
    public Map<String, String> sockets() {
        return Collections.unmodifiableMap(sockets);
    }

    /** The places written in pencil (away from a board), not yet inked. */
    public Set<String> pencil() {
        return Collections.unmodifiableSet(pencil);
    }

    public boolean pencilled(String key) {
        return pencil.contains(key);
    }

    /** The page an inked place was inked on (0: not known yet), for its Path's ink. */
    public int inkedOn(String key) {
        return inkedOn.getOrDefault(key, 0);
    }

    public Map<String, Integer> inkedOnAll() {
        return Collections.unmodifiableMap(inkedOn);
    }

    public long freeEraseDay() {
        return freeEraseDay;
    }

    /** Rubrics and Seals held past the page's cap (Unbound's Unwritten); set from the run, never saved. */
    private int extraKeystones;

    public int extraKeystones() {
        return extraKeystones;
    }

    public void extraKeystones(int n) {
        extraKeystones = Math.max(0, n);
    }

    void open(int sector) {
        if (!incipits.contains(sector)) incipits.add(sector);
    }

    void write(String key) {
        if (!plan.contains(key)) plan.add(key);
    }

    void replan(List<String> order) {
        plan.clear();
        plan.addAll(order);
        pencil.retainAll(plan);
        inkedOn.keySet().retainAll(plan);
    }

    void pencil(String key) {
        pencil.add(key);
    }

    /** Inks in every pencilled place, each remembering {@code page}. */
    void inkIn(int page) {
        pencil.clear();
        for (String k : plan) inkedOn.putIfAbsent(k, page);
    }

    void choose(String hand, int choice) {
        if (choice < 0) hands.remove(hand);
        else hands.put(hand, choice);
    }

    void usedFreeErase(long day) {
        freeEraseDay = day;
    }

    public void socket(String key, String item) {
        if (item == null || item.isEmpty()) sockets.remove(key);
        else sockets.put(key, item);
    }

    /** Blank again (the test command). */
    public void clear() {
        incipits.clear();
        plan.clear();
        hands.clear();
        sockets.clear();
        pencil.clear();
        inkedOn.clear();
        freeEraseDay = Long.MIN_VALUE;
    }

    /** Loads a book back (from a save); places the web no longer has are dropped, and the plan is kept joined up. */
    public void restore(List<Integer> opened, List<String> written, Map<String, Integer> chosen, Map<String, String> socketed, long eraseDay) {
        restore(opened, written, chosen, socketed, eraseDay, Set.of(), Map.of());
    }

    /** As above, with the pencilled places and the page each inked place was inked on. */
    public void restore(List<Integer> opened, List<String> written, Map<String, Integer> chosen, Map<String, String> socketed, long eraseDay,
                        Set<String> pencilled, Map<String, Integer> inked) {
        clear();
        for (int s : opened) if (s >= 0 && s <= 6) open(s);
        MarginWeb web = MarginWeb.standard();
        // Sockets first: a stone can loosen where the plan may run (Stray Thread, Way Around).
        sockets.putAll(socketed);
        List<String> keep = new ArrayList<>();
        for (String k : written) if (web.node(k) != null && !keep.contains(k)) keep.add(k);
        plan.addAll(Margins.joinedOrder(web, this, keep));
        for (Map.Entry<String, Integer> e : chosen.entrySet()) if (web.node(e.getKey()) != null) hands.put(e.getKey(), e.getValue());
        for (String k : pencilled) if (plan.contains(k)) pencil.add(k);
        for (Map.Entry<String, Integer> e : inked.entrySet()) if (plan.contains(e.getKey())) inkedOn.put(e.getKey(), e.getValue());
        freeEraseDay = eraseDay;
    }

    public void copyFrom(MarginBook o) {
        restore(o.incipits, o.plan, o.hands, o.sockets, o.freeEraseDay, o.pencil, o.inkedOn);
    }
}
