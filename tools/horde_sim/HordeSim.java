import com.jams.relicforge.core.horde.*;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Offline horde sim (brief B step 1): runs core.horde on made-up terrain and draws top-down frames (plus a side cut
 * for the wall) so the crowd's pouring and piling can be judged before anything goes in game.
 *   java HordeSim <scenario> <outDir>     scenarios: pour, choke, wall, city
 */
public class HordeSim {
    static final int PX = 8;

    public static void main(String[] a) throws Exception {
        String sc = a[0];
        File out = new File(a[1]);
        out.mkdirs();
        switch (sc) {
            case "pour" -> pour(out);
            case "choke" -> choke(out);
            case "wall" -> wall(out);
            case "city" -> city(out);
            case "swarm" -> swarm(out);
            default -> throw new IllegalArgumentException(sc);
        }
    }

    // ------------------------------------------------------------------ host stub

    static class FakeHost implements HordeDirector.Host {
        final List<float[]> ents = new ArrayList<>(); // x y z seed? hp player
        boolean promoteOn;
        public boolean elite(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) {
            if (!promoteOn) return false;
            ents.add(new float[]{x, y, z, hp, player});
            return true;
        }
        public int elitesNear(int player) {
            int n = 0;
            for (float[] e : ents) if ((int) e[4] == player) n++;
            return n;
        }
        public int elites() { return ents.size(); }
        public boolean navAllowed(int cx, int cz) { return true; }
    }

    // ------------------------------------------------------------------ scenarios

    static VoxelTerrain ground(int sx, int sz) {
        VoxelTerrain t = new VoxelTerrain(0, 60, 0, sx, 20, sz);
        t.fill(0, 60, 0, sx - 1, 63, sz - 1, true); // floor top at y=63, stand at 64
        return t;
    }

    /** A room full of infected, one door, a player down the street. */
    static void pour(File out) throws Exception {
        int W = 72, H = 48;
        VoxelTerrain t = ground(W, H);
        // Room 4..27 x 8..39, walls 4 high, door 2 wide on the east wall.
        box(t, 4, 8, 27, 39, 4);
        t.fill(27, 64, 22, 27, 67, 23, false);
        HordeTuning tune = tuning();
        FakeHost host = new FakeHost();
        HordeDirector d = new HordeDirector(t, tune, host, 1);
        double[] p = {64.5, 64, 22.5};
        d.setPlayers(p, 1);
        warm(d);
        Random r = new Random(5);
        fillAgents(d, r, 5, 9, 26, 38, 260);
        run(d, out, W, H, 0, 420, 2, null, p, null, -1);
    }

    /** A street that narrows to a 3-wide gap: the crowd backs up, then streams through. */
    static void choke(File out) throws Exception {
        int W = 96, H = 40;
        VoxelTerrain t = ground(W, H);
        t.fill(0, 64, 0, W - 1, 68, 8, true);
        t.fill(0, 64, 31, W - 1, 68, H - 1, true);
        // The choke: buildings close the street to 3 wide at x 44..52.
        t.fill(44, 64, 9, 52, 68, 18, true);
        t.fill(44, 64, 22, 52, 68, 30, true);
        HordeTuning tune = tuning();
        HordeDirector d = new HordeDirector(t, tune, new FakeHost(), 2);
        double[] p = {90.5, 64, 20.5};
        d.setPlayers(p, 1);
        warm(d);
        fillAgents(d, new Random(3), 2, 10, 36, 29, 420);
        run(d, out, W, H, 0, 600, 2, null, p, null, -1);
    }

    /** A 5-high wall between the crowd and a player: they heap against it and pour over. Top view + side cut. */
    static void wall(File out) throws Exception {
        int W = 80, H = 36;
        VoxelTerrain t = ground(W, H);
        // Side walls keep it a corridor; the wall at x 48..49, 5 high, standable on top (2 thick).
        t.fill(0, 64, 0, W - 1, 72, 0, true);
        t.fill(0, 64, H - 1, W - 1, 72, H - 1, true);
        t.fill(48, 64, 1, 49, 68, H - 2, true);
        HordeTuning tune = tuning();
        HordeDirector d = new HordeDirector(t, tune, new FakeHost(), 3);
        double[] p = {72.5, 64, 18.5};
        d.setPlayers(p, 1);
        warm(d);
        fillAgents(d, new Random(4), 2, 2, 30, H - 3, 520);
        run(d, out, W, H, 0, 900, 3, t, p, null, 18);
    }

