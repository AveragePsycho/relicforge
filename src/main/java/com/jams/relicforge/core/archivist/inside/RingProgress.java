package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;

import java.util.HashMap;
import java.util.Map;

/**
 * Where the server stands in a ring (ring one by default; ring two, the Stacks, with its own counts) (I9A, I11A): doors opened, batteries' charge, spawners cleansed, great eyes
 * opened, Font left in each well, the spoke inward, and what the Archivist's cells have learned of how they're hurt
 * (I5A). Kept for everyone (progress is the server's), fought back by the Blight: open doors reseal unless powered,
 * batteries drain unless topped up. Pure; the server's saved data wraps it and the tests drive it.
 */
public final class RingProgress {
    static final int D = RingPlan.DISTRICTS;
    /** Per district: batteries, spawners (ring two's copying desks), wells. */
    public final int BATTERIES, SPAWNERS, WELLS;

    public final boolean[] doorOpen = new boolean[D];
    public final long[] doorOpenedAt = new long[D];
    public final double[] doorPoured = new double[D];
    public final double[] battery;
    public final boolean[] spawnerClean;
    public final double[] spawnerPoured;
    public final boolean[] eyeOpen = new boolean[D];
    public final double[] eyePoured = new double[D];
    public final double[] well;
    /** Ring two's index stones: Font poured, and lit (it shows the way to its district's great eye). */
    public final double[] indexPoured = new double[D];
    public final boolean[] indexLit = new boolean[D];
    /** Ring three's seal gates (G3A): Font poured into each, and opened (they stay open), {@link ScriptoriumPlan#GATES} a district. */
    public final double[] gatePoured = new double[D * ScriptoriumPlan.GATES];
    public final boolean[] gateOpen = new boolean[D * ScriptoriumPlan.GATES];
    public boolean spokeOpen;
    /** The ring's guardian hasn't fallen yet: the spoke stays shut however many batteries burn (GuardianState). */
    public boolean held;
    /** Whether the spoke also wants every great eye open (ring three's, T7A), not only its batteries lit at once. */
    public boolean eyesToo;
    /** Damage the cells have taken by type, decaying: what they've learned to shrug off. */
    public final Map<String, Double> learned = new HashMap<>();

    /** Ring one. */
    public RingProgress() {
        this(RingPlan.BATTERY_COUNT, RingPlan.SPAWNER_COUNT, RingPlan.WELL_COUNT);
    }

    public RingProgress(int batteries, int spawners, int wells) {
        BATTERIES = batteries;
        SPAWNERS = spawners;
        WELLS = wells;
        battery = new double[D * batteries];
        spawnerClean = new boolean[D * spawners];
        spawnerPoured = new double[D * spawners];
        well = new double[D * wells];
        java.util.Arrays.fill(well, InsideRules.WELL);
    }

    /** Ring two's. */
    public static RingProgress stacks() {
        return new RingProgress(StacksPlan.BATTERY_COUNT, StacksPlan.DESK_COUNT, StacksPlan.WELL_COUNT);
    }

    /** Ring three's (the Scriptorium): inkwells, quill racks, wells; its seals kept as index stones; its spoke wants the eyes too. */
    public static RingProgress scriptorium() {
        RingProgress p = new RingProgress(ScriptoriumPlan.INKWELLS, ScriptoriumPlan.RACKS, ScriptoriumPlan.WELLS);
        p.eyesToo = true;
        return p;
    }

    /** An empty copy with the same counts. */
    public RingProgress fresh() {
        RingProgress p = new RingProgress(BATTERIES, SPAWNERS, WELLS);
        p.eyesToo = eyesToo;
        return p;
    }

    /** Whether the spoke opens now: enough batteries lit at once for {@code inside} people (and every eye, where it wants them). */
    public boolean spokeReady(int inside) {
        return !held && lit() >= InsideRules.spokeNeeds(inside, battery.length) && (!eyesToo || eyesOpen() == D);
    }

    /** What a pour did. */
    public enum Outcome { NOTHING, POURED, OPENED, CLEANSED, LIT, EYE_OPENED, NOT_YET, FULL, INDEX_LIT }

    public record Poured(double used, Outcome outcome) {}

