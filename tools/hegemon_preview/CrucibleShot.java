import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.hegemon.CrucibleJobs;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonLattice;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.random.SeededRandom;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline pictures of a Crucible (part 3, step 5): the hall from {@link CruciblePlan} with its conduits, and what a
 * Hegemon would have built in it after a few rounds of {@link HegemonLattice#next} (a high core in the middle to make it
 * build a way up). Two views: from the entry at eye height, and from above with the roof cut away. A voxel ray caster:
 * chitin by a dim light from above, comb and conduits glowing in the Hive's colour, lattice a lighter violet.
 *
 * <p>Usage: java CrucibleShot out.png strain seed [rounds]
 */
public class CrucibleShot {
    static final byte AIR = 0, SHELL = 1, COMB = 2, LATTICE = 3, CONDUIT = 4, BUILT = 5, HALF = 6, GROUND = 7, LENS = 8, MEMBRANE = 9,
            VALVE = 10, HEART = 11;
    /** The section view: everything south of this z is cut away (Integer.MIN_VALUE: none). */
    static int cutZ = Integer.MIN_VALUE;
    static boolean section;

    static int r, h, ox, oz, sx, sy, sz;
    static double gain = 1;
    static byte[] grid;

    static int idx(int x, int y, int z) {
        int i = x - ox, j = y + CruciblePlan.UNDER, k = z - oz;
        if (i < 0 || j < 0 || k < 0 || i >= sx || j >= sy || k >= sz) return -1;
        return (i * sy + j) * sz + k;
    }

    static byte at(int x, int y, int z) {
        int i = idx(x, y, z);
        return i < 0 ? AIR : grid[i];
    }

    static void set(int x, int y, int z, byte b) {
        int i = idx(x, y, z);
        if (i >= 0) grid[i] = b;
    }