    /** 900 close in on one player on open ground: they ring it flat, never dome over it. Top view + side cut. */
    static void swarm(File out) throws Exception {
        int W = 96, H = 96;
        VoxelTerrain t = ground(W, H);
        HordeDirector d = new HordeDirector(t, tuning(), new FakeHost(), 5);
        double[] p = {48.5, 64, 48.5};
        d.setPlayers(p, 1);
        warm(d);
        Random r = new Random(5);
        fillAgents(d, r, 2, 2, 93, 12, 450);
        fillAgents(d, r, 2, 83, 93, 93, 450);
        run(d, out, W, H, 0, 600, 3, t, p, null, 48);
    }

    /** A city block grid: counts far away, agents near the player, entities close; a gunshot draws a crowd. */
    static void city(File out) throws Exception {
        int W = 256, H = 256;
        VoxelTerrain t = ground(W, H);
        // 6x6 blocks of buildings (32-block grid, 8-wide streets), each a shell with a door per side.
        for (int bx = 0; bx < 8; bx++)
            for (int bz = 0; bz < 8; bz++) {
                int x0 = bx * 32 + 4, z0 = bz * 32 + 4, x1 = x0 + 23, z1 = z0 + 23;
                box(t, x0, z0, x1, z1, 6);
                int mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
                t.fill(mx, 64, z0, mx + 1, 65, z0, false);
                t.fill(mx, 64, z1, mx + 1, 65, z1, false);
                t.fill(x0, 64, mz, x0, 65, mz + 1, false);
                t.fill(x1, 64, mz, x1, 65, mz + 1, false);
            }
        HordeTuning tune = tuning();
        tune.flowRadius = 72; tune.foldRadius = 88; tune.navRadiusChunks = 6;
        FakeHost host = new FakeHost();
        host.promoteOn = true;
        HordeDirector d = new HordeDirector(t, tune, host, 4);
        Random r = new Random(9);
        for (int cx = 0; cx < 8; cx++)
            for (int cz = 0; cz < 8; cz++) {
                d.city.addCell(cx, cz, 0.6f);
                d.city.add(CityField.key(cx, cz), 30 + r.nextInt(50));
            }
        double[] p = {30, 64, 28};
        d.setPlayers(p, 1);
        long pop0 = d.population(0);
        System.out.println("population " + pop0);
        // The player walks east along the street at z=28 then south; fires at t=500.
        run(d, out, W, H, 0, 1200, 4, null, p, host, -1);
        System.out.println("population after " + d.population(host.ents.size()) + " (kills " + kills + ")");
    }

    static int kills;

