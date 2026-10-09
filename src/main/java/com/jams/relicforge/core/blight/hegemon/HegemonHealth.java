package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * A Hegemon's health, part by part (part 3, section 2): its cores hold the bar; every other part it can be hit on has
 * its own, and breaking one severs it with all that hangs from it. A blow to a part passes 40% on to the core it
 * hangs from (10% through a plate, which is a shield), so hitting what you can reach is never wasted. Breaking a part
 * costs its core 8% of that core's health (a bud pays 3% of the whole bar). A core with other cores still standing
 * beyond it holds at 1: the outer cores fall first, the last one is its death.
 */
public final class HegemonHealth {
    /** What a core takes of a blow: double, triple while it's brought into reach; a quarter while its cage stands. */
    public static final double CORE = 2, EXPOSED = 3, CAGED = 0.25;
    /** What a filament takes of a blow. */
    public static final double FILAMENT = 0.75;
    /** Of a blow to a part, what reaches its core; through a plate. */
    public static final double PASS = 0.4, PLATE_PASS = 0.1;
    /** A part breaking costs its core this share of the core's health; a bud this share of the whole bar. */
    public static final double SEVER = 0.08, BUD = 0.03;

    private final List<HegemonPart> parts;
    private final double[] hp, max;
    private final boolean[] cut;

    /**
     * Fresh health for {@code g}: its cores share {@code cores} (by their size), and its other parts' health is a share
     * of {@code scale} (the full health for its strain, so a Rewrite's smaller bar keeps parts as tough as before).
     */
    public HegemonHealth(HegemonGenome g, double cores, double scale) {
        parts = g.parts();
        int n = parts.size();
        hp = new double[n];
        max = new double[n];
        cut = new boolean[n];
        double weight = 0;
        for (HegemonPart p : parts) if (isCore(p)) weight += p.size() * p.size();
        for (int i = 0; i < n; i++) {
            HegemonPart p = parts.get(i);
            max[i] = isCore(p) ? cores * p.size() * p.size() / weight : scale * share(p);
            hp[i] = max[i];
        }
    }

    /** Health as it was saved ({@link #health()}, {@link #maxima()}, {@link #cutBits()}). */
    public HegemonHealth(HegemonGenome g, double[] hp, double[] max, long[] cut) {
        parts = g.parts();
        int n = parts.size();
        this.hp = new double[n];
        this.max = new double[n];
        this.cut = new boolean[n];
        for (int i = 0; i < n; i++) {
            this.hp[i] = i < hp.length ? hp[i] : 0;
            this.max[i] = i < max.length ? max[i] : 1;
            this.cut[i] = cut != null && i / 64 < cut.length && (cut[i / 64] & (1L << (i % 64))) == 0;
        }
    }

    static boolean isCore(HegemonPart p) {
        return p.kind() == Kind.CORE && !p.has(HegemonPart.BUDDED);
    }

    /** A part's health as a share of its strain's full health (0: it can't be hit on its own). */
    static double share(HegemonPart p) {
        if (p.hitboxes() == 0) return 0;
        if (p.has(HegemonPart.LEG) || p.has(HegemonPart.FOOT)) return 0.035;
        return switch (p.kind()) {
            case SPAR -> 0.004 * p.size();
            case FILAMENT -> 0.003 * p.size();
            case PLATE -> 0.015;
            case CAGE -> 0.02;
            case BUD -> 0.015;
            case LOOM -> 0.04;
            default -> 0.02;
        };
    }

    /** Which parts still stand (theirs and every ancestor's). */
    public boolean[] alive() {
        return HegemonBoxes.alive(parts, cutBits());
    }

    /** A bit per part, set while it hasn't been cut itself (for {@link HegemonBoxes#alive}). */
    public long[] cutBits() {
        long[] bits = HegemonBoxes.all(parts.size());
        for (int i = 0; i < parts.size(); i++) if (cut[i]) bits[i / 64] &= ~(1L << (i % 64));
        return bits;
    }

    public double[] health() {
        return hp.clone();
    }

    public double[] maxima() {
        return max.clone();
    }

    public double health(int i) {
        return hp[i];
    }

    public double max(int i) {
        return max[i];
    }

    /** The core part {@code i} answers to (itself if it is one; the root if none is above it). */
    public int coreOf(int i) {
        int at = i;
        while (at >= 0 && !isCore(parts.get(at))) at = parts.get(at).parent();
        return at < 0 ? 0 : at;
    }

    /** What its cores have left: the bar's real health. */
    public double cores() {
        boolean[] alive = alive();
        double sum = 0;
        for (int i = 0; i < parts.size(); i++) if (alive[i] && isCore(parts.get(i))) sum += hp[i];
        return sum;
    }

    /** All its cores could hold. */
    public double coresMax() {
        double sum = 0;
        for (int i = 0; i < parts.size(); i++) if (isCore(parts.get(i))) sum += max[i];
        return sum;
    }

    /** The bar, 0-1. */
    public double bar() {
        double m = coresMax();
        return m <= 0 ? 0 : cores() / m;
    }

    public boolean dead() {
        return cores() <= 0;
    }