    public static void main(String[] a) throws Exception {
        int strain = Integer.parseInt(a[1]);
        long seed = Long.parseLong(a[2]);
        int rounds = a.length > 3 ? Integer.parseInt(a[3]) : 10;
        CruciblePlan.Plan p = CruciblePlan.plan(strain, seed);
        r = p.radius();
        h = p.height();
        ox = Math.min(p.cx() - r - 4, CruciblePlan.ROOM_X0 - 3);
        oz = p.cz() - r - 4;
        sx = p.cx() + r + 5 - ox;
        sz = 2 * r + 9;
        sy = h + 8 + CruciblePlan.UNDER;
        grid = new byte[sx * sy * sz];
        for (int x = ox; x < ox + sx; x++) {
            for (int z = oz; z < oz + sz; z++) {
                for (int y = -CruciblePlan.UNDER; y < h + 5; y++) {
                    CruciblePlan.Block b = p.block(x, y, z);
                    set(x, y, z, switch (b) {
                        case SHELL -> SHELL;
                        case COMB -> COMB;
                        case LATTICE -> LATTICE;
                        case HALF -> HALF;
                        case LENS -> LENS;
                        case MEMBRANE -> MEMBRANE;
                        default -> AIR;
                    });
                }
            }
        }
        for (CruciblePlan.Conduit c : p.conduits()) {
            for (int[] cell : c.cells()) set(cell[0], 0, cell[1], CONDUIT);
            set(c.valve()[0], 0, c.valve()[1], VALVE);
        }
        // A Hegemon in the middle with a core high up and one low, one player keeping away and one at its body: what it
        // builds over a few rounds (rf263: every piece with a job).
        SeededRandom rng = new SeededRandom(seed ^ 0x51);
        V3 body = new V3(p.cx() + 4, 0, 3);
        List<V3> cores = List.of(body.add(new V3(0, Math.min(h - 8, 8 + Hegemon.span(strain) * 0.5), 0)), body.add(new V3(2, 4, 0)));
        List<CrucibleJobs.Player> players = List.of(new CrucibleJobs.Player(p.cx() - r * 0.6, -6, CrucibleJobs.ANSWER_AFTER, 0),
                new CrucibleJobs.Player(body.x() + Hegemon.span(strain) * 0.45 + 2, body.z() - 6, 0, CrucibleJobs.ANSWER_AFTER));
        List<HegemonLattice.Piece> standing = new ArrayList<>();
        for (int i = 0; i < rounds; i++) {
            for (HegemonLattice.Piece piece : CrucibleJobs.next(p, rng, cores, body, Hegemon.span(strain) * 0.45, standing, players, true, 2)) {
                standing.add(piece);
                if (standing.size() > HegemonLattice.MAX_STANDING) standing.remove(0);
            }
        }
        int built = 0;
        for (HegemonLattice.Piece piece : standing) {
            for (int[] b : piece.blocks()) {
                if (at(b[0], b[1], b[2]) != AIR) continue;
                set(b[0], b[1], b[2], b[3] == 1 ? HALF : BUILT);
                built++;
            }
            int[] heart = CrucibleJobs.heart(piece);
            if (heart != null && at(heart[0], heart[1], heart[2]) == AIR) set(heart[0], heart[1], heart[2], HEART);
        }
        // The stair from the antechamber up to the gallery (furnished in game).
        for (com.jams.relicforge.core.blight.works.HoldStair.Cell c : com.jams.relicforge.core.blight.works.HoldStair.cells(CruciblePlan.GALLERY_Y - 1, 0)) {
            set(CruciblePlan.STAIR_X + c.dx(), c.y(), CruciblePlan.STAIR_Z + c.dz(), c.kind() == com.jams.relicforge.core.blight.works.HoldStair.Kind.STEP || c.kind() == com.jams.relicforge.core.blight.works.HoldStair.Kind.LANDING ? HALF : SHELL);
        }
        // A Tessellate's dropped floor: a few cells open onto the undercroft.
        for (int k = 0; k < 5; k++) {
            double ang = 2.2 + k * 0.32, d = r * 0.45;
            int hx = (int) Math.round(p.cx() + Math.cos(ang) * d), hz = (int) Math.round(p.cz() + Math.sin(ang) * d);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                if (Math.hypot(dx, dz) > 2.5 || p.conduit(hx + dx, hz + dz, 1) || !Double.isNaN(p.rampSurface(hx + dx + 0.5, hz + dz + 0.5))) continue;
                for (int y = -1; y >= -2; y--) set(hx + dx, y, hz + dz, AIR);
            }
        }
        System.out.println(standing.size() + " pieces, " + built + " lattice blocks: "
                + standing.stream().map(s -> s.kind().name().toLowerCase()).toList());
        int W = 960, H = 540;
        BufferedImage img = new BufferedImage(W * 2, H * 2, BufferedImage.TYPE_INT_RGB);
        int col = Aspect.HOLLOW.colour;
        // From the entry, eye height, looking in and a little up.
        render(img, 0, 0, W, H, new double[]{7.5, 1.7, 0.5}, new double[]{p.cx(), 10, 0.5}, 75, false, col);
        // From above and behind the entry, the roof cut away.
        render(img, W, 0, W, H, new double[]{-r * 0.1, h + r * 0.75, -r * 0.75}, new double[]{p.cx(), 0, 0}, 66, true, col);
        // A section through the middle (the south half cut away): the undercroft, a ramp, the rooms.
        cutZ = p.cz();
        section = true;
        render(img, 0, H, W, H, new double[]{p.cx() * 0.4, 1, p.cz() - r * 1.6}, new double[]{p.cx() * 0.4, -1, p.cz()}, 52, false, col);
        section = false;
        cutZ = Integer.MIN_VALUE;
        // The antechamber, from inside: its door, the stair up to the gallery.
        render(img, W, H, W, H, new double[]{CruciblePlan.ROOM_X1 - 0.5, 1.7, -5}, new double[]{CruciblePlan.STAIR_X, 3, CruciblePlan.STAIR_Z + 2}, 80, false, col);
        ImageIO.write(img, "png", new File(a[0]));
    }

    static void render(BufferedImage img, int x0, int y0, int W, int H, double[] eye, double[] look, double fov, boolean cut, int col) {
        double[] f = norm(sub(look, eye));
        double[] right = norm(cross(f, new double[]{0, 1, 0}));
        double[] up = cross(right, f);
        double t = Math.tan(Math.toRadians(fov / 2));
        int cutY = h - h / 3 - 1;
        gain = cut ? 1.9 : section ? 2.6 : 1.2;
        for (int py = 0; py < H; py++) {
            for (int px = 0; px < W; px++) {
                double u = (2 * (px + 0.5) / W - 1) * t * W / H, v = (1 - 2 * (py + 0.5) / H) * t;
                double[] d = norm(new double[]{f[0] + right[0] * u + up[0] * v, f[1] + right[1] * u + up[1] * v, f[2] + right[2] * u + up[2] * v});
                img.setRGB(x0 + px, y0 + py, trace(eye, d, cut, cutY, col));
            }
        }
    }

    static int trace(double[] o, double[] d, boolean cut, int cutY, int col) {
        int x = (int) Math.floor(o[0]), y = (int) Math.floor(o[1]), z = (int) Math.floor(o[2]);
        int stx = d[0] > 0 ? 1 : -1, sty = d[1] > 0 ? 1 : -1, stz = d[2] > 0 ? 1 : -1;
        double tdx = Math.abs(1 / d[0]), tdy = Math.abs(1 / d[1]), tdz = Math.abs(1 / d[2]);
        double tx = (d[0] > 0 ? x + 1 - o[0] : o[0] - x) * tdx, ty = (d[1] > 0 ? y + 1 - o[1] : o[1] - y) * tdy, tz = (d[2] > 0 ? z + 1 - o[2] : o[2] - z) * tdz;
        int face = 1;
        double dist = 0;
        for (int i = 0; i < 900; i++) {
            byte b = at(x, y, z);
            if (cut && y >= cutY) b = AIR;
            if (z < cutZ) b = AIR;
            if (b == MEMBRANE && ((x + y + z) & 1) == 0) b = AIR; // see-through
            if (b == HALF) {
                // A slab: hit only its lower half.
                double hy = o[1] + d[1] * dist;
                if (hy - y > 0.5 && face != 1) b = AIR;
            }
            if (b != AIR) return shade(b, face, d, dist, col, x, y, z);
            if (tx < ty && tx < tz) {
                x += stx;
                dist = tx;
                tx += tdx;
                face = 0;
            } else if (ty < tz) {
                y += sty;
                dist = ty;
                ty += tdy;
                face = 1;
            } else {
                z += stz;
                dist = tz;
                tz += tdz;
                face = 2;
            }
            if (dist > 220) break;
        }
        return 0x05050a;
    }

    static int shade(byte b, int face, double[] d, double dist, int col, int x, int y, int z) {
        double cr = ((col >> 16) & 255) / 255.0, cg = ((col >> 8) & 255) / 255.0, cb = (col & 255) / 255.0;
        double light = face == 1 ? (d[1] < 0 ? 1.0 : 0.45) : face == 0 ? 0.7 : 0.58;
        double fog = Math.exp(-dist / 140);
        double rr, gg, bb;
        switch (b) {
            case COMB -> {
                rr = cr;
                gg = cg;
                bb = cb;
                light = 1;
            }
            case LENS, HEART, VALVE -> {
                rr = Math.min(1, cr * 0.6 + 0.6);
                gg = Math.min(1, cg * 0.6 + 0.6);
                bb = Math.min(1, cb * 0.6 + 0.6);
                light = 1.6;
            }
            case MEMBRANE -> {
                rr = cr * 0.6;
                gg = cg * 0.6;
                bb = cb * 0.7;
                light = 0.9;
            }
            case CONDUIT -> {
                rr = cr * 1.2 + 0.2;
                gg = cg * 1.2 + 0.2;
                bb = cb * 1.2 + 0.2;
                light = 1;
            }
            case LATTICE -> {
                rr = 0.2;
                gg = 0.2;
                bb = 0.3;
            }
            case GROUND -> {
                double n = (((x * 73856093) ^ (z * 83492791)) & 15) / 15.0 * 0.05;
                rr = 0.28 + n;
                gg = 0.34 + n;
                bb = 0.26 + n;
            }
            case BUILT, HALF -> {
                boolean seam = ((x + y + z) & 3) == 0;
                rr = seam ? cr * 0.8 : 0.3;
                gg = seam ? cg * 0.8 : 0.3;
                bb = seam ? cb * 0.8 : 0.42;
            }
            default -> {
                double n = (((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) & 15) / 15.0 * 0.04;
                rr = 0.085 + n;
                gg = 0.085 + n;
                bb = 0.13 + n;
            }
        }
        // The hall's own light: the floor near the conduits and comb is lit a little more.
        double k = light * fog * gain;
        int R = (int) Math.min(255, rr * k * 255 + 4), G = (int) Math.min(255, gg * k * 255 + 4), B = (int) Math.min(255, bb * k * 255 + 8);
        return R << 16 | G << 8 | B;
    }

    static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }
}