    /** -Dtune=pressure=0.03,cellCap=1.5 overrides tuning fields (for sweeps). */
    static HordeTuning tuning() {
        HordeTuning t = new HordeTuning();
        String o = System.getProperty("tune");
        if (o != null && !o.isEmpty()) for (String kv : o.split(",")) {
            String[] p = kv.split("=");
            try {
                var f = HordeTuning.class.getField(p[0]);
                if (f.getType() == double.class) f.setDouble(t, Double.parseDouble(p[1]));
                else if (f.getType() == int.class) f.setInt(t, Integer.parseInt(p[1]));
                else f.setFloat(t, Float.parseFloat(p[1]));
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }
        return t;
    }

    static void box(VoxelTerrain t, int x0, int z0, int x1, int z1, int h) {
        t.fill(x0, 64, z0, x1, 63 + h, z0, true);
        t.fill(x0, 64, z1, x1, 63 + h, z1, true);
        t.fill(x0, 64, z0, x0, 63 + h, z1, true);
        t.fill(x1, 64, z0, x1, 63 + h, z1, true);
    }

    static void warm(HordeDirector d) {
        for (int i = 0; i < 60; i++) d.tick(1);
    }

    static void fillAgents(HordeDirector d, Random r, int x0, int z0, int x1, int z1, int n) {
        int made = 0, tries = 0;
        while (made < n && tries++ < n * 20) {
            int x = x0 + r.nextInt(x1 - x0 + 1), z = z0 + r.nextInt(z1 - z0 + 1);
            int h = d.nav.nodeAt(x, 64, z);
            if (h < 0 || d.nav.y(h) != 64) continue;
            if (d.horde.add(x + r.nextFloat(), 64, z + r.nextFloat(), r.nextLong(), 20) >= 0) made++;
        }
    }

    // ------------------------------------------------------------------ run + draw

    static void run(HordeDirector d, File out, int W, int H, int from, int ticks, int every,
                    VoxelTerrain side, double[] p, FakeHost host, int cutZ) throws Exception {
        int frame = 0;
        long sum = 0, worst = 0;
        for (int tk = 0; tk < ticks; tk++) {
            if (host != null) cityScript(d, host, p, tk);
            d.tick(1);
            long ns = d.nsNav + d.nsField + d.nsHorde + d.nsTiers;
            sum += ns;
            worst = Math.max(worst, ns);
            if (tk % every == 0 && !Boolean.getBoolean("nodraw")) draw(d, out, frame++, W, H, side, p, host, tk, cutZ);
        }
        int crossed = 0;
        for (int i = 0; i < d.horde.size(); i++) if (Math.abs(d.horde.x(i) - p[0]) < 12) crossed++;
        System.out.printf("%d ticks, mean %.3f ms, worst %.3f ms, agents %d, within 12 of player %d%n", ticks, sum / 1e6 / ticks, worst / 1e6, d.horde.size(), crossed);
    }

    static void cityScript(HordeDirector d, FakeHost host, double[] p, int tk) {
        // Walk: east along z=28 to x=150, then south down x=150.
        double sp = 0.12;
        if (p[0] < 150) p[0] += sp; else if (p[2] < 200) p[2] += sp;
        d.setPlayers(p, 1);
        // Entities step at the player; demoted past 32 blocks; one shot every 8 ticks from t=500 kills the nearest.
        for (int i = host.ents.size() - 1; i >= 0; i--) {
            float[] e = host.ents.get(i);
            double dx = p[0] - e[0], dz = p[2] - e[2], dist = Math.hypot(dx, dz);
            if (dist > 32) { d.demote(e[0], e[1], e[2], 7, e[3]); host.ents.remove(i); continue; }
            if (dist > 1.8) { e[0] += (float) (dx / dist * 0.11); e[2] += (float) (dz / dist * 0.11); }
        }
        if (tk >= 500 && tk % 8 == 0 && !host.ents.isEmpty()) {
            host.ents.sort((a, b) -> Double.compare(Math.hypot(a[0] - p[0], a[2] - p[2]), Math.hypot(b[0] - p[0], b[2] - p[2])));
            host.ents.remove(0);
            kills++;
            if (tk % 40 == 0) d.noise(p[0], p[1], p[2], 64, 1f, 60);
        }
    }

    static final Color BG = new Color(0x1d1f21), FLOOR = new Color(0x3a3d40), WALL = new Color(0x8a8f94);

    static void draw(HordeDirector d, File out, int f, int W, int H, VoxelTerrain side, double[] p, FakeHost host,
                     int tk, int cutZ) throws Exception {
        int px = W > 128 ? 3 : PX;
        int sideH = side != null ? 16 * px : 0;
        BufferedImage im = new BufferedImage(W * px, H * px + sideH + 22, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, im.getWidth(), im.getHeight());
        VoxelTerrain t = (VoxelTerrain) d.nav.terrainView();
        for (int x = 0; x < W; x++)
            for (int z = 0; z < H; z++) {
                int top = t.top(x, z);
                g.setColor(top > 63 ? shade(WALL, (top - 64) / 10.0) : FLOOR);
                g.fillRect(x * px, z * px, px, px);
            }
        // City field counts (cells with no agents drawn as a tint + number).
        if (host != null) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            for (int c = 0; c < d.city.cells(); c++) {
                long k = d.city.keyOf(c);
                int cx = CityField.cellX(k) * 32, cz = CityField.cellZ(k) * 32;
                int n = d.city.countAt(c);
                g.setColor(new Color(120, 200, 90, Math.min(140, n * 2)));
                g.fillRect(cx * px, cz * px, 32 * px, 32 * px);
                g.setColor(new Color(220, 255, 200));
                g.drawString(String.valueOf(n), cx * px + 4, cz * px + 14);
            }
            g.setColor(new Color(255, 255, 255, 70));
            g.drawOval((int) ((p[0] - d.tune.flowRadius) * px), (int) ((p[2] - d.tune.flowRadius) * px), (int) (d.tune.flowRadius * 2 * px), (int) (d.tune.flowRadius * 2 * px));
            g.setColor(new Color(255, 80, 80, 90));
            g.drawOval((int) ((p[0] - d.tune.eliteRadius) * px), (int) ((p[2] - d.tune.eliteRadius) * px), (int) (d.tune.eliteRadius * 2 * px), (int) (d.tune.eliteRadius * 2 * px));
        }
        Horde h = d.horde;
        // Draw low agents first so a heap's top shows.
        Integer[] ord = new Integer[h.size()];
        for (int i = 0; i < ord.length; i++) ord[i] = i;
        java.util.Arrays.sort(ord, (a, b) -> Float.compare(h.y(a), h.y(b)));
        int dot = Math.max(3, px - 2);
        for (int i : ord) {
            int floor = d.nav.y(d.nav.nodeAt((int) Math.floor(h.x(i)), h.y(i), (int) Math.floor(h.z(i))));
            double lift = h.y(i) - floor;
            Color c = h.state(i) == Horde.CHASE ? new Color(230, 120, 60) : h.state(i) == Horde.REST ? new Color(120, 140, 170) : new Color(210, 200, 90);
            c = shade(c, Math.min(1, lift / 4.0));
            g.setColor(c);
            g.fillOval((int) (h.x(i) * px) - dot / 2, (int) (h.z(i) * px) - dot / 2, dot, dot);
        }
        if (host != null) {
            g.setColor(new Color(255, 60, 60));
            for (float[] e : host.ents) g.fillRect((int) (e[0] * px) - 3, (int) (e[2] * px) - 3, 6, 6);
        }
        // Player.
        g.setColor(new Color(90, 200, 255));
        g.fillOval((int) (p[0] * px) - 6, (int) (p[2] * px) - 6, 12, 12);
        g.setColor(Color.WHITE);
        g.drawOval((int) (p[0] * px) - 6, (int) (p[2] * px) - 6, 12, 12);
        // Side cut through z = cutZ +- 6: blocks and bodies by height.
        if (side != null) {
            int y0 = H * px;
            g.setColor(new Color(0x15171a));
            g.fillRect(0, y0, W * px, sideH);
            int base = 62;
            for (int x = 0; x < W; x++)
                for (int y = base; y < base + 16; y++)
                    if (side.solid(x, y, cutZ)) {
                        g.setColor(y <= 63 ? FLOOR : WALL);
                        g.fillRect(x * px, y0 + sideH - (y - base + 1) * px, px, px);
                    }
            for (int i : ord) {
                if (Math.abs(h.z(i) - cutZ) > 6) continue;
                double lift = h.y(i) - 64;
                g.setColor(shade(new Color(230, 120, 60), Math.min(1, lift / 5.0)));
                int sx = (int) (h.x(i) * px), sy = y0 + sideH - (int) ((h.y(i) - base) * px);
                g.fillRect(sx - 2, sy - 2 * px + 2, 4, 2 * px - 2);
            }
            g.setColor(new Color(90, 200, 255));
            g.fillRect((int) (p[0] * px) - 2, y0 + sideH - (int) ((p[1] - base + 2) * px), 5, 2 * px);
        }
        // Caption.
        g.setColor(new Color(0x111213));
        g.fillRect(0, im.getHeight() - 22, im.getWidth(), 22);
        g.setColor(new Color(0xd0d0d0));
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        String cap = String.format("t=%4d  agents %4d", tk, h.size());
        if (host != null) cap += String.format("  entities %2d  city %5d  kills %d", host.ents.size(), d.city.total(), kills);
        cap += String.format("  step %.2f ms", (d.nsNav + d.nsField + d.nsHorde + d.nsTiers) / 1e6);
        g.drawString(cap, 6, im.getHeight() - 7);
        g.dispose();
        ImageIO.write(im, "png", new File(out, String.format("f%04d.png", f)));
    }

    static Color shade(Color c, double up) {
        up = Math.max(0, Math.min(1, up));
        return new Color((int) (c.getRed() + (255 - c.getRed()) * up * 0.7), (int) (c.getGreen() + (255 - c.getGreen()) * up * 0.7), (int) (c.getBlue() + (255 - c.getBlue()) * up * 0.7));
    }
}
