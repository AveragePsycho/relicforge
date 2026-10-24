import com.jams.relicforge.core.rank.FallenLadders;

/** Prints the Fallen Ladder sites round the origin for a world seed: "KIND x z house quarter" lines. */
public class SiteDump {
    public static void main(String[] a) {
        long seed = Long.parseLong(a[0]);
        int cells = Integer.parseInt(a[1]);
        for (int cx = -cells; cx < cells; cx++) {
            for (int cz = -cells; cz < cells; cz++) {
                FallenLadders.Site s = FallenLadders.site(seed, cx, cz, 30_000_000);
                if (s == null) continue;
                for (FallenLadders.Piece p : s.all()) {
                    System.out.println(p.kind() + " " + p.x() + " " + p.z() + " " + p.house() + " " + p.quarter());
                }
            }
        }
    }
}