    /** Whether core {@code i} still has its cage standing at half its health or more. */
    public boolean caged(int i) {
        boolean[] alive = alive();
        for (int j = i + 1; j < parts.size(); j++) {
            HegemonPart p = parts.get(j);
            if (p.parent() == i && p.kind() == Kind.CAGE && alive[j] && hp[j] >= max[j] * 0.5) return true;
        }
        return false;
    }

    /** What a blow came to. {@code severed}: the parts it broke (each takes its subtree). */
    public record Hit(double dealt, int core, List<Integer> severed) {}

    /** A blow of {@code amount} to part {@code i}; {@code exposed}: its cores are in reach now. */
    public Hit hit(int i, double amount, boolean exposed) {
        boolean[] alive = alive();
        List<Integer> broke = new ArrayList<>();
        if (i < 0 || i >= parts.size() || !alive[i] || amount <= 0) return new Hit(0, -1, broke);
        HegemonPart p = parts.get(i);
        if (isCore(p)) {
            double take = amount * (exposed ? EXPOSED : CORE) * (caged(i) ? CAGED : 1);
            return new Hit(hurtCore(i, take, broke, alive), i, broke);
        }
        if (max[i] <= 0) return new Hit(0, -1, broke);
        double own = amount * (p.kind() == Kind.FILAMENT ? FILAMENT : 1);
        hp[i] -= own;
        int core = coreOf(i);
        double dealt = hurtCore(core, amount * (p.kind() == Kind.PLATE ? PLATE_PASS : PASS), broke, alive);
        if (hp[i] <= 0) {
            hp[i] = 0;
            cut[i] = true;
            broke.add(i);
            double cost = p.kind() == Kind.BUD ? BUD * coresMax() : SEVER * max[core];
            dealt += hurtCore(core, cost, broke, alive());
        }
        return new Hit(dealt, core, broke);
    }

    /** Takes {@code amount} from core {@code c}; it holds at 1 while a core beyond it stands, else it breaks. */
    private double hurtCore(int c, double amount, List<Integer> broke, boolean[] alive) {
        if (!alive[c] || amount <= 0) return 0;
        double before = hp[c];
        hp[c] -= amount;
        if (hp[c] <= 0) {
            if (holdsUp(c, alive)) {
                hp[c] = Math.min(before, 1);
            } else {
                hp[c] = 0;
                cut[c] = true;
                broke.add(c);
            }
        }
        return before - hp[c];
    }

    /** Whether a core still stands somewhere below core {@code c}. */
    private boolean holdsUp(int c, boolean[] alive) {
        for (int j = c + 1; j < parts.size(); j++) {
            if (!alive[j] || !isCore(parts.get(j))) continue;
            for (int a = parts.get(j).parent(); a >= 0; a = parts.get(a).parent()) if (a == c) return true;
        }
        return false;
    }

    /** Every part's health and maximum times {@code k} (the players in its arena changed). */
    public void scale(double k) {
        if (k <= 0) return;
        for (int i = 0; i < hp.length; i++) {
            hp[i] *= k;
            max[i] *= k;
        }
    }

    /** Regrows part {@code i} by {@code amount} (a conduit's work), up to its maximum. */
    public void heal(int i, double amount) {
        if (alive()[i]) hp[i] = Math.min(max[i], hp[i] + amount);
    }

    /**
     * A conduit's work: regrows one broken plate or cage bar answering to core {@code core} (its parent still
     * standing), at half its health. The part it regrew, or -1 for none.
     */
    public int regrow(int core) {
        boolean[] alive = alive();
        for (int i = 0; i < parts.size(); i++) {
            HegemonPart p = parts.get(i);
            if (!cut[i] || (p.kind() != Kind.PLATE && p.kind() != Kind.CAGE)) continue;
            if (p.parent() >= 0 && !alive[p.parent()]) continue;
            if (coreOf(i) != core) continue;
            cut[i] = false;
            hp[i] = max[i] * 0.5;
            return i;
        }
        return -1;
    }

    /** Its cores, standing or not, in order. */
    public List<Integer> coreParts() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) if (isCore(parts.get(i))) out.add(i);
        return out;
    }

    /** Heals every standing core by {@code share} of its maximum (a bud come home). */
    public void healCores(double share) {
        boolean[] alive = alive();
        for (int i = 0; i < parts.size(); i++) if (alive[i] && isCore(parts.get(i))) hp[i] = Math.min(max[i], hp[i] + max[i] * share);
    }

    /** Its phase for its bar: 1 over two thirds, 2 over one third, then 3. */
    public static int phase(double bar) {
        return bar > 2 / 3.0 ? 1 : bar > 1 / 3.0 ? 2 : 3;
    }

    /** How many parts survive (standing now), for a Rewrite's limits. */
    public int standing() {
        int n = 0;
        for (boolean a : alive()) if (a) n++;
        return n;
    }

    /** How many cores survive. */
    public int coresStanding() {
        boolean[] alive = alive();
        int n = 0;
        for (int i = 0; i < parts.size(); i++) if (alive[i] && isCore(parts.get(i))) n++;
        return n;
    }
}
