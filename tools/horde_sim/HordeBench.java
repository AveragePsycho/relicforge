import com.jams.relicforge.core.horde.*;

import java.util.*;

/**
 * Horde benchmark (brief B goals): a 512x512 city of multi-storey shells, a party of three walking together plus one
 * player alone, ~30,000 counted infected, night (everyone out), a gunshot noise every 10 s and a burst of 50 kills.
 * Prints tick cost (mean / p50 / p95 / p99 / max, split by part), agent and entity counts, nav and field sizes, and
 * the horde traffic each player would get from {@link HordeWire}.
 *   java HordeBench [ticks] [--check limits.properties]
 * With --check (the CI gate, horde rework W0) it exits 1 when the tick mean, p99 or max, or the mean of a split (nav,
 * field, crowd, tiers), is over its limit in the file (ms; a missing key is not checked).
 */
public class HordeBench {
    public static void main(String[] a) {
        int ticks = 2400;
        String limitsFile = null;
        boolean melee = false, one = false;
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals("--check")) limitsFile = a[++i];
            else if (a[i].equals("--melee") || a[i].equals("melee")) melee = true;
            else if (a[i].equals("one")) one = true;
            else if (a[i].equals("wall")) { }
            else ticks = Integer.parseInt(a[i]);
        }
        int W = 512;
        for (String x : a) if (x.equals("wall")) { runWall(ticks); return; }
        if (melee) {
            Melee.run(ticks, W);
            return;
        }
        VoxelTerrain t = city(W);
        HordeTuning tune = new HordeTuning();
        int[] ents = new int[4];
        List<float[]> entList = new ArrayList<>();
        HordeDirector.Host host = new HordeDirector.Host() {
            // W4: only the elite strains become entities (the rest stay agents with hit proxies).
            public boolean elite(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) {
                entList.add(new float[]{x, y, z, hp, player});
                return true;
            }
            public int elitesNear(int player) {
                int n = 0;
                for (float[] e : entList) if ((int) e[4] == player) n++;
                return n;
            }
            public int elites() { return entList.size(); }
            public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx < W / 16 && cz < W / 16; }
        };
        HordeDirector d = new HordeDirector(t, tune, host, 7);
        d.horde.combat().setHost(new Melee.Counter());
        if (one) { runOne(d, tune, entList, ticks, W); return; }
        runDefault(d, tune, entList, ticks, limitsFile, W);
    }

    /** The 512x512 city of 1-6 storey shells (doors on every side, a stair inside to every storey). */
    static VoxelTerrain city(int W) {
        VoxelTerrain t = new VoxelTerrain(0, 60, 0, W, 34, W);
        t.fill(0, 60, 0, W - 1, 63, W - 1, true);
        Random r = new Random(11);
        for (int bx = 0; bx < W / 32; bx++)
            for (int bz = 0; bz < W / 32; bz++) {
                int x0 = bx * 32 + 4, z0 = bz * 32 + 4, x1 = x0 + 23, z1 = z0 + 23;
                int storeys = 1 + r.nextInt(6), h = storeys * 4;
                t.fill(x0, 64, z0, x1, 63 + h, z0, true);
                t.fill(x0, 64, z1, x1, 63 + h, z1, true);
                t.fill(x0, 64, z0, x0, 63 + h, z1, true);
                t.fill(x1, 64, z0, x1, 63 + h, z1, true);
                for (int s = 1; s < storeys; s++) t.fill(x0, 63 + s * 4, z0, x1, 63 + s * 4, z1, true); // floors
                int mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
                t.fill(mx, 64, z0, mx + 1, 65, z0, false);
                t.fill(mx, 64, z1, mx + 1, 65, z1, false);
                t.fill(x0, 64, mz, x0, 65, mz + 1, false);
                t.fill(x1, 64, mz, x1, 65, mz + 1, false);
                // A stair of blocks up the inside of one wall to every storey (so the field reaches upper floors).
                for (int s = 0; s < storeys - 1; s++)
                    for (int k = 0; k < 4; k++) {
                        t.fill(x0 + 1 + k, 64 + s * 4, z0 + 1, x0 + 1 + k, 64 + s * 4 + k, z0 + 1, true);
                        t.fill(x0 + 1 + k, 63 + (s + 1) * 4, z0 + 1, x0 + 1 + k, 63 + (s + 1) * 4, z0 + 2, false);
                    }
            }
        return t;
    }

    static void runDefault(HordeDirector d, HordeTuning tune, List<float[]> entList, int ticks, String limitsFile, int W) {
        for (int cx = 0; cx < W / 32; cx++)
            for (int cz = 0; cz < W / 32; cz++) {
                d.city.addCell(cx, cz, 0.5f);
                d.city.add(CityField.key(cx, cz), 120);
            }
        long pop0 = d.population(0);
        double[] p = {120, 64, 124, 126, 64, 130, 114, 64, 128, 400, 64, 380};
        d.setPlayers(p, 4);
        // Warm-up: nav builds, field, first crowds (also lets the JIT settle).
        int[] meleeKills = {0};
        for (int i = 0; i < 300; i++) {
            walk(p, i); d.setPlayers(p, 4); d.tick(1); demote(d, entList, p, meleeKills);
            if (i % 10 == 0 && d.horde.size() > 0) { // warm the shot code too
                int j = i % d.horde.size();
                d.horde.raycast(p[0], 65.6, p[2], d.horde.x(j) - p[0], 0, d.horde.z(j) - p[2], 96);
                d.horde.within(d.horde.x(j), d.horde.y(j), d.horde.z(j), 3);
            }
        }
        meleeKills[0] = 0;
        long popWarm = d.population(entList.size());
        long[] total = new long[ticks];
        long sNav = 0, sField = 0, sHorde = 0, sTiers = 0;
        long agentsSum = 0, entsSum = 0, wireBytes = 0;
        long[] wirePer = new long[4];
        HordeWire wire = new HordeWire();
        List<Set<Integer>> known = new ArrayList<>();
        for (int i = 0; i < 4; i++) known.add(new HashSet<>());
        long killNs = 0;
        int burstKills = 0;
        // W4: the hit-proxy assignment pass (every 2 ticks), as the server runs it; proxies in use are the marks it leaves.
        com.jams.relicforge.core.horde.ProxyAssign pa = new com.jams.relicforge.core.horde.ProxyAssign();
        long[] paNs = new long[ticks / 2 + 1];
        int paN = 0, inUse = 0;
        long paChurn = 0;
        for (int tk = 0; tk < ticks; tk++) {
            walk(p, 300 + tk);
            d.setPlayers(p, 4);
            if (tk % 200 == 100) d.noise(p[0], p[1], p[2], 64, 1f, 60);
            long t0 = System.nanoTime();
            d.tick(1);
            long dt = System.nanoTime() - t0;
            if (tk == ticks / 2) {
                // 50 kills within one second: shots down the street into the crowd plus blasts.
                long k0 = System.nanoTime();
                for (int s = 0; s < 40 && d.horde.size() > 0; s++) {
                    int i = s % d.horde.size();
                    double dx = d.horde.x(i) - p[0], dy = d.horde.y(i) + 1 - (p[1] + 1.6), dz = d.horde.z(i) - p[2];
                    int hit = d.horde.raycast(p[0], p[1] + 1.6, p[2], dx, dy, dz, 96);
                    if (hit >= 0 && d.horde.hurt(hit, 100)) burstKills++;
                }
                for (int b = 0; b < 2 && d.horde.size() > 0; b++) {
                    int i = b * 7 % d.horde.size();
                    for (int id : d.horde.within(d.horde.x(i), d.horde.y(i), d.horde.z(i), 3)) if (d.horde.hurt(id, 100)) burstKills++;
                }
                d.horde.drainDeaths((x, y, z, s) -> { });
                killNs = System.nanoTime() - k0;
            }
            d.horde.drainPushes((x, y, z, n) -> { });
            demote(d, entList, p, meleeKills);
            if (tk % 2 == 0) {
                inUse = 0;
                for (int i = 0; i < d.horde.size(); i++) if (d.horde.proxied(i)) inUse++;
                long a0 = System.nanoTime();
                pa.pass(d.horde, 4, p, tune, inUse);
                paNs[paN++] = System.nanoTime() - a0;
                for (int k = 0; k < pa.releaseN; k++) d.horde.setProxied(pa.release[k], false);
                for (int k = 0; k < pa.assignN; k++) d.horde.setProxied(pa.assign[k], true);
                paChurn += pa.releaseN + pa.assignN;
            }
            total[tk] = dt;
            sNav += d.nsNav; sField += d.nsField; sHorde += d.nsHorde; sTiers += d.nsTiers;
            agentsSum += d.horde.size();
            entsSum += entList.size();
            // Wire: near agents every NEAR_EVERY ticks, far every FAR_EVERY, nearest 300 within 96.
            for (int pl = 0; pl < 4; pl++) {
                boolean nearTick = tk % HordeWire.NEAR_EVERY == 0, farTick = tk % HordeWire.FAR_EVERY == 0;
                if (!nearTick && !farTick) continue;
                List<long[]> vis = new ArrayList<>();
                for (int i = 0; i < d.horde.size(); i++) {
                    double dd = Math.hypot(d.horde.x(i) - p[pl * 3], d.horde.z(i) - p[pl * 3 + 2]);
                    if (dd <= 96) vis.add(new long[]{(long) (dd * 100), d.horde.id(i)});
                }
                vis.sort(Comparator.comparingLong(v -> v[0]));
                int[] ids = new int[Math.min(300, vis.size())];
                int n = 0;
                for (int k = 0; k < ids.length; k++) {
                    boolean near = vis.get(k)[0] < HordeWire.NEAR * 100;
                    if (near ? nearTick : farTick) ids[n++] = (int) vis.get(k)[1];
                }
                Arrays.sort(ids, 0, n);
                wire.reset();
                Set<Integer> kn = known.get(pl);
                wire.write((int) p[pl * 3], (int) p[pl * 3 + 2], tk, d.horde, ids, n, kn::contains);
                for (int k = 0; k < n; k++) kn.add(ids[k]);
                wirePer[pl] += wire.length() + 8; // + packet header
            }
        }
        long[] sorted = total.clone();
        Arrays.sort(sorted);
        double secs = ticks / 20.0;
        System.out.printf("ticks %d (%.0f s game time), nav chunks %d, nav nodes %d, field nodes settled %d%n",
                ticks, secs, d.nav.chunks(), d.nav.nodeCount(), d.field.lastSettled);
        System.out.printf("agents mean %.0f, elites mean %.1f (cap %d per player), elites made %d, folded %d, materialized %d%n",
                agentsSum / (double) ticks, entsSum / (double) ticks, tune.eliteCap, d.promotedTotal, d.foldedTotal, d.materializedTotal);
        long[] pas = Arrays.copyOf(paNs, paN);
        Arrays.sort(pas);
        System.out.printf("proxy assignment (4 players, every 2 ticks): mean %.4f ms  p99 %.4f  max %.4f; %d in use at the end, %.1f changes/s%n",
                mean(pas), pas[(int) (paN * 0.99)] / 1e6, pas[paN - 1] / 1e6, inUse, paChurn / secs);
        System.out.printf("tick ms: mean %.3f  p50 %.3f  p95 %.3f  p99 %.3f  max %.3f%n",
                mean(total), sorted[ticks / 2] / 1e6, sorted[(int) (ticks * 0.95)] / 1e6, sorted[(int) (ticks * 0.99)] / 1e6, sorted[ticks - 1] / 1e6);
        System.out.printf("split ms: nav %.3f  field %.3f  crowd %.3f  tiers %.3f%n",
                sNav / 1e6 / ticks, sField / 1e6 / ticks, sHorde / 1e6 / ticks, sTiers / 1e6 / ticks);
        System.out.printf("burst: %d kills (40 shots + 2 blasts) in %.3f ms%n", burstKills, killNs / 1e6);
        for (int pl = 0; pl < 4; pl++) System.out.printf("wire player %d: %.1f kB/s%n", pl, wirePer[pl] / secs / 1000);
        if (limitsFile != null) {
            double[] got = {mean(total), sorted[(int) (ticks * 0.99)] / 1e6, sorted[ticks - 1] / 1e6,
                    sNav / 1e6 / ticks, sField / 1e6 / ticks, sHorde / 1e6 / ticks, sTiers / 1e6 / ticks};
            String[] keys = {"tick.mean", "tick.p99", "tick.max", "split.nav", "split.field", "split.crowd", "split.tiers"};
            if (!check(limitsFile, keys, got)) gateFailed = true;
        }
        long popEnd = d.population(entList.size());
        System.out.printf("population after warm-up %d, end %d, kills %d (burst %d + entity %d): %s%n", popWarm, popEnd,
                burstKills + meleeKills[0], burstKills, meleeKills[0], popWarm - popEnd == burstKills + meleeKills[0] ? "conserved" : "MISMATCH");
        if (gateFailed) System.exit(1);
    }

    static boolean gateFailed;

    /** Prints each figure against its limit; false when any is over. */
    static boolean check(String file, String[] keys, double[] got) {
        Properties lim = new Properties();
        try (java.io.Reader r = new java.io.FileReader(file)) {
            lim.load(r);
        } catch (java.io.IOException e) {
            System.out.println("gate: cannot read " + file + ": " + e);
            return false;
        }
        boolean ok = true;
        System.out.println("gate (" + file + "):");
        for (int i = 0; i < keys.length; i++) {
            String v = lim.getProperty(keys[i]);
            if (v == null) {
                System.out.printf("  %-12s %8.3f ms  (no limit)%n", keys[i], got[i]);
                continue;
            }
            double limit = Double.parseDouble(v.trim());
            boolean over = got[i] > limit;
            ok &= !over;
            System.out.printf("  %-12s %8.3f ms  limit %8.3f  %s%n", keys[i], got[i], limit, over ? "OVER" : "ok");
        }
        System.out.println(ok ? "gate: ok" : "gate: FAILED (a figure is over its limit; see above)");
        return ok;
    }

    static double mean(long[] v) {
        long s = 0;
        for (long x : v) s += x;
        return s / 1e6 / v.length;
    }

    /** The party walks a loop round a few blocks of streets; the loner walks back and forth. */
    /**
     * One player walking a dense calm city at night, looking the way they walk, the walking cap at its default (450):
     * the lead's 2026-12-20 measure for figures in view stepping out at figureView. Prints horde tick mean / p99 / max,
     * agents, hunters and the wire bytes a second the player gets (nearest localCap + figureExtra within 96).
     */
    static void runOne(HordeDirector d, HordeTuning tune, List<float[]> entList, int ticks, int W) {
        for (int cx = 0; cx < W / 32; cx++)
            for (int cz = 0; cz < W / 32; cz++) {
                d.city.addCell(cx, cz, 0.5f);
                d.city.add(CityField.key(cx, cz), 120);
            }
        d.setCalm(true);
        tune.localCap = Integer.getInteger("cap", tune.localCap);
        tune.figureView = Integer.getInteger("view", (int) tune.figureView);
        double[] p = new double[12], prev = new double[3];
        HordeWire wire = new HordeWire();
        Set<Integer> known = new HashSet<>();
        long[] total = new long[ticks];
        long agentsSum = 0, huntSum = 0, wireBytes = 0, sNav = 0, sField = 0, sCrowd = 0, sTiers = 0;
        int agentsMax = 0;
        for (int tk = -300; tk < ticks; tk++) {
            walk(p, 300 + tk);
            double lx = p[0] - prev[0], lz = p[2] - prev[2];
            prev[0] = p[0]; prev[2] = p[2];
            d.setPlayers(p, 1);
            d.setLook(0, lx, lz);
            long t0 = System.nanoTime();
            d.tick(1);
            long dt = System.nanoTime() - t0;
            demote(d, entList, p, new int[1]);
            if (tk < 0) continue;
            total[tk] = dt;
            sNav += d.nsNav; sField += d.nsField; sCrowd += d.nsHorde; sTiers += d.nsTiers;
            agentsSum += d.horde.size();
            agentsMax = Math.max(agentsMax, d.horde.size());
            huntSum += d.horde.hunting();
            boolean nearTick = tk % HordeWire.NEAR_EVERY == 0, farTick = tk % HordeWire.FAR_EVERY == 0;
            if (!nearTick && !farTick) continue;
            List<long[]> vis = new ArrayList<>();
            for (int i = 0; i < d.horde.size(); i++) {
                double dd = Math.hypot(d.horde.x(i) - p[0], d.horde.z(i) - p[2]);
                if (dd <= 96) vis.add(new long[]{(long) (dd * 100), d.horde.id(i)});
            }
            vis.sort(Comparator.comparingLong(v -> v[0]));
            int[] ids = new int[Math.min(tune.localCap + tune.figureExtra, vis.size())];
            int n = 0;
            for (int k = 0; k < ids.length; k++) {
                boolean near = vis.get(k)[0] < HordeWire.NEAR * 100;
                if (near ? nearTick : farTick) ids[n++] = (int) vis.get(k)[1];
            }
            Arrays.sort(ids, 0, n);
            wire.reset();
            wire.write((int) p[0], (int) p[2], tk, d.horde, ids, n, known::contains);
            for (int k = 0; k < n; k++) known.add(ids[k]);
            wireBytes += wire.length() + 8;
        }
        long[] sorted = total.clone();
        Arrays.sort(sorted);
        double mean = Arrays.stream(total).average().orElse(0) / 1e6;
        System.out.printf("one player, walking cap %d, figureView %.0f, %d ticks%n", tune.localCap, tune.figureView, ticks);
        System.out.printf("horde tick mean %.3f ms, p50 %.3f, p95 %.3f, p99 %.3f, max %.3f%n", mean,
                sorted[ticks / 2] / 1e6, sorted[ticks * 95 / 100] / 1e6, sorted[ticks * 99 / 100] / 1e6, sorted[ticks - 1] / 1e6);
        System.out.printf("agents mean %.0f max %d, hunting mean %.0f, figures stepped out %d (evicted %d, %d unseen in reach), materialized %d%n",
                agentsSum / (double) ticks, agentsMax, huntSum / (double) ticks, d.figureHandoffs, d.figureEvictions,
                d.figureEvictionsNear, d.materializedTotal);
        System.out.printf("split means: nav %.3f, field %.3f, crowd %.3f, tiers %.3f ms%n", sNav / 1e6 / ticks, sField / 1e6 / ticks,
                sCrowd / 1e6 / ticks, sTiers / 1e6 / ticks);
        System.out.printf("wire %.1f kB/s%n", wireBytes / (ticks / 20.0) / 1000);
    }

    /**
     * R7 B1 part 2: the heap scene. 450 hunters at a 3-high wall one block thick with the player 12 blocks past it,
     * heaping, cresting and dropping the whole run; -Dheaps=false for the height-only piles of before. Tick times,
     * the most roles at once and the wire for every body within 96 (role bits ride in the state byte).
     */
    static void runWall(int ticks) {
        VoxelTerrain t = new VoxelTerrain(0, 60, 0, 112, 20, 96);
        t.fill(0, 60, 0, 111, 63, 95, true);
        t.fill(56, 64, 0, 56, 66, 95, true);
        HordeTuning tune = new HordeTuning();
        HordeDirector d = new HordeDirector(t, tune, new HordeDirector.Host() {
            public boolean elite(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) { return false; }
            public int elitesNear(int player) { return 0; }
            public int elites() { return 0; }
            public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx < 7 && cz < 6; }
        }, 7);
        d.horde.heapRoles = !"false".equals(System.getProperty("heaps"));
        double[] p = {68.5, 64, 48.5};
        d.setPlayers(p, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        Random r = new Random(3);
        for (int made = 0; made < 450; ) {
            int x = 2 + r.nextInt(50), z = 2 + r.nextInt(92);
            if (d.horde.add(x + r.nextFloat(), 64, z + r.nextFloat(), r.nextLong(), 20) >= 0) made++;
        }
        HordeWire wire = new HordeWire();
        Set<Integer> known = new HashSet<>();
        long[] total = new long[ticks];
        long wireBytes = 0, sCrowd = 0;
        int maxRoles = 0, maxBrace = 0, over = 0;
        for (int tk = 0; tk < ticks; tk++) {
            // Bodies that got over go back to the near side, so the heap keeps working the whole run.
            for (int i = 0; i < d.horde.size(); i++)
                if (d.horde.x(i) > 64 && d.horde.pileRole(i) < 0) { d.horde.remove(d.horde.id(i)); i--; over++; }
            while (d.horde.size() < 450) {
                int x = 2 + r.nextInt(20), z = 2 + r.nextInt(92);
                d.horde.add(x + r.nextFloat(), 64, z + r.nextFloat(), r.nextLong(), 20);
            }
            long t0 = System.nanoTime();
            d.tick(1);
            total[tk] = System.nanoTime() - t0;
            sCrowd += d.nsHorde;
            int roles = 0, brace = 0;
            for (int i = 0; i < d.horde.size(); i++) {
                int ro = d.horde.pileRole(i);
                if (ro >= 0) roles++;
                if (ro == 0) brace++;
            }
            maxRoles = Math.max(maxRoles, roles);
            maxBrace = Math.max(maxBrace, brace);
            boolean nearTick = tk % HordeWire.NEAR_EVERY == 0, farTick = tk % HordeWire.FAR_EVERY == 0;
            if (!nearTick && !farTick) continue;
            int[] ids = new int[d.horde.size()];
            int n = 0;
            for (int i = 0; i < d.horde.size(); i++) {
                double dd = Math.hypot(d.horde.x(i) - p[0], d.horde.z(i) - p[2]);
                if (dd > 96) continue;
                if (dd < HordeWire.NEAR ? nearTick : farTick) ids[n++] = d.horde.id(i);
            }
            Arrays.sort(ids, 0, n);
            wire.reset();
            wire.write((int) p[0], (int) p[2], tk, d.horde, ids, n, known::contains);
            for (int k = 0; k < n; k++) known.add(ids[k]);
            wireBytes += wire.length() + 8;
        }
        long[] sorted = total.clone();
        Arrays.sort(sorted);
        System.out.printf("wall scene, heap roles %s, %d ticks: horde tick mean %.3f ms, p50 %.3f, p95 %.3f, p99 %.3f, max %.3f; crowd %.3f%n",
                d.horde.heapRoles ? "on" : "off", ticks, Arrays.stream(total).average().orElse(0) / 1e6, sorted[ticks / 2] / 1e6,
                sorted[ticks * 95 / 100] / 1e6, sorted[ticks * 99 / 100] / 1e6, sorted[ticks - 1] / 1e6, sCrowd / 1e6 / ticks);
        System.out.printf("over the wall %d, most roles at once %d (braces %d), wire %.1f kB/s%n", over, maxRoles, maxBrace,
                wireBytes / (ticks / 20.0) / 1000);
    }

    static void walk(double[] p, int tk) {
        double ang = tk * 0.12 / 160.0; // ~0.12 blocks/tick round a circle of radius 160
        double cx = 256, cz = 256;
        double[] off = {0, 0, 6, 6, -6, 4};
        for (int k = 0; k < 3; k++) {
            p[k * 3] = cx + Math.cos(ang) * 136 + off[k * 2];
            p[k * 3 + 2] = cz + Math.sin(ang) * 136 + off[k * 2 + 1];
        }
        p[9] = 400 + 40 * Math.sin(tk / 300.0);
        p[11] = 380;
    }

    /** Seeded, so a run is the same every time (the CI gate). */
    static final Random MELEE = new Random(5);

    static void demote(HordeDirector d, List<float[]> ents, double[] p, int[] kills) {
        for (int i = ents.size() - 1; i >= 0; i--) {
            float[] e = ents.get(i);
            double best = 1e9;
            for (int pl = 0; pl < 4; pl++) best = Math.min(best, Math.hypot(e[0] - p[pl * 3], e[2] - p[pl * 3 + 2]));
            if (best > 32) { d.demote(e[0], e[1], e[2], 1, e[3]); ents.remove(i); }
            else if (i % 60 == 0 && MELEE.nextFloat() < 0.02f) { ents.remove(i); kills[0]++; } // the odd entity killed in melee
        }
    }

    /**
     * Horde rework W5 scenario ({@code java HordeBench 2400 --melee}): four players stand in the city's streets and the
     * crowd (a thousand agents, nobody made an entity: the world after W4) comes for them and fights in the sim. Runs the
     * same seeded scene twice, with the fighting off and on, and prints the tick both ways and what the fighting did.
     */
    static final class Melee {
        /** A host that takes every blow and every grab (the bite and the hold come as they would in game). */
        static final class Counter implements Combat.Host {
            long hits, grabs;
            public boolean clearLine(int player, double x, double y, double z) { return true; }
            public boolean agentHit(int player, int agentId, float damage, long seed, boolean grab) {
                if (grab) grabs++; else hits++;
                return true;
            }
        }

        static void run(int ticks, int W) {
            double[] off = scene(ticks, W, false), on = scene(ticks, W, true);
            System.out.printf("melee, combat off: tick mean %.3f  p99 %.3f  max %.3f; crowd split %.3f%n", off[0], off[1], off[2], off[3]);
            System.out.printf("melee, combat on:  tick mean %.3f  p99 %.3f  max %.3f; crowd split %.3f%n", on[0], on[1], on[2], on[3]);
            System.out.printf("combat cost: mean %+.3f ms, p99 %+.3f ms (budget +0.15 / +0.40)%n", on[0] - off[0], on[1] - off[1]);
        }

        static double[] scene(int ticks, int W, boolean fight) {
            VoxelTerrain t = HordeBench.city(W);
            HordeTuning tune = new HordeTuning();
            tune.simCombat = fight;
            HordeDirector.Host host = new HordeDirector.Host() {
                public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx < W / 16 && cz < W / 16; }
            };
            HordeDirector d = new HordeDirector(t, tune, host, 7);
            Counter c = new Counter();
            d.horde.combat().setHost(c);
            for (int cx = 0; cx < W / 32; cx++)
                for (int cz = 0; cz < W / 32; cz++) {
                    d.city.addCell(cx, cz, 0.5f);
                    d.city.add(CityField.key(cx, cz), 120);
                }
            // Four players in the streets between blocks, two of them side by side.
            double[] p = {258, 64, 258, 261, 64, 258, 194, 64, 322, 322, 64, 130};
            d.setPlayers(p, 4);
            Random r = new Random(13);
            long[] total = new long[ticks];
            long crowd = 0, evBytes = 0;
            int warm = 400;
            for (int tk = 0; tk < warm + ticks; tk++) {
                d.setPlayers(p, 4);
                if (tk % 200 == 100) d.noise(p[0], p[1], p[2], 64, 1f, 60);
                long t0 = System.nanoTime();
                d.tick(1);
                long dt = System.nanoTime() - t0;
                // The players fight back: a blow a second each on the nearest body in reach.
                if (fight && tk % 20 < 4) {
                    int pl = tk % 20;
                    int id = d.horde.raycast(p[pl * 3], p[pl * 3 + 1] + 1.6, p[pl * 3 + 2], r.nextGaussian(), -0.2, r.nextGaussian(), 3);
                    if (id >= 0) {
                        int i = d.horde.index(id);
                        d.horde.hurtAt(id, 7, d.horde.x(i), d.horde.y(i) + 0.3 + r.nextDouble() * 1.5, d.horde.z(i), 1, 0, pl);
                    }
                }
                d.horde.drainDeaths((int id, float x, float y, float z, long s, int k, byte cause, byte lost) -> { });
                d.horde.drainPushes((x, y, z, n) -> { });
                // HordeEventPacket bytes each player would get (events within 64 blocks; header + ~4 bytes an event).
                Combat.Log log = d.horde.combat().log;
                for (int pl = 0; pl < 4 && tk >= warm; pl++) {
                    int n = 0;
                    for (int k = 0; k < log.n; k++)
                        if (Math.hypot(log.x[k] - p[pl * 3], log.z[k] - p[pl * 3 + 2]) <= 64) n++;
                    if (n > 0) evBytes += 6 + 4L * Math.min(n, 64);
                }
                d.horde.combat().log.clear();
                if (tk >= warm) { total[tk - warm] = dt; crowd += d.nsHorde; }
            }
            long[] s = total.clone();
            Arrays.sort(s);
            double mean = HordeBench.mean(total);
            if (fight) {
                Combat cb = d.horde.combat();
                System.out.printf("melee: agents %d, hits landed %d (%.2f/s), grabs %d, lunges %d, limbs lost %d, deaths %d melee%n",
                        d.horde.size(), c.hits, c.hits / ((warm + ticks) / 20.0), c.grabs, cb.lunges, cb.limbs, cb.deaths[Combat.MELEE]);
                System.out.printf("melee: event packets %.2f kB/s a player (target under 2)%n", evBytes / 4.0 / (ticks / 20.0) / 1000);
            }
            return new double[]{mean, s[(int) (ticks * 0.99)] / 1e6, s[ticks - 1] / 1e6, crowd / 1e6 / ticks};
        }
    }
}
