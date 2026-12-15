import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.dressing.BoxCity;
import com.jams.relicforge.core.dressing.Dresser;
import com.jams.relicforge.core.dressing.Placement;

import java.util.List;

/**
 * Bloom dressing benchmark (thread G performance plan): plans every section of a 512x512 box city at each stage and
 * reports the cost per chunk (target 0.3 ms) and how much each section grows. Sections with no covered air are skipped
 * the way the game skips them from the palette. Run: ./run.sh
 */
public class DressBench {
    public static void main(String[] a) {
        int size = a.length > 0 ? Integer.parseInt(a[0]) : 512;
        BoxCity city = new BoxCity(size, 42);
        CitySite[] sites = {CitySite.HOME, CitySite.HOSPITAL, CitySite.INDUSTRIAL, CitySite.MILITARY, CitySite.METRO};
        for (int warm = 0; warm < 2; warm++) run(city, size, sites, warm == 1);
    }

    static void run(BoxCity city, int size, CitySite[] sites, boolean print) {
        for (int stage = 1; stage <= 3; stage++) {
            long t0 = System.nanoTime();
            int chunks = 0, sections = 0, blocks = 0, faces = 0, features = 0, maxBlocks = 0; long avail = 0, cells = 0;
            for (int cx = 0; cx < size; cx += 16) for (int cz = 0; cz < size; cz += 16) {
                chunks++;
                CitySite s = sites[((cx >> 4) * 31 + (cz >> 4)) % sites.length];
                for (int sy = -16; sy < 64; sy += 16) {
                    if (!anyCoveredAir(city, cx, sy, cz)) continue;
                    sections++;
                    for (int x = cx; x < cx + 16; x++) for (int y = sy; y < sy + 16; y++) for (int z = cz; z < cz + 16; z++) {
                        if (!city.air(x, y, z) || !city.covered(x, y, z)) continue;
                        cells++;
                        for (int[] d : Placement.DIR) if (city.solid(x + d[0], y + d[1], z + d[2])) avail++;
                    }
                    List<Placement> p = Dresser.plan(city, cx, sy, cz, s, stage, 99L ^ cx * 31L ^ cz);
                    blocks += p.size();
                    maxBlocks = Math.max(maxBlocks, p.size());
                    for (Placement q : p) {
                        if (q.growth() == com.jams.relicforge.core.dressing.Growth.FILM) faces += Integer.bitCount(q.data());
                        else features++;
                    }
                }
            }
            double ms = (System.nanoTime() - t0) / 1e6;
            if (print) System.out.printf("stage %d: %d chunks, %d sections planned, %.3f ms/chunk, %.3f ms/section; per section %.1f blocks (max %d), %.1f features, %.1f film faces%n",
                    stage, chunks, sections, ms / chunks, ms / Math.max(1, sections), blocks / (double) sections, maxBlocks,
                    features / (double) sections, faces / (double) sections);
            if (print) System.out.printf("         surface faces per section %.1f, film covers %.1f%%, open cells %.0f, features per 100 open cells %.2f%n",
                    avail / (double) sections, 100.0 * faces / avail, cells / (double) sections, 100.0 * features / cells);
        }
    }

    /** Stand-in for the palette check: does the section hold any covered air at all? */
    static boolean anyCoveredAir(BoxCity c, int sx, int sy, int sz) {
        for (int x = sx; x < sx + 16; x += 2) for (int z = sz; z < sz + 16; z += 2) for (int y = sy; y < sy + 16; y += 2)
            if (c.air(x, y, z) && c.covered(x, y, z)) return true;
        return false;
    }
}
