import com.jams.relicforge.core.backrooms.*;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Strange side: top-down map of an Off-Plan floor's ground storey, warps and all.
 * Usage: OffPlanMap <secret seed> <depth> <version> <out.png> [scale]
 * Open floor is drawn in its floor's colour, walls dark, doors brown, water blue, the warp passages as drawn.
 */
public class OffPlanMap {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        int depth = Integer.parseInt(a[1]), version = Integer.parseInt(a[2]);
        int scale = a.length > 4 ? Integer.parseInt(a[4]) : 3;
        long world = 1234L;
        Map<String, LevelPlan> plans = new HashMap<>();
        plans.put("lobby", new BackroomsLayout(world));
        plans.put("parkade", new ParkadeLevel(world));
        plans.put("boiler_rooms", new BoilerLevel(world));
        plans.put("pool_rooms", new PoolLevel(world));
        plans.put("mall", new MallLevel(world));
        plans.put("hotel", new HotelLevel(world));
        plans.put("school", new SchoolLevel(world));
        plans.put("library", new LibraryLevel(world));
        OffPlanLevel.SlotInfo info = new OffPlanLevel.SlotInfo(depth, seed, version);
        OffPlanLevel level = new OffPlanLevel(plans::get, s -> s == 0 ? info : null);
        OffPlanLevel.Floor f = level.floor(0);
        // A wrapping floor is drawn with its copies all round it.
        int n = f.wraps() ? 3 * f.size : f.size;
        int[][][] t = new int[n][4][n];
        level.fill(0, 0, n, n, Epochs.NONE, (x, y, z, c) -> { if (y < 4 && x < n && z < n) t[x][y][z] = c; });
        BufferedImage img = new BufferedImage(n * scale, n * scale, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < n; x++)
            for (int z = 0; z < n; z++) {
                int rgb;
                int k1 = Tile.kind(t[x][1][z]);
                if (k1 == Tile.WATER) rgb = 0x3a6fb0;
                else if (k1 == Tile.DOOR_LOWER || k1 == Tile.ROOM_DOOR) rgb = 0x8a5a2b;
                else if (Tile.open(t[x][1][z]) && Tile.open(t[x][2][z])) rgb = Tile.open(t[x][0][z]) ? 0x000000 : colour(Tile.kind(t[x][0][z]), false);
                else rgb = colour(k1, true);
                for (int i = 0; i < scale; i++) for (int j = 0; j < scale; j++) img.setRGB(x * scale + i, z * scale + j, rgb);
            }
        ImageIO.write(img, "png", new File(a[3]));
        System.out.println(f.describe());
    }

    static int colour(int kind, boolean wall) {
        int c = switch (kind) {
            case Tile.CARPET, Tile.WALL, Tile.BASEBOARD, Tile.CROWN, Tile.CEILING -> 0xc9b36a;
            case Tile.PARKADE_FLOOR, Tile.CONCRETE, Tile.PILLAR -> 0x8c8c8c;
            case Tile.BOILER_FLOOR, Tile.BRICK -> 0x9a5a44;
            case Tile.POOL_TILE -> 0x8fd0d8;
            case Tile.MALL_TILE, Tile.MALL_WALL -> 0xe4dcc8;
            case Tile.HOTEL_CARPET, Tile.HOTEL_WALL -> 0xa0303a;
            case Tile.LINOLEUM, Tile.SCHOOL_WALL, Tile.GYM_FLOOR -> 0x9fbf8a;
            case Tile.LIBRARY_FLOOR, Tile.LIBRARY_WALL, Tile.BOOKSHELF -> 0x7a5634;
            case Tile.FILLER -> 0x202020;
            default -> 0x6060a0;
        };
        if (!wall) return c;
        int r = (c >> 16 & 255) * 2 / 5, g = (c >> 8 & 255) * 2 / 5, b = (c & 255) * 2 / 5;
        return r << 16 | g << 8 | b;
    }
}