    /** Pours up to {@code amount} of share into {@code f} at tick {@code now}. */
    public Poured pour(Feature f, double amount, long now) {
        if (amount <= 0) return new Poured(0, Outcome.NOTHING);
        int d = f.district();
        switch (f.kind()) {
            case DOOR -> {
                if (doorOpen[d]) return new Poured(0, Outcome.FULL);
                double used = Math.min(amount, InsideRules.DOOR - doorPoured[d]);
                doorPoured[d] += used;
                if (doorPoured[d] >= InsideRules.DOOR - 1e-9) {
                    open(d, now);
                    return new Poured(used, Outcome.OPENED);
                }
                return new Poured(used, Outcome.POURED);
            }
            case BATTERY -> {
                int i = d * BATTERIES + f.index();
                if (battery[i] >= 1 - 1e-9) return new Poured(0, Outcome.FULL);
                double room = (1 - battery[i]) / InsideRules.CHARGE_PER_SHARE;
                double used = Math.min(amount, room);
                boolean was = battery[i] >= InsideRules.LIT;
                battery[i] = Math.min(1, battery[i] + used * InsideRules.CHARGE_PER_SHARE);
                return new Poured(used, !was && battery[i] >= InsideRules.LIT ? Outcome.LIT : Outcome.POURED);
            }
            case SPAWNER -> {
                int i = d * SPAWNERS + f.index();
                if (spawnerClean[i]) return new Poured(0, Outcome.FULL);
                double used = Math.min(amount, InsideRules.SPAWNER - spawnerPoured[i]);
                spawnerPoured[i] += used;
                if (spawnerPoured[i] >= InsideRules.SPAWNER - 1e-9) {
                    spawnerClean[i] = true;
                    return new Poured(used, Outcome.CLEANSED);
                }
                return new Poured(used, Outcome.POURED);
            }
            case SOCKET -> {
                if (eyeOpen[d]) return new Poured(0, Outcome.FULL);
                // the great eye takes Font only once its district is won: both spawners cleansed, its batteries lit
                if (!eyeReady(d)) return new Poured(0, Outcome.NOT_YET);
                double used = Math.min(amount, InsideRules.EYE - eyePoured[d]);
                eyePoured[d] += used;
                if (eyePoured[d] >= InsideRules.EYE - 1e-9) {
                    eyeOpen[d] = true;
                    return new Poured(used, Outcome.EYE_OPENED);
                }
                return new Poured(used, Outcome.POURED);
            }
            case INDEX -> {
                if (indexLit[d]) return new Poured(0, Outcome.FULL);
                double used = Math.min(amount, InsideRules.INDEX - indexPoured[d]);
                indexPoured[d] += used;
                if (indexPoured[d] >= InsideRules.INDEX - 1e-9) {
                    indexLit[d] = true;
                    return new Poured(used, Outcome.INDEX_LIT);
                }
                return new Poured(used, Outcome.POURED);
            }
            default -> {
                return new Poured(0, Outcome.NOTHING);
            }
        }
    }

    /** Pours up to {@code amount} into ring three's seal gate (d, i): OPENED once it has taken {@link ScriptoriumPlan#GATE}. */
    public Poured pourGate(int d, int i, double amount) {
        int k = d * ScriptoriumPlan.GATES + i;
        if (amount <= 0) return new Poured(0, Outcome.NOTHING);
        if (gateOpen[k]) return new Poured(0, Outcome.FULL);
        double used = Math.min(amount, ScriptoriumPlan.GATE - gatePoured[k]);
        gatePoured[k] += used;
        if (gatePoured[k] >= ScriptoriumPlan.GATE - 1e-9) {
            gateOpen[k] = true;
            return new Poured(used, Outcome.OPENED);
        }
        return new Poured(used, Outcome.POURED);
    }

    public boolean gateOpen(int d, int i) {
        return gateOpen[d * ScriptoriumPlan.GATES + i];
    }

    public void open(int d, long now) {
        doorOpen[d] = true;
        doorOpenedAt[d] = now;
        doorPoured[d] = 0;
    }

    public void seal(int d) {
        doorOpen[d] = false;
        doorPoured[d] = 0;
    }

    /** Whether district d's great eye will take Font now. */
    public boolean eyeReady(int d) {
        for (int i = 0; i < SPAWNERS; i++) if (!spawnerClean[d * SPAWNERS + i]) return false;
        for (int i = 0; i < BATTERIES; i++) if (battery[d * BATTERIES + i] < InsideRules.LIT) return false;
        return true;
    }

    /**
     * Whether ring one's district d has its rift's light bridge up: the battery before the rift or the one after it lit
     * (with no battery before it, its open door holds the bridge up). False where the district rolled no rift.
     */
    public boolean bridge(int d) {
        FleshPlan.District m = FleshPlan.of(d);
        if (m.rift == null) return false;
        double before = m.bridgeBefore < 0 ? (doorOpen[d] ? 1 : 0) : battery(d, m.bridgeBefore);
        double after = m.bridgeAfter < 0 ? 0 : battery(d, m.bridgeAfter);
        return InsideRules.bridge(before, after);
    }

    public boolean districtClean(int d) {
        for (int i = 0; i < SPAWNERS; i++) if (!spawnerClean[d * SPAWNERS + i]) return false;
        return true;
    }

    public double battery(int d, int i) {
        return battery[d * BATTERIES + i];
    }

    public boolean spawnerClean(int d, int i) {
        return spawnerClean[d * SPAWNERS + i];
    }

    public double well(int d, int i) {
        return well[d * WELLS + i];
    }

    public int lit() {
        int n = 0;
        for (double b : battery) if (b >= InsideRules.LIT) n++;
        return n;
    }

    public int eyesOpen() {
        int n = 0;
        for (boolean b : eyeOpen) if (b) n++;
        return n;
    }

