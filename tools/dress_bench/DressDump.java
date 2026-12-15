import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.dressing.BoxCity;
import com.jams.relicforge.core.dressing.Dresser;
import com.jams.relicforge.core.dressing.Placement;

/**
 * Dumps one building storey of the test city with its growth, for tools/dress_bench/render.py: solid cells and the
 * real Dresser plan. Args: stage site x0 y0 z0 x1 y1 z1 [seed].
 */
public class DressDump {
    public static void main(String[] a) {
        int stage = Integer.parseInt(a[0]);
        CitySite site = CitySite.valueOf(a[1]);
        int x0 = Integer.parseInt(a[2]), y0 = Integer.parseInt(a[3]), z0 = Integer.parseInt(a[4]);
        int x1 = Integer.parseInt(a[5]), y1 = Integer.parseInt(a[6]), z1 = Integer.parseInt(a[7]);
        long seed = a.length > 8 ? Long.parseLong(a[8]) : 99L;
        BoxCity city = new BoxCity(128, 42);
        StringBuilder sb = new StringBuilder("{\"solid\":[");
        boolean first = true;
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            if (!city.solid(x, y, z)) continue;
            sb.append(first ? "" : ",").append('[').append(x).append(',').append(y).append(',').append(z).append(']');
            first = false;
        }
        sb.append("],\"growth\":[");
        first = true;
        for (int sx = Math.floorDiv(x0, 16) * 16; sx <= x1; sx += 16)
            for (int sy = Math.floorDiv(y0, 16) * 16; sy <= y1; sy += 16)
                for (int sz = Math.floorDiv(z0, 16) * 16; sz <= z1; sz += 16)
                    for (Placement p : Dresser.plan(city, sx, sy, sz, site, stage, seed)) {
                        if (p.x() < x0 || p.x() > x1 || p.y() < y0 || p.y() > y1 || p.z() < z0 || p.z() > z1) continue;
                        sb.append(first ? "" : ",").append(String.format("[%d,%d,%d,\"%s\",%d,%d]", p.x(), p.y(), p.z(), p.growth(), p.data(), p.tier()));
                        first = false;
                    }
        System.out.println(sb.append("]}"));
    }
}
