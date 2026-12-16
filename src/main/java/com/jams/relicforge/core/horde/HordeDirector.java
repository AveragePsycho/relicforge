package com.jams.relicforge.core.horde;

import java.util.Random;

/**
 * Runs the three tiers together (brief B) so cost follows what players can see:
 * <ul>
 *   <li><b>city field</b> ({@link CityField}): counts per city cell, far from everyone;</li>
 *   <li><b>flow tier</b> ({@link Horde}): within {@link HordeTuning#flowRadius} of a player the counts become agents,
 *   steered by one {@link FlowField} from all players and noises; past {@link HordeTuning#foldRadius} they fold back;</li>
 *   <li><b>entity tier</b>: within {@link HordeTuning#promoteRadius} agents are handed to the {@link Host} to become
 *   real infected entities (capped per player); the host hands them back with {@link #demote}.</li>
 * </ul>
 * Population is conserved exactly: city counts + agents + the host's live horde entities never changes except by
 * kills and deliberate regrowth. The game drives it once a tick; the offline sim and benchmark drive it too.
 */
public final class HordeDirector {
    /** What the game provides. */
    public interface Host {
        /** Makes a real entity for agent data; false if it can't (then the agent stays an agent). */
        boolean promote(float x, float y, float z, long seed, float hp, int player);

        /** The body seed for an agent first made at a spot, from a random one (the Bloom stamps its kind in it there). */
        default long bodySeed(int x, int y, int z, long raw) {
            return raw;
        }

        /** As above; {@code awake} says whether the body was hunting (a sleeper close by is made without a target). */
        default boolean promote(float x, float y, float z, long seed, float hp, int player, boolean awake) {
            return promote(x, y, z, seed, hp, player);
        }

        /** May a body appear standing here now? (By day the city keeps its crowd indoors: the host says which stands are.) */
        default boolean standOk(int x, int y, int z, boolean night) {
            return true;
        }

        /** Is a body appearing here out of every player's sight? (No one should watch a crowd step out of thin air.) */
        default boolean unseen(int x, int y, int z) {
            return true;
        }

        /** Live horde entities currently counted against player p. */
        int entitiesNear(int player);

        /** May the nav be built for this chunk now (loaded, and within a city or a pursuit's reach)? */
        boolean navAllowed(int cx, int cz);
    }

    public final HordeTuning tune;
    public final NavWorld nav;
    public final FlowField field;
    public final Horde horde;
    public final CityField city;
    private final Host host;
    private final Random rng;
    private int tick;

    // Players this tick.
    private double[] px = new double[4], py = new double[4], pz = new double[4];
    private int players;
    // Noises (x, y, z, strength 0..1, ticks left).
    private double[] noise = new double[0];
    private int noises;

    /** Timings of the last tick, nanoseconds: nav upkeep, field slices, crowd step, tier moves. */
    public long nsNav, nsField, nsHorde, nsTiers;
    public int promotedTotal, foldedTotal, materializedTotal;

    public HordeDirector(HordeTerrain terrain, HordeTuning tune, Host host, long seed) {
        this.tune = tune;
        this.nav = new NavWorld(terrain);
        this.field = new FlowField(nav);
        this.horde = new Horde(nav, field, tune);
        this.city = new CityField();
        this.host = host;
        this.rng = new Random(seed);
    }

    public int tickCount() { return tick; }

    public void setPlayers(double[] xyz, int n) {
        if (px.length < n) { px = new double[n * 2]; py = new double[n * 2]; pz = new double[n * 2]; }
        for (int i = 0; i < n; i++) { px[i] = xyz[i * 3]; py[i] = xyz[i * 3 + 1]; pz[i] = xyz[i * 3 + 2]; }
        players = n;
    }

    /** A loud event (gunfire, a blast, glass): hordes within radius come, it lasts {@code ticks}. */
    public void noise(double x, double y, double z, double radius, float strength, int ticks) {
        if (calm) { horde.wake(x, y, z, radius); horde.stir(x, z, radius * 2); }
        if ((noises + 1) * 5 > noise.length) noise = java.util.Arrays.copyOf(noise, Math.max(20, noise.length * 2));
        int k = noises++ * 5;
        noise[k] = x; noise[k + 1] = y; noise[k + 2] = z; noise[k + 3] = strength; noise[k + 4] = ticks;
        city.noise(x, z, radius * 2, strength);
    }