    /** By district bit, as the sky's mesh wants them ({@code WitnessMesh.Look.cleansed / eyesOpen}). */
    public int cleanMask() {
        int m = 0;
        for (int d = 0; d < D; d++) if (districtClean(d)) m |= 1 << d;
        return m;
    }

    public int eyeMask() {
        int m = 0;
        for (int d = 0; d < D; d++) if (eyeOpen[d]) m |= 1 << d;
        return m;
    }

    /** What changed in a tick, for the server to set blocks by. */
    public record Ticked(int sealed, boolean spokeOpened) {}

    /**
     * A tick of the Blight fighting back: unpowered doors reseal after their hold, batteries drain, wells refill.
     * Returns a mask of doors resealed and whether the spoke opened.
     */
    public Ticked tick(long now, int inside) {
        int sealed = 0;
        for (int d = 0; d < D; d++) {
            if (doorOpen[d] && !InsideRules.powered(battery(d, 0)) && now - doorOpenedAt[d] > InsideRules.DOOR_HOLD) {
                seal(d);
                sealed |= 1 << d;
            }
            if (doorOpen[d] && InsideRules.powered(battery(d, 0))) doorOpenedAt[d] = now;
        }
        for (int i = 0; i < battery.length; i++) battery[i] = Math.max(0, battery[i] - InsideRules.BATTERY_DECAY);
        for (int i = 0; i < well.length; i++) well[i] = Math.min(InsideRules.WELL, well[i] + InsideRules.refill(!districtClean(i / WELLS)));
        for (Map.Entry<String, Double> e : learned.entrySet()) e.setValue(Math.max(0, e.getValue() - InsideRules.LEARN_BY * InsideRules.FORGET));
        learned.values().removeIf(v -> v <= 0);
        boolean opened = false;
        if (!spokeOpen && spokeReady(inside)) {
            spokeOpen = true;
            opened = true;
        }
        return new Ticked(sealed, opened);
    }

    /** Drinks from well (d, i) for someone short of their cap by {@code room}; returns what they got. */
    public double drink(int d, int i, double room) {
        int k = d * WELLS + i;
        double got = Math.min(Math.min(room, InsideRules.DRINK), well[k]);
        if (got <= 0) return 0;
        well[k] -= got;
        return got;
    }

    /** A Mender on a battery. */
    public void drain(int d, int i, double amount) {
        int k = d * BATTERIES + i;
        battery[k] = Math.max(0, battery[k] - amount);
    }

    /** The cells take {@code amount} damage of {@code type}: they learn it (only while a Scribe is writing). */
    public void learn(String type, double amount) {
        learned.merge(type, amount, Double::sum);
        learned.computeIfPresent(type, (k, v) -> Math.min(v, InsideRules.LEARN_BY * 1.5));
    }

    /** The share of damage of {@code type} the cells shrug off now. */
    public double resist(String type) {
        return InsideRules.resist(learned.getOrDefault(type, 0.0));
    }

    /** The type they've learned best, or null. */
    public String favourite() {
        String best = null;
        double v = 0;
        for (Map.Entry<String, Double> e : learned.entrySet()) if (e.getValue() > v) { v = e.getValue(); best = e.getKey(); }
        return best;
    }

    public static Kind kindOf(int featureId) {
        Feature f = RingPlan.byId(featureId);
        return f == null ? null : f.kind();
    }

    /** Copies everything the blocks show (and the clock-kept parts) from {@code from} into {@code to} (same counts). */
    public static void copyInto(RingProgress from, RingProgress to) {
        System.arraycopy(from.doorOpen, 0, to.doorOpen, 0, from.doorOpen.length);
        System.arraycopy(from.doorOpenedAt, 0, to.doorOpenedAt, 0, from.doorOpenedAt.length);
        System.arraycopy(from.doorPoured, 0, to.doorPoured, 0, from.doorPoured.length);
        System.arraycopy(from.battery, 0, to.battery, 0, from.battery.length);
        System.arraycopy(from.spawnerClean, 0, to.spawnerClean, 0, from.spawnerClean.length);
        System.arraycopy(from.spawnerPoured, 0, to.spawnerPoured, 0, from.spawnerPoured.length);
        System.arraycopy(from.eyeOpen, 0, to.eyeOpen, 0, from.eyeOpen.length);
        System.arraycopy(from.eyePoured, 0, to.eyePoured, 0, from.eyePoured.length);
        System.arraycopy(from.well, 0, to.well, 0, from.well.length);
        System.arraycopy(from.indexPoured, 0, to.indexPoured, 0, from.indexPoured.length);
        System.arraycopy(from.indexLit, 0, to.indexLit, 0, from.indexLit.length);
        System.arraycopy(from.gatePoured, 0, to.gatePoured, 0, from.gatePoured.length);
        System.arraycopy(from.gateOpen, 0, to.gateOpen, 0, from.gateOpen.length);
        to.spokeOpen = from.spokeOpen;
        to.held = from.held;
    }

    /** A full copy. */
    public RingProgress copy() {
        RingProgress c = fresh();
        copyInto(this, c);
        c.learned.putAll(learned);
        return c;
    }
}
