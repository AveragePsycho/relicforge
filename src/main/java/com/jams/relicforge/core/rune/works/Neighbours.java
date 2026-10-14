package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.axis.SynergyTable;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What modules side by side do to each other (Runeworks): two whose blocks touch and whose foci synergise (the
 * Resonance Altar's table) both run faster; clashing foci make steam, faster still but at twice the Mana, and the
 * keystones slowly crack; and a Kiln with heat in it warms every module it touches, so a Cauldron or Still beside
 * one needs nothing hot under it. Pure.
 */
public final class Neighbours {
    private Neighbours() {}

    /** One formed module: its blocks, its focus's element (null for none), and whether it's a Kiln with heat. */
    public record Module(Set<Cell> blocks, String element, boolean warm) {}

    /** What its neighbours do to one module. */
    public record Effect(double speed, double mana, boolean steam, boolean warmed, boolean synergy) {
        public static final Effect NONE = new Effect(1, 1, false, false, false);
    }

    public static Map<Module, Effect> of(List<Module> modules, SynergyTable table) {
        Map<Module, Effect> out = new IdentityHashMap<>();
        for (Module m : modules) out.put(m, Effect.NONE);
        // Each one's bounds, so pairs far apart are passed over without looking at their blocks.
        int[][] box = new int[modules.size()][];
        for (int i = 0; i < modules.size(); i++) box[i] = bounds(modules.get(i).blocks());
        for (int i = 0; i < modules.size(); i++) {
            for (int j = i + 1; j < modules.size(); j++) {
                Module a = modules.get(i), b = modules.get(j);
                if (apart(box[i], box[j]) || !touch(a.blocks(), b.blocks())) continue;
                if (b.warm()) out.put(a, warmed(out.get(a)));
                if (a.warm()) out.put(b, warmed(out.get(b)));
                if (a.element() == null || b.element() == null) continue;
                int score = table.score(a.element(), b.element());
                if (score > 0) {
                    out.put(a, synergy(out.get(a)));
                    out.put(b, synergy(out.get(b)));
                } else if (score < 0) {
                    out.put(a, steam(out.get(a)));
                    out.put(b, steam(out.get(b)));
                }
            }
        }
        return out;
    }

    private static int[] bounds(Set<Cell> cells) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Cell c : cells) {
            b[0] = Math.min(b[0], c.x()); b[1] = Math.min(b[1], c.y()); b[2] = Math.min(b[2], c.z());
            b[3] = Math.max(b[3], c.x()); b[4] = Math.max(b[4], c.y()); b[5] = Math.max(b[5], c.z());
        }
        return b;
    }

    /** Whether two bounds are more than a block apart on some axis (so nothing of one can touch the other). */
    private static boolean apart(int[] a, int[] b) {
        for (int k = 0; k < 3; k++) if (a[k] > b[k + 3] + 1 || b[k] > a[k + 3] + 1) return true;
        return false;
    }

    /** Whether any block of one is beside (shares a face with) a block of the other. */
    static boolean touch(Set<Cell> a, Set<Cell> b) {
        Set<Cell> small = a.size() <= b.size() ? a : b, big = small == a ? b : a;
        for (Cell c : small) {
            for (Side s : Side.values()) if (big.contains(c.step(s))) return true;
        }
        return false;
    }

    // Each effect counts once, however many neighbours bring it.
    private static Effect warmed(Effect e) {
        return new Effect(e.speed(), e.mana(), e.steam(), true, e.synergy());
    }

    private static Effect synergy(Effect e) {
        if (e.synergy()) return e;
        return new Effect(e.speed() * WorksRules.SYNERGY_SPEED, e.mana(), e.steam(), e.warmed(), true);
    }

    private static Effect steam(Effect e) {
        if (e.steam()) return e;
        return new Effect(e.speed() * WorksRules.STEAM_SPEED, e.mana() * WorksRules.STEAM_MANA, true, e.warmed(), e.synergy());
    }
}
