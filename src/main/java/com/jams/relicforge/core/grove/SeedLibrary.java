package com.jams.relicforge.core.grove;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * A Grove relic's seed library, kept on the relic stack: the seeds it has gathered and bred, which one it plants next,
 * and how many crossings it has made (the salt that makes each cross come out new). Immutable; every change returns a
 * new library, never past its capacity.
 *
 * @param seeds    in the order they were added
 * @param selected the index of the seed planted next
 * @param crosses  crossings made so far
 */
public record SeedLibrary(List<Seed> seeds, int selected, int crosses) {
    public static final SeedLibrary EMPTY = new SeedLibrary(List.of(), 0, 0);

    public SeedLibrary {
        seeds = List.copyOf(seeds);
        selected = seeds.isEmpty() ? 0 : Math.max(0, Math.min(seeds.size() - 1, selected));
        crosses = Math.max(0, crosses);
    }

    /**
     * What a new relic's library starts with: two of the green world's seeds, picked by the relic's seed (a verdant
     * relic always has the thorn among them).
     */
    public static SeedLibrary starting(long relicSeed, boolean verdant) {
        SeededRandom rng = new SeededRandom(relicSeed).fork("grove:start");
        List<Species> green = new ArrayList<>(Species.GREEN);
        Species first = verdant ? Species.THORN : rng.fork("first").pick(green);
        green.remove(first);
        Species second = rng.fork("second").pick(green);
        return new SeedLibrary(List.of(Seed.wild(first.id()), Seed.wild(second.id())), 0, 0);
    }

    public boolean empty() {
        return seeds.isEmpty();
    }

    /** The seed planted next, or null with none. */
    public Seed next() {
        return seeds.isEmpty() ? null : seeds.get(selected);
    }

    public boolean hasSpecies(String species) {
        for (Seed s : seeds) if (s.species().equals(species) && !s.grafted()) return true;
        return false;
    }

    public boolean has(Seed seed) {
        for (Seed s : seeds) if (s.same(seed)) return true;
        return false;
    }

    /** With {@code seed} added (and picked, if {@code pick}), unless it's already kept or the library is full. */
    public SeedLibrary with(Seed seed, int capacity, boolean pick) {
        if (has(seed) || seeds.size() >= capacity) return this;
        List<Seed> s = new ArrayList<>(seeds);
        s.add(seed);
        return new SeedLibrary(s, pick ? s.size() - 1 : selected, crosses);
    }

    public SeedLibrary without(int index) {
        if (index < 0 || index >= seeds.size()) return this;
        List<Seed> s = new ArrayList<>(seeds);
        s.remove(index);
        int sel = selected > index ? selected - 1 : selected;
        return new SeedLibrary(s, sel, crosses);
    }

    public SeedLibrary picking(int index) {
        return index < 0 || index >= seeds.size() ? this : new SeedLibrary(seeds, index, crosses);
    }

    /**
     * Seeds {@code a} and {@code b} crossed: the child joins the library and is picked, and the count of crossings goes
     * up. Unchanged if either index is out of range, they're the same seed, the child is already kept or there's no room.
     */
    public SeedLibrary crossing(int a, int b, int capacity) {
        if (a < 0 || b < 0 || a >= seeds.size() || b >= seeds.size() || a == b || seeds.size() >= capacity) return this;
        Seed child = Crossing.cross(seeds.get(a), seeds.get(b), crosses);
        if (has(child)) return this;
        List<Seed> s = new ArrayList<>(seeds);
        s.add(child);
        return new SeedLibrary(s, s.size() - 1, crosses + 1);
    }

    /** Compact text for the relic stack: {@code selected#crosses#seed;seed;...}. */
    public String encode() {
        StringBuilder b = new StringBuilder().append(selected).append('#').append(crosses).append('#');
        for (int i = 0; i < seeds.size(); i++) b.append(i > 0 ? ";" : "").append(seeds.get(i).encode());
        return b.toString();
    }

    /** A library from {@link #encode}; seeds it can't read are dropped, and anything unreadable is empty. */
    public static SeedLibrary decode(String text) {
        if (text == null || text.isEmpty()) return EMPTY;
        String[] p = text.split("#", 3);
        if (p.length != 3) return EMPTY;
        try {
            List<Seed> seeds = new ArrayList<>();
            if (!p[2].isEmpty()) for (String s : p[2].split(";")) {
                Seed seed = Seed.decode(s);
                if (seed != null) seeds.add(seed);
            }
            return new SeedLibrary(seeds, Integer.parseInt(p[0]), Integer.parseInt(p[1]));
        } catch (NumberFormatException e) {
            return EMPTY;
        }
    }
}
