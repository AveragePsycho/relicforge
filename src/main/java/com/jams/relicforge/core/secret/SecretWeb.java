package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/**
 * One world's secret (secrets design, "How a world rolls its secret"): its {@link Script}, about twelve seals, the 30-40
 * Facts they check, and each Fact's clues on their carriers. Rolled from the secret's seed and never saved whole: the
 * server rolls it again on load and keeps only what happened (which seals are open). Before it is used the offline
 * {@link #solve solver} walks it: every seal must open using Facts whose clues sit behind seals already open (or none),
 * and a roll that fails is rolled again.
 *
 * <p>A clue shows its Fact's line with one slice of the tokens hidden (token t is hidden from clue {@code slice} when
 * {@code t % clues == slice}), so any two clues of a Fact together show all of it and one alone never does (S5 A,
 * "three clues, two needed"). Pure.
 */
public final class SecretWeb {
    /** Seals a world rolls; the Facts it should come to. */
    public static final int SEALS = 12, MIN_FACTS = 30, MAX_FACTS = 40;
    /** Odds a clue of a later seal's Fact sits behind an earlier seal; odds a Fact's clues need another Fact read first. */
    static final double BEHIND = 0.25, CHAINED = 0.2;

    /** A seal: what it is, where it comes in the order the solver opens them, the Facts it checks. */
    public record Seal(int id, SealKind kind, int[] facts) {}

    /** A Fact: its template, the seal that checks it, its line of tokens, its clues. */
    public record Fact(int id, FactKind kind, int seal, int[] line, int[] clues) {}

    /**
     * A clue: the Fact it gives away part of, which slice it hides, what it rides on, the seal it sits behind (-1 none)
     * and the Fact it only makes sense with (-1 none).
     */
    public record Clue(int id, int fact, int slice, Carrier carrier, int behind, int needs) {}

    public final long seed;
    public final Tuning tuning;
    public final Script script;
    public final List<Seal> seals;
    public final List<Fact> facts;
    public final List<Clue> clues;
    /** How many rolls failed the solver before this one. */
    public final int rerolls;

    private SecretWeb(long seed, Tuning tuning, Script script, List<Seal> seals, List<Fact> facts, List<Clue> clues, int rerolls) {
        this.seed = seed;
        this.tuning = tuning;
        this.script = script;
        this.seals = List.copyOf(seals);
        this.facts = List.copyOf(facts);
        this.clues = List.copyOf(clues);
        this.rerolls = rerolls;
    }

    /** The secret for {@code seed}: the first roll the solver passes. */
    public static SecretWeb roll(long seed, Tuning tuning) {
        Script script = Script.roll(Seeds.combine(seed, Seeds.ofString("script")));
        for (int attempt = 0; attempt < 256; attempt++) {
            SecretWeb w = tryRoll(seed, tuning, script, attempt);
            if (w.valid()) return w.withCells().withVaults(com.jams.relicforge.core.withheld.Suite.BUILT);
        }
        throw new IllegalStateException("no solvable secret for seed " + seed);
    }