    /** Total population: city + agents + host entities (the conservation check). */
    public long population(int hostEntities) {
        return city.total() + horde.size() + hostEntities;
    }

    /** An entity the host lets go (no players near, out of combat) becomes an agent again, or a city count. */
    public void demote(float x, float y, float z, long seed, float hp) {
        if (horde.add(x, y, z, seed, hp) < 0) city.add(CityField.keyAt(x, z), 1);
    }

    /** Folds every agent back into the city (before saving or shutting down). */
    public void foldAll() {
        for (int i = horde.size() - 1; i >= 0; i--) {
            city.add(CityField.keyAt(horde.x(i), horde.z(i)), 1);
            horde.remove(horde.id(i));
        }
    }

    private boolean calm;
    private boolean nightNow;

    /** City senses (see {@link Horde#setCalm}); calm crowds also give up a hunt past {@link HordeTuning#pursuitReach}. */
    public void setCalm(boolean c) {
        calm = c;
        horde.setCalm(c);
    }

    /**
     * A call answered (a district's pack or horde): wakes up to {@code count} idle bodies nearest (x,z) within the flow
     * tier, then brings the rest out of the nearest city cells, out of sight of every player, already hunting. Returns
     * how many answered (fewer when the city round here has run thin).
     */
    public int call(double x, double y, double z, int count) {
        int answered = 0;
        int n = horde.size();
        long[] idle = new long[n];
        int in = 0;
        for (int i = 0; i < n; i++) {
            byte st = horde.state(i);
            if (st == Horde.CHASE || st == Horde.LEASH) continue;
            double d = Math.hypot(horde.x(i) - x, horde.z(i) - z);
            if (d <= tune.flowRadius) idle[in++] = (long) (d * 16) << 32 | horde.id(i);
        }
        java.util.Arrays.sort(idle, 0, in);
        for (int k = 0; k < in && answered < count; k++) {
            horde.setState((int) idle[k], Horde.CHASE);
            answered++;
        }
        if (answered >= count || players == 0) return answered;
        // The rest from the city, nearest cells to the call first.
        long[] order = new long[city.cells()];
        int on = 0;
        for (int c = 0; c < city.cells(); c++) {
            if (city.countAt(c) == 0) continue;
            long k = city.keyOf(c);
            double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0, cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
            if (nearestPlayer(cx, cz, null) > tune.flowRadius) continue;
            order[on++] = (long) Math.hypot(cx - x, cz - z) << 32 | c;
        }
        java.util.Arrays.sort(order, 0, on);
        for (int o = 0; o < on && answered < count && horde.size() < tune.globalCap; o++) {
            int c = (int) order[o];
            long k = city.keyOf(c);
            int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
            while (answered < count && horde.size() < tune.globalCap) {
                int h = nav.anyStand(x0, z0, CityField.CELL, hh -> {
                    double dd = nearestPlayer(nav.x(hh) + 0.5, nav.z(hh) + 0.5, null);
                    return dd >= tune.appearMinDist && dd <= tune.flowRadius && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh));
                }, rng);
                if (h < 0 || city.take(k, 1) == 0) break;
                int agent = horde.add(h, host.bodySeed(nav.x(h), nav.y(h), nav.z(h), rng.nextLong()));
                if (agent < 0) { city.add(k, 1); break; }
                horde.setState(agent, Horde.CHASE);
                materializedTotal++;
                answered++;
            }
        }
        return answered;
    }

    /** Calm crowds: a hunt that runs past the city's pursuit reach gives up; back inside, the body is free again. */
    private void leash() {
        for (int i = 0; i < horde.size(); i++) {
            byte st = horde.state(i);
            if (st != Horde.CHASE && st != Horde.LEASH) continue;
            boolean inReach = city.withinReach(horde.x(i), horde.z(i), tune.pursuitReach);
            if (st == Horde.CHASE && !inReach) horde.setState(horde.id(i), Horde.LEASH);
            else if (st == Horde.LEASH && city.withinReach(horde.x(i), horde.z(i), CityField.CELL)) horde.setState(horde.id(i), Horde.WANDER);
        }
    }

    /** World time for idle activities (I1-I6); set before {@link #tick}. */
    public void setTime(long t) { horde.setTime(t); }

    public void tick(double night) {
        tick++;
        nightNow = night >= 0.5;
        long t0 = System.nanoTime();
        upkeepNav();
        long t1 = System.nanoTime();
        upkeepField();
        long t2 = System.nanoTime();
        horde.setResting(night < 0.5);
        horde.setNight(night >= 0.5);
        horde.tick();
        long t3 = System.nanoTime();
        if (tick % 20 == 0) { fold(); materialize(); if (calm) leash(); }
        if (tick % 5 == 0) promote();
        if (tick % 100 == 0) city.drift(night, rng);
        for (int k = 0; k < noises; k++) {
            if (--noise[k * 5 + 4] <= 0) {
                System.arraycopy(noise, (noises - 1) * 5, noise, k * 5, 5);
                noises--;
                k--;
            }
        }
        long t4 = System.nanoTime();
        nsNav = t1 - t0; nsField = t2 - t1; nsHorde = t3 - t2; nsTiers = t4 - t3;
    }

    // ---------------------------------------------------------------- nav

    private void upkeepNav() {
        int r = tune.navRadiusChunks;
        long end = System.nanoTime() + (long) (tune.navBudgetMs * 1e6);
        // Edits first (a wall a player just built matters more than ground further out), then missing chunks,
        // nearest ring first round each player. At least one build a tick so the nav always makes progress.
        int done = 0;
        while (nav.dirtyCount() > 0 && (done == 0 || System.nanoTime() < end)) { nav.rebuildDirty(1); done++; }
        boolean out = false;
        for (int ring = 0; ring <= r && !out; ring++)
            for (int p = 0; p < players && !out; p++) {
                int pcx = (int) Math.floor(px[p]) >> 4, pcz = (int) Math.floor(pz[p]) >> 4;
                for (int dx = -ring; dx <= ring && !out; dx++)
                    for (int dz = -ring; dz <= ring && !out; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                        int cx = pcx + dx, cz = pcz + dz;
                        if (nav.has(cx, cz) || !host.navAllowed(cx, cz)) continue;
                        if (done > 0 && System.nanoTime() >= end) { out = true; break; }
                        nav.build(cx, cz);
                        done++;
                    }
            }
        if (tick % 40 == 0) {
            for (long k : nav.keys()) {
                int cx = (int) (k >> 32), cz = (int) k;
                boolean keep = false;
                for (int p = 0; p < players && !keep; p++) {
                    int pcx = (int) Math.floor(px[p]) >> 4, pcz = (int) Math.floor(pz[p]) >> 4;
                    keep = Math.max(Math.abs(cx - pcx), Math.abs(cz - pcz)) <= r + 2;
                }
                if (!keep || !host.navAllowed(cx, cz)) nav.remove(cx, cz);
            }
        }
    }

    // ---------------------------------------------------------------- field

    private int[] srcH = new int[8], srcC = new int[8];
    private int lastFieldStart = -1000;

    private void upkeepField() {
        if (!field.running() && tick - lastFieldStart >= tune.fieldEvery) {
            int n = 0;
            for (int p = 0; p < players; p++) {
                int h = nav.nodeAt((int) Math.floor(px[p]), py[p], (int) Math.floor(pz[p]));
                if (h < 0) continue;
                if (n == srcH.length) { srcH = java.util.Arrays.copyOf(srcH, n * 2); srcC = java.util.Arrays.copyOf(srcC, n * 2); }
                srcH[n] = h; srcC[n++] = 0;
            }
            for (int k = 0; k < noises; k++) {
                int h = nav.nodeAt((int) Math.floor(noise[k * 5]), noise[k * 5 + 1], (int) Math.floor(noise[k * 5 + 2]));
                if (h < 0) continue;
                if (n == srcH.length) { srcH = java.util.Arrays.copyOf(srcH, n * 2); srcC = java.util.Arrays.copyOf(srcC, n * 2); }
                // A noise competes with players: louder noise starts nearer to "zero" (but a player beside you still wins).
                srcH[n] = h; srcC[n++] = (int) (tune.noiseLead * (1 - noise[k * 5 + 3]));
            }
            field.start(srcH, srcC, n, tune.fieldMaxCost);
            lastFieldStart = tick;
        }
        field.runFor((long) (tune.fieldBudgetMs * 1e6));
    }

    // ---------------------------------------------------------------- tiers

    private double nearestPlayer(double x, double z, int[] who) {
        double best = Double.MAX_VALUE;
        for (int p = 0; p < players; p++) {
            double d = (px[p] - x) * (px[p] - x) + (pz[p] - z) * (pz[p] - z);
            if (d < best) { best = d; if (who != null) who[0] = p; }
        }
        return Math.sqrt(best);
    }

    private void fold() {
        for (int i = horde.size() - 1; i >= 0; i--) {
            // Past the fold radius, or standing where the nav has gone (its chunk unloaded or left the city's reach):
            // a body with no ground under it can't move, so it goes back into the count rather than hang there.
            if (nearestPlayer(horde.x(i), horde.z(i), null) > tune.foldRadius || !horde.valid(i)) {
                city.add(CityField.keyAt(horde.x(i), horde.z(i)), 1);
                horde.remove(horde.id(i));
                foldedTotal++;
            }
        }
    }

    private void materialize() {
        if (players == 0) return;
        int[] local = new int[players];
        int[] who = {0};
        for (int i = 0; i < horde.size(); i++) {
            if (nearestPlayer(horde.x(i), horde.z(i), who) <= tune.flowRadius) local[who[0]]++;
        }
        // Nearest cells first, so the crowd a player meets is the one round them, not whichever cell is listed first.
        long[] order = new long[city.cells()];
        int on = 0;
        for (int c = 0; c < city.cells(); c++) {
            if (city.countAt(c) == 0) continue;
            long k = city.keyOf(c);
            double d = nearestPlayer(CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0,
                    CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0, null);
            if (d <= tune.flowRadius) order[on++] = (long) d << 32 | c;
        }
        java.util.Arrays.sort(order, 0, on);
        for (int o = 0; o < on && horde.size() < tune.globalCap; o++) {
            int c = (int) order[o];
            long k = city.keyOf(c);
            double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0;
            double cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
            nearestPlayer(cx, cz, who);
            int room = Math.min(tune.localCap - local[who[0]], tune.globalCap - horde.size());
            if (room <= 0) continue;
            int want = Math.min(Math.min(city.countAt(c), tune.cellBatch), room);
            int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
            for (int m = 0; m < want; m++) {
                int h = nav.anyStand(x0, z0, CityField.CELL, hh -> {
                    double dd = nearestPlayer(nav.x(hh) + 0.5, nav.z(hh) + 0.5, null);
                    return dd >= tune.appearMinDist && dd <= tune.flowRadius
                            && host.standOk(nav.x(hh), nav.y(hh), nav.z(hh), nightNow) && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh));
                }, rng);
                if (h < 0) break;
                if (city.take(k, 1) == 0) break;
                if (horde.add(h, host.bodySeed(nav.x(h), nav.y(h), nav.z(h), rng.nextLong())) < 0) { city.add(k, 1); break; }
                local[who[0]]++;
                materializedTotal++;
            }
        }
    }

    private void promote() {
        if (players == 0) return;
        int[] room = new int[players];
        for (int p = 0; p < players; p++) room[p] = tune.entityCap - host.entitiesNear(p);
        int[] who = {0};
        // Nearest first: gather candidates with their distance.
        int n = horde.size();
        long[] cand = new long[n];
        int cn = 0;
        for (int i = 0; i < n; i++) {
            double d = nearestPlayer(horde.x(i), horde.z(i), who);
            if (d <= tune.promoteRadius && room[who[0]] > 0)
                cand[cn++] = (long) (d * 1000) << 32 | horde.id(i);
        }
        java.util.Arrays.sort(cand, 0, cn);
        for (int k = 0; k < cn; k++) {
            int agent = (int) cand[k];
            int i = horde.index(agent);
            if (i < 0) continue;
            nearestPlayer(horde.x(i), horde.z(i), who);
            if (room[who[0]] <= 0) continue;
            if (host.promote(horde.x(i), horde.y(i), horde.z(i), horde.seed(i), horde.hp(i), who[0], horde.state(i) == Horde.CHASE)) {
                horde.remove(agent);
                room[who[0]]--;
                promotedTotal++;
            }
        }
    }
}
