package com.jams.relicforge.core.plenum;

/**
 * A Valve Hall's valve wall (design 3.3): a row of valve wheels, a gauge over each. Each wheel, opened, pushes pressure
 * into some of the pipes and draws it out of others; the gauges show what's in each pipe (0 to 4). The sealed door
 * under the wall opens when every needle stands at {@link #GOAL}. Push a pipe past the top of its gauge (or below
 * empty) and it vents at you: the wheel snaps back. No instructions: the needles move as you turn. Pure.
 */
public final class ValvePuzzle {
    /** Where every needle has to stand. */
    public static final int GOAL = 3;
    /** A gauge's range. */
    public static final int MAX = 4;

    /** Wheels (and gauges): three or four. */
    public final int valves;
    /** What opening wheel i does to gauge j: -1, 0 or +1. */
    final int[][] effect;
    /** Each gauge with every wheel shut. */
    final int[] base;

    private ValvePuzzle(int valves, int[][] effect, int[] base) {
        this.valves = valves;
        this.effect = effect;
        this.base = base;
    }

    /** The puzzle for a hall's seed: always solvable, never solved with every wheel shut, nor by opening one. */
    public static ValvePuzzle of(long seed, int valves) {
        for (int attempt = 0; ; attempt++) {
            long h = Mains.mix(seed ^ 0x56414C56L, attempt, valves);
            java.util.Random r = new java.util.Random(h);
            int[][] e = new int[valves][valves];
            for (int i = 0; i < valves; i++) {
                int touched = 0;
                for (int j = 0; j < valves; j++) {
                    int roll = r.nextInt(5);
                    e[i][j] = roll == 0 ? -1 : roll <= 2 ? 1 : 0;
                    if (e[i][j] != 0) touched++;
                }
                if (touched == 0) e[i][r.nextInt(valves)] = 1;
            }
            int solution;
            do solution = r.nextInt(1 << valves); while (Integer.bitCount(solution) < 2);
            int[] base = new int[valves];
            boolean ok = true;
            for (int j = 0; j < valves; j++) {
                int sum = 0;
                for (int i = 0; i < valves; i++) if ((solution >> i & 1) == 1) sum += e[i][j];
                base[j] = GOAL - sum;
                if (base[j] < 0 || base[j] > MAX) ok = false;
            }
            ValvePuzzle p = new ValvePuzzle(valves, e, base);
            if (!ok || p.solved(0)) continue;
            boolean oneTurn = false;
            for (int i = 0; i < valves; i++) if (p.solved(1 << i)) oneTurn = true;
            if (!oneTurn && p.turnsToSolve() >= 2) return p;
        }
    }

    /** The fewest turns from every wheel shut to solved, never venting on the way; -1 if it can't be done. */
    public int turnsToSolve() {
        int[] dist = new int[1 << valves];
        java.util.Arrays.fill(dist, -1);
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        dist[0] = 0;
        q.add(0);
        while (!q.isEmpty()) {
            int s = q.poll();
            if (solved(s)) return dist[s];
            for (int i = 0; i < valves; i++) {
                int n = s ^ (1 << i);
                if (dist[n] >= 0 || vents(n)) continue;
                dist[n] = dist[s] + 1;
                q.add(n);
            }
        }
        return -1;
    }

    /** What gauge {@code j} reads with the wheels {@code open} (bit i: wheel i open); may run past 0 to 4. */
    public int level(int open, int j) {
        int v = base[j];
        for (int i = 0; i < valves; i++) if ((open >> i & 1) == 1) v += effect[i][j];
        return v;
    }

    /** Whether any pipe is past its gauge with these wheels: it vents. */
    public boolean vents(int open) {
        for (int j = 0; j < valves; j++) {
            int v = level(open, j);
            if (v < 0 || v > MAX) return true;
        }
        return false;
    }

    /** Whether every needle stands at the goal. */
    public boolean solved(int open) {
        for (int j = 0; j < valves; j++) if (level(open, j) != GOAL) return false;
        return true;
    }

    /** The wheels after turning wheel {@code i}: turned, or snapped back if that vents. */
    public int turn(int open, int i) {
        int next = open ^ (1 << i);
        return vents(next) ? open : next;
    }
}