    private static SecretWeb tryRoll(long seed, Tuning tuning, Script script, int attempt) {
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, Seeds.ofString("web")), attempt));
        // The seals: the main path and the Off-Plan door always, the rest picked.
        List<SealKind> picked = new ArrayList<>(List.of(SealKind.RESEARCH_DOOR, SealKind.OFF_PLAN_DOOR, SealKind.BREACH_WORD, SealKind.ARCHIVIST_NAME));
        List<SealKind> pool = new ArrayList<>();
        for (SealKind k : SealKind.values()) {
            int have = Collections.frequency(picked, k);
            for (int i = have; i < k.most; i++) pool.add(k);
        }
        while (picked.size() < SEALS && !pool.isEmpty()) picked.add(pool.remove(r.nextInt(pool.size())));
        // Order: shuffled, then by layer (stable), the Breach before the Archivist.
        for (int i = picked.size() - 1; i > 0; i--) Collections.swap(picked, i, r.nextInt(i + 1));
        List<SealKind> order = new ArrayList<>(picked);
        order.sort((a, b) -> Integer.compare(a.layer, b.layer));
        int bi = order.indexOf(SealKind.BREACH_WORD), ai = order.indexOf(SealKind.ARCHIVIST_NAME);
        if (bi > ai) Collections.swap(order, bi, ai);

        // How many Facts each seal checks, nudged into MIN_FACTS..MAX_FACTS.
        int[] count = new int[order.size()];
        int total = 0;
        for (int i = 0; i < order.size(); i++) {
            SealKind k = order.get(i);
            count[i] = k.minFacts + r.nextInt(k.maxFacts - k.minFacts + 1);
            total += count[i];
        }
        while (total < MIN_FACTS) {
            int i = r.nextInt(order.size());
            if (count[i] <= order.get(i).maxFacts) { count[i]++; total++; }
        }
        while (total > MAX_FACTS) {
            int i = r.nextInt(order.size());
            if (count[i] > order.get(i).minFacts) { count[i]--; total--; }
        }

        List<Seal> seals = new ArrayList<>();
        List<Fact> facts = new ArrayList<>();
        List<Clue> clues = new ArrayList<>();
        for (int s = 0; s < order.size(); s++) {
            SealKind k = order.get(s);
            int[] fs = new int[count[s]];
            for (int j = 0; j < count[s]; j++) {
                FactKind fk = k.facts[r.nextInt(k.facts.length)];
                int id = facts.size();
                fs[j] = id;
                // Its clues on different carriers (every template lists at least four, so with four clues or fewer they
                // are all different kinds).
                List<Carrier> cs = new ArrayList<>(Arrays.asList(fk.carriers));
                for (int i = cs.size() - 1; i > 0; i--) Collections.swap(cs, i, r.nextInt(i + 1));
                int needs = s > 0 && r.chance(CHAINED) ? r.nextInt(firstFactOf(seals)) : -1;
                int[] cl = new int[tuning.clues];
                for (int c = 0; c < tuning.clues; c++) {
                    int behind = -1;
                    if (s > 0 && r.chance(BEHIND)) {
                        int b = r.nextInt(s);
                        if (order.get(b).layer <= k.layer) behind = b;
                    }
                    cl[c] = clues.size();
                    clues.add(new Clue(clues.size(), id, c, cs.get(c % cs.size()), behind, needs));
                }
                facts.add(new Fact(id, fk, s, FactKind.lengthen(fk, fk.roll(r), Seeds.combine(seed, id)), cl));
            }
            seals.add(new Seal(s, k, fs));
        }
        return new SecretWeb(seed, tuning, script, seals, facts, clues, attempt);
    }

    /** The Containment cells' seals added after the roll (the Hive culture's), numbered after the rest. */
    public static final int CELLS = 1;
    /** Odds a cell Fact's clue lies on the Research Floor itself (behind the Staff Lift's seal). */
    static final double CELL_INSIDE = 0.5;

    /**
     * This web with the cells' seals on the end: their own random stream, so the seals before them, their Facts and clues
     * are exactly as before (live worlds keep their opened and answered numbers).
     */
    SecretWeb withCells() {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("cells")));
        List<Seal> ss = new ArrayList<>(seals);
        List<Fact> fs = new ArrayList<>(facts);
        List<Clue> cs = new ArrayList<>(clues);
        int research = -1;
        for (Seal s : seals) if (s.kind() == SealKind.RESEARCH_DOOR) research = s.id();
        SealKind k = SealKind.HIVE_CELL;
        int sid = ss.size(), n = k.minFacts + r.nextInt(k.maxFacts - k.minFacts + 1);
        int[] ids = new int[n];
        for (int j = 0; j < n; j++) {
            FactKind fk = k.facts[r.nextInt(k.facts.length)];
            int id = fs.size();
            ids[j] = id;
            List<Carrier> kinds = new ArrayList<>(Arrays.asList(fk.carriers));
            for (int i = kinds.size() - 1; i > 0; i--) Collections.swap(kinds, i, r.nextInt(i + 1));
            int[] cl = new int[tuning.clues];
            for (int c = 0; c < tuning.clues; c++) {
                // The last clue is never inside: a Fact must be workable from outside before the Staff Lift opens too.
                int behind = research >= 0 && c < tuning.clues - 1 && r.chance(CELL_INSIDE) ? research : -1;
                cl[c] = cs.size();
                cs.add(new Clue(cs.size(), id, c, kinds.get(c % kinds.size()), behind, -1));
            }
            fs.add(new Fact(id, fk, sid, FactKind.lengthen(fk, fk.roll(r), Seeds.combine(seed, id)), cl));
        }
        ss.add(new Seal(sid, k, ids));
        return new SecretWeb(seed, tuning, script, ss, fs, cs, rerolls);
    }

    /** Whether a seal is a Containment cell's (added after the roll). */
    public static boolean cell(SealKind k) {
        return k == SealKind.HIVE_CELL;
    }

    /** Whether a seal is a Withheld Index Vault's (added after the roll and the cells). */
    public static boolean vault(SealKind k) {
        return com.jams.relicforge.core.withheld.Suite.ofSeal(k) != null;
    }

    /** Whether a seal joins after the roll: a cell's or a Vault's. */
    public static boolean appended(SealKind k) {
        return cell(k) || vault(k);
    }

    /**
     * This web with the built Vaults' seals on the end (the Withheld Index, Jams 2026-11-05). Each Vault rolls from a
     * random stream of its own, so the seals before it and every other Vault keep their Facts as Vaults are added. Its
     * first Fact is its lead: where the Vault stands ({@link FactKind#WAY}, framed for its dimension) or, for a Backrooms
     * Vault, its thin wall's level and side. None of a Vault's clues sits behind a seal: a Vault is found from outside.
     */
    public SecretWeb withVaults(java.util.Set<com.jams.relicforge.core.withheld.Suite> built) {
        if (built.isEmpty()) return this;
        List<Seal> ss = new ArrayList<>(seals);
        List<Fact> fs = new ArrayList<>(facts);
        List<Clue> cs = new ArrayList<>(clues);
        for (com.jams.relicforge.core.withheld.Suite v : com.jams.relicforge.core.withheld.Suite.values()) {
            if (!built.contains(v)) continue;
            SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("vault:" + v.id)));
            SealKind k = v.seal;
            int sid = ss.size(), n = k.minFacts + r.nextInt(k.maxFacts - k.minFacts + 1);
            int[] ids = new int[n];
            for (int j = 0; j < n; j++) {
                FactKind fk = j == 0 ? k.facts[0] : k.facts[1 + r.nextInt(k.facts.length - 1)];
                int id = fs.size();
                ids[j] = id;
                int[] line = fk.roll(r);
                if (fk == FactKind.WAY) line = way(v, line, r);
                List<Carrier> kinds = new ArrayList<>(Arrays.asList(fk.carriers));
                for (int i = kinds.size() - 1; i > 0; i--) Collections.swap(kinds, i, r.nextInt(i + 1));
                int[] cl = new int[tuning.clues];
                for (int c = 0; c < tuning.clues; c++) {
                    cl[c] = cs.size();
                    cs.add(new Clue(cs.size(), id, c, kinds.get(c % kinds.size()), -1, -1));
                }
                fs.add(new Fact(id, fk, sid, FactKind.lengthen(fk, line, Seeds.combine(seed, id)), cl));
            }
            ss.add(new Seal(sid, k, ids));
        }
        return new SecretWeb(seed, tuning, script, ss, fs, cs, rerolls);
    }

    /** A Vault's way line: its frame, then a bearing and a distance no nearer than the suite allows. */
    static int[] way(com.jams.relicforge.core.withheld.Suite v, int[] rolled, SeededRandom r) {
        int[] out = new int[v.frame.size() + 3];
        for (int i = 0; i < v.frame.size(); i++) out[i] = v.frame.get(i).ordinal();
        int b = v.frame.size();
        out[b] = rolled[0];
        int nearest = Math.max(1, Math.min(4, v.nearest)), farthest = Math.max(nearest, Math.min(4, v.farthest));
        out[b + 1] = Word.digit(nearest + r.nextInt(farthest + 1 - nearest)).ordinal();
        out[b + 2] = rolled[2];
        return out;
    }

    /** How many Facts the seals so far check (all of them earlier than the next seal's). */
    private static int firstFactOf(List<Seal> seals) {
        int n = 0;
        for (Seal s : seals) n += s.facts().length;
        return Math.max(1, n);
    }

    /** What the solver found: the wave each seal opens in (-1 never), each Fact's wave (-1 never). */
    public record Solve(int[] sealWave, int[] factWave) {
        public boolean all() {
            for (int w : sealWave) if (w < 0) return false;
            return true;
        }
    }

    /**
     * Walks the web the way players would: each wave, a Fact is known once {@link Tuning#NEEDED} of its clues can be
     * reached (not behind a shut seal) and read (the Fact they need already known); a seal opens once all its Facts are.
     */
    public Solve solve() {
        int[] sw = new int[seals.size()], fw = new int[facts.size()];
        Arrays.fill(sw, -1);
        Arrays.fill(fw, -1);
        for (int wave = 0; ; wave++) {
            boolean changed = false;
            for (Fact f : facts) {
                if (fw[f.id()] >= 0) continue;
                int usable = 0;
                for (int c : f.clues()) {
                    Clue cl = clues.get(c);
                    boolean reach = cl.behind() < 0 || sw[cl.behind()] >= 0 && sw[cl.behind()] < wave;
                    boolean read = cl.needs() < 0 || fw[cl.needs()] >= 0 && fw[cl.needs()] < wave;
                    if (reach && read) usable++;
                }
                if (usable >= Tuning.NEEDED) { fw[f.id()] = wave; changed = true; }
            }
            for (Seal s : seals) {
                if (sw[s.id()] >= 0) continue;
                boolean ok = true;
                for (int f : s.facts()) ok &= fw[f] >= 0;
                if (ok) { sw[s.id()] = wave; changed = true; }
            }
            if (!changed) break;
        }
        return new Solve(sw, fw);
    }

    /** Solvable, the right size, every Fact on two kinds of carrier or more, the main path in its order. */
    public boolean valid() {
        int cellSeals = 0, cellFacts = 0;
        for (Seal seal : seals) if (appended(seal.kind())) { cellSeals++; cellFacts += seal.facts().length; }
        int base = facts.size() - cellFacts;
        if (seals.size() - cellSeals != SEALS || base < MIN_FACTS || base > MAX_FACTS) return false;
        for (Fact f : facts) {
            EnumSet<Carrier> kinds = EnumSet.noneOf(Carrier.class);
            for (int c : f.clues()) kinds.add(clues.get(c).carrier());
            if (kinds.size() < Math.min(2, f.clues().length)) return false;
        }
        Solve s = solve();
        if (!s.all()) return false;
        int research = -1, breach = -1, archivist = -1;
        for (Seal seal : seals) {
            if (seal.kind() == SealKind.RESEARCH_DOOR) research = s.sealWave()[seal.id()];
            if (seal.kind() == SealKind.BREACH_WORD) breach = s.sealWave()[seal.id()];
            if (seal.kind() == SealKind.ARCHIVIST_NAME) archivist = s.sealWave()[seal.id()];
        }
        return research <= breach && breach <= archivist;
    }

    /** Whether token {@code t} of clue {@code c}'s Fact shows on that clue. */
    public boolean shows(Clue c, int t) {
        return Math.floorMod(t, tuning.clues) != c.slice();
    }

    /** Clue {@code c} as written: its Fact's line in glyphs, -1 where a token is hidden from it. */
    public int[] glyphs(Clue c) {
        Fact f = facts.get(c.fact());
        int[] line = f.line();
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int t = 0; t < line.length; t++) if (!f.kind().silent(t)) out.add(shows(c, t) ? FactKind.glyph(script, line[t]) : -1);
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** A Fact's whole line as a carrier writes it, in glyphs: its silent tokens left out (audit rf675). */
    public int[] written(Fact f) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int t = 0; t < f.line().length; t++) if (!f.kind().silent(t)) out.add(FactKind.glyph(script, f.line()[t]));
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** A Fact's line in English, for the admin readout. */
    public static String english(int[] line) {
        StringBuilder b = new StringBuilder();
        for (int t : line) {
            if (b.length() > 0) b.append(' ');
            b.append(FactKind.english(t));
        }
        return b.toString();
    }

    /** The whole roll, one line per seal and Fact, for /relicforge secrets (admins only; never sent to players). */
    public List<String> describe() {
        List<String> out = new ArrayList<>();
        Solve s = solve();
        for (Seal seal : seals) {
            out.add("seal " + seal.id() + " " + seal.kind().name().toLowerCase() + " (layer " + seal.kind().layer
                    + (seal.kind().main ? ", main" : "") + ", wave " + s.sealWave()[seal.id()] + ")");
            for (int f : seal.facts()) {
                Fact fact = facts.get(f);
                StringBuilder b = new StringBuilder("  fact " + f + " " + fact.kind().name().toLowerCase() + ": " + english(fact.line()) + " [");
                for (int c : fact.clues()) {
                    Clue cl = clues.get(c);
                    b.append(" #").append(c).append(' ').append(cl.carrier().name().toLowerCase());
                    if (cl.behind() >= 0) b.append(" behind ").append(cl.behind());
                    if (cl.needs() >= 0) b.append(" needs ").append(cl.needs());
                }
                out.add(b.append(" ]").toString());
            }
        }
        return out;
    }
}
