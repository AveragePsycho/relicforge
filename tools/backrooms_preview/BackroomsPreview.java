import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders the Backrooms offline (rf136): the real layout (core BackroomsLayout), drawn with the mod's own
 * blockstates, block models and textures, lit the way Minecraft lights it (block light flooding out from
 * the panels, smooth lighting and ambient occlusion, face shading) and fogged as BackroomsClient fogs it.
 *
 * <pre>
 *   list  &lt;seed&gt; [regions]                         set pieces near the origin, with their showcase spots
 *   shot  &lt;seed&gt; &lt;x&gt; &lt;y&gt; &lt;z&gt; &lt;yaw&gt; &lt;pitch&gt; &lt;out.png&gt; [width height fov]
 *   piece &lt;seed&gt; &lt;id&gt; &lt;nth&gt; &lt;dx&gt; &lt;dy&gt; &lt;dz&gt; &lt;yaw&gt; &lt;pitch&gt; &lt;out.png&gt;   a shot from a piece's showcase spot
 * </pre>
 * Yaw as Minecraft's: 0 looks south (+z), 90 west (-x). Pitch: positive looks down. Run by render.sh.
 *
 * <p>rf150: {@code -Dlevel=parkade} (or {@code boiler_rooms}, {@code pool_rooms}; render.sh passes {@code LEVEL})
 * draws one of the deeper levels instead, with its own fog; {@code arrive <seed> <salt>} prints where its
 * arrivals land, a good place to start a shot.
 */
public class BackroomsPreview {
    static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");
    /** Stand-ins for the vanilla blocks a level uses (Abyss step 4: bone, mud), drawn by tools/backrooms_preview/stand_ins.py. */
    static final Path STAND_INS = Path.of("tools/backrooms_preview/stand_ins");
    static final boolean BLEED = Boolean.getBoolean("bleed");
    static final int R = 64; // blocks drawn round the camera each way
    static final String LEVEL = System.getProperty("level", "lobby");
    static final double FOG_NEAR = 2;
    static final double FOG_FAR = switch (LEVEL) {
        case "parkade" -> 36;
        case "boiler_rooms" -> 26;
        case "pool_rooms" -> 64;
        case "mall" -> 56;
        case "hotel" -> 30;
        case "school" -> 34;
        case "library" -> 28;
        case "abyss" -> 36;
        default -> 44;
    };
    static final double[] FOG = rgb(switch (LEVEL) {
        case "parkade" -> 0x6E6A5E;
        case "boiler_rooms" -> 0x4A2418;
        case "pool_rooms" -> 0xBFE3E6;
        case "mall" -> 0xB4AC9A;
        case "hotel" -> 0x3C2622;
        case "school" -> 0xC6C2A6;
        case "library" -> 0x46382A;
        case "abyss" -> 0x061418;
        default -> 0xBAB47A;
    });

    static double[] rgb(int c) {
        return new double[] {(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0};
    }

    static LevelPlan plan(long seed) {
        return switch (LEVEL) {
            case "parkade" -> new ParkadeLevel(seed);
            case "boiler_rooms" -> new BoilerLevel(seed);
            case "pool_rooms" -> new PoolLevel(seed);
            case "mall" -> new MallLevel(seed);
            case "hotel" -> new HotelLevel(seed);
            case "school" -> new SchoolLevel(seed);
            case "library" -> new LibraryLevel(seed);
            case "abyss" -> new com.jams.relicforge.core.backrooms.AbyssLevel(seed);
            default -> {
                BackroomsLayout l = new BackroomsLayout(seed);
                l.mimics(MIMICS);
                yield l;
            }
        };
    }

    /** Copies of haunts for the Lobby (rf151): a scratch driver can set some before a shot. */
    static com.jams.relicforge.core.backrooms.Mimics MIMICS = com.jams.relicforge.core.backrooms.Mimics.NONE;

    // ---- the world ------------------------------------------------------------------------------

    final LevelPlan layout;
    final int x0, z0, n, h;
    final int[] tiles;
    final byte[] light;
    /** Abyss step 2: blocks drawn under water (Tile.SUNK: waterlogged in the game). */
    final boolean[] sunk;

    BackroomsPreview(long seed, int cx, int cz) {
        layout = plan(seed);
        h = layout.height();
        x0 = cx - R;
        z0 = cz - R;
        n = 2 * R;
        tiles = new int[n * n * h];
        sunk = new boolean[n * n * h];
        java.util.Arrays.fill(tiles, Tile.FILLER);
        for (int z = 0; z < n; z += 16) for (int x = 0; x < n; x += 16) {
            layout.fill(x0 + x, z0 + z, 16, 16, Epochs.FRESH, (bx, by, bz, t) -> {
                if (by >= 0 && by < h) { tiles[idx(bx, by, bz)] = Tile.dry(t); sunk[idx(bx, by, bz)] = Tile.isSunk(t); }
            });
        }
        light = new byte[tiles.length];
        floodLight();
        // Bake every block in view up front: the render runs on many threads and the caches aren't shared-safe.
        for (int t : java.util.Arrays.stream(tiles).distinct().toArray()) baked(t);
    }

    int idx(int x, int y, int z) {
        return (x - x0) + n * ((z - z0) + n * y);
    }

    boolean in(int x, int y, int z) {
        return x >= x0 && x < x0 + n && z >= z0 && z < z0 + n && y >= 0 && y < h;
    }

    int at(int x, int y, int z) {
        return in(x, y, z) ? tiles[idx(x, y, z)] : Tile.FILLER;
    }

    /** Whether a block stops light and hides its neighbours' faces (a full opaque cube). */
    boolean opaque(int t) {
        int k = Tile.kind(t);
        if (k == Tile.CEILING && Tile.variant(t) == Tile.MISSING) return true;
        return switch (k) {
            case Tile.AIR, Tile.WATER, Tile.PARTITION, Tile.DESK, Tile.CHAIR, Tile.MONITOR, Tile.STAIR, Tile.STAIR_TOP,
                    Tile.CONCRETE_SLAB, Tile.CAR, Tile.PIPES, Tile.GRATE, Tile.CAGED_LAMP, Tile.VALVE, Tile.POOL_STAIR,
                    Tile.POOL_LADDER, Tile.RAILING, Tile.STEEL_STAIR, Tile.SHUTTER, Tile.GLASS_RAIL, Tile.WOOD_RAIL, Tile.SCONCE,
                    Tile.READING_LAMP, Tile.DEAD_PLANT, Tile.HOTEL_STAIR, Tile.SCHOOL_STAIR, Tile.LIBRARY_STAIR,
                    Tile.HOTEL_FURNITURE, Tile.HOTEL_PAINTING, Tile.HOTEL_LAMP, Tile.MACHINE, Tile.MALL_FIXTURE, Tile.CHAIN,
                    Tile.PROCESS, Tile.PRODUCT, Tile.ROOM_DOOR, Tile.HOTEL_FIXTURE, Tile.POOL_FIXTURE, Tile.LOUNGER, Tile.STOREFRONT,
                    Tile.SCHOOL_FIXTURE, Tile.LIBRARY_FIXTURE, Tile.PARKADE_FIXTURE, Tile.OFFICE_FIXTURE, Tile.LOBBY_FURNITURE, Tile.AIR_BLADDER, Tile.LOST -> false;
            case Tile.ABYSS_PROP -> Tile.propSolid(Tile.variant(t) & 15) && (Tile.variant(t) & 15) != Tile.PROP_GLASS;
            case Tile.MALL_DECOR -> Tile.piecePart(t) == Tile.DECOR_SKYLIGHT;
            case Tile.BOILER -> (Tile.variant(t) & 3) != Tile.BOILER_FLUE;
            default -> true;
        };
    }

    int emits(int t) {
        int k = Tile.kind(t);
        if (k == Tile.LIGHT || k == Tile.LIGHT_FLICKER) return 15;
        if (k == Tile.MONITOR && (Tile.variant(t) & 4) != 0) return 4;
        if (k == Tile.SODIUM_LAMP && Tile.variant(t) != Tile.LAMP_DEAD) return 13;
        if (k == Tile.POOL_LIGHT && Tile.variant(t) != Tile.LAMP_DEAD) return 15;
        if (k == Tile.CAGED_LAMP && ((Tile.variant(t) >> 2) & 3) != Tile.LAMP_DEAD) return 14;
        if (k == Tile.BOILER && (Tile.variant(t) & 3) == Tile.BOILER_FIREBOX) return 9;
        if (k == Tile.MALL_LIGHT && Tile.variant(t) != Tile.LAMP_DEAD) return 14;
        if (k == Tile.CHANDELIER && (Tile.variant(t) & 3) != Tile.LAMP_DEAD) return 15;
        if (k == Tile.PENDANT && Tile.variant(t) != Tile.LAMP_DEAD) return 13;
        if (k == Tile.READING_LAMP && Tile.variant(t) != Tile.LAMP_DEAD) return 11;
        if (k == Tile.HOTEL_LAMP && Tile.variant(t) != Tile.LAMP_DEAD) return 11;
        if (k == Tile.HOTEL_FURNITURE && Tile.piecePart(t) == Tile.FURN_FIREPLACE) return 13;
        if (k == Tile.MALL_FIXTURE && Tile.piecePart(t) == Tile.FIX_ARCADE_TOP) return 7;
        if (k == Tile.PROCESS && Tile.piecePart(t) == Tile.LINE_VAT) return 6;
        if (k == Tile.POOL_FIXTURE && Tile.piecePart(t) == Tile.POOL_LAMP) return 13;
        if (k == Tile.POOL_FIXTURE && Tile.piecePart(t) == Tile.POOL_PENDANT) return 15;
        if (k == Tile.HOTEL_CEILING && Tile.variant(t) == 3) return 14;
        if (k == Tile.SCONCE && ((Tile.variant(t) >> 2) & 3) != Tile.LAMP_DEAD) return 14;
        if (k == Tile.MALL_DECOR && Tile.piecePart(t) == Tile.DECOR_SKYLIGHT) return 15; // the Mall's polish
        if (k == Tile.MALL_DECOR && Tile.piecePart(t) == Tile.DECOR_DIRECTORY_TOP) return 6;
        if (k == Tile.MALL_SIGN && Tile.signLit(t)) return 9;
        if (k == Tile.PARKADE_FIXTURE && Tile.piecePart(t) == Tile.PK_EXIT) return 8; // the polish pass
        if (k == Tile.PARKADE_FIXTURE && Tile.piecePart(t) == Tile.PK_PAY) return 3;
        if (k == Tile.ABYSS_PROP && (Tile.variant(t) & 15) == Tile.PROP_LAMP) return 15; // Abyss step 1
        if (k == Tile.ABYSS_PROP && (Tile.variant(t) & 15) == Tile.PROP_BULB) return 10; // step 2
        if (k == Tile.ABYSS_PROP && (Tile.variant(t) & 15) == Tile.PROP_LIFT) return 4;
        if (k == Tile.AIR_BLADDER && Tile.variant(t) == 0) return 7;
        return 0;
    }

    /** Whether a hit on this face is the glowing part of a lamp (drawn full bright). */
    static boolean glows(int code, double[] normal) {
        int k = Tile.kind(code);
        if (k == Tile.LIGHT || k == Tile.LIGHT_FLICKER) return true;
        if (k == Tile.POOL_LIGHT && Tile.variant(code) != Tile.LAMP_DEAD) return normal[1] < -0.5;
        if (k == Tile.CAGED_LAMP) return ((Tile.variant(code) >> 2) & 3) != Tile.LAMP_DEAD;
        if (k == Tile.MALL_LIGHT && Tile.variant(code) != Tile.LAMP_DEAD) return normal[1] < -0.5;
        if (k == Tile.HOTEL_CEILING && Tile.variant(code) == 3) return normal[1] < -0.5; // rf172: the atrium's laylight
        if (k == Tile.POOL_FIXTURE && Tile.piecePart(code) == Tile.POOL_PENDANT) return normal[1] < -0.5; // rf176
        if (k == Tile.MALL_DECOR && Tile.piecePart(code) == Tile.DECOR_SKYLIGHT) return normal[1] < -0.5;
        if (k == Tile.MALL_DECOR && Tile.piecePart(code) == Tile.DECOR_DIRECTORY_TOP) return Math.abs(normal[1]) < 0.5;
        if (k == Tile.PARKADE_FIXTURE && Tile.piecePart(code) == Tile.PK_EXIT) return Math.abs(normal[1]) < 0.5;
        if (k == Tile.ABYSS_PROP && ((Tile.variant(code) & 15) == Tile.PROP_LAMP || (Tile.variant(code) & 15) == Tile.PROP_BULB)) return true;
        return false;
    }

    void floodLight() {
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int y = 0; y < h; y++) for (int z = z0; z < z0 + n; z++) for (int x = x0; x < x0 + n; x++) {
            int e = emits(at(x, y, z));
            if (e > 0) {
                light[idx(x, y, z)] = (byte) e;
                q.add(new int[] {x, y, z});
            }
        }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int l = light[idx(p[0], p[1], p[2])] - 1;
            if (l <= 0) continue;
            for (int[] d : dirs) {
                int x = p[0] + d[0], y = p[1] + d[1], z = p[2] + d[2];
                if (!in(x, y, z) || opaque(at(x, y, z))) continue;
                int i = idx(x, y, z);
                if (light[i] >= l) continue;
                light[i] = (byte) l;
                q.add(new int[] {x, y, z});
            }
        }
    }

    double lightAt(int x, int y, int z) {
        return in(x, y, z) ? light[idx(x, y, z)] : 0;
    }

    // ---- tiles to blockstates (as BackroomsPalette) --------------------------------------------------

    static final String[] DIR = {"north", "east", "south", "west", "up", "down"};

    /** {block name, property map} for a tile, or null for air. */
    static Object[] state(int code) {
        int v = Tile.variant(code);
        Map<String, String> p = new HashMap<>();
        String b;
        switch (Tile.kind(code)) {
            case Tile.AIR -> { return null; }
            case Tile.WATER -> { return new Object[] {"water", p}; }
            // Abyss step 1
            case Tile.AIR_BLADDER -> { p.put("full", "" + (v == 0)); p.put("waterlogged", "true"); return new Object[] {"air_bladder", p}; }
            case Tile.DRAIN -> { return new Object[] {"deep_end_drain", p}; }
            // Abyss step 4
            case Tile.BONE -> { p.put("axis", v == 1 ? "x" : v == 2 ? "z" : "y"); return new Object[] {"bone_block", p}; }
            case Tile.SILT -> { return new Object[] {"mud", p}; }
            case Tile.LOST -> {
                p.put("facing", DIR[v & 3]);
                p.put("floor", "" + Math.min(7, (v >> 2) & 7));
                p.put("empty", "false");
                return new Object[] {"lost_property", p};
            }
            case Tile.ABYSS_PROP -> {
                p.put("variant", "" + (v & 15));
                p.put("waterlogged", "" + (!Tile.propSolid(v & 15) && (v & Tile.PROP_DRY) == 0));
                return new Object[] {"abyss_prop", p};
            }
            case Tile.CARPET -> { b = "backrooms_carpet"; p.put("damp", "" + Math.min(2, v)); }
            case Tile.CEILING -> { b = "backrooms_ceiling"; p.put("tile", new String[] {"plain", "stained", "missing", "vent"}[Math.min(3, v)]); }
            case Tile.FILLER -> { b = "backrooms_ceiling"; p.put("tile", "plain"); }
            case Tile.LEDGE -> b = "backrooms_ledge";
            case Tile.WALL, Tile.BASEBOARD, Tile.CROWN -> {
                b = "backrooms_wallpaper";
                p.put("pattern", "" + Math.min(2, Tile.pattern(code)));
                p.put("trim", Tile.kind(code) == Tile.BASEBOARD ? "base" : Tile.kind(code) == Tile.CROWN ? "crown" : "none");
                p.put("decor", new String[] {"none", "outlet", "vent", "streak", "streak_end", "peel", "peel_mid", "peel_end"}[Tile.decor(code)]);
                p.put("tear", "" + (Tile.decor(code) >= Tile.PEEL ? Tile.tear(code) : 0));
                p.put("axis", Tile.alongZ(code) ? "z" : "x");
            }
            case Tile.STAIR, Tile.STAIR_TOP -> {
                b = "backrooms_stairs";
                p.put("facing", DIR[v]);
                p.put("half", Tile.kind(code) == Tile.STAIR_TOP ? "top" : "bottom");
                p.put("shape", "straight");
            }
            case Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD -> {
                b = "fluorescent_panel";
                p.put("facing", DIR[v & 7]);
                p.put("pattern", "" + Math.min(2, (v >> 3) & 3));
                p.put("lit", "" + (Tile.kind(code) != Tile.LIGHT_DEAD));
                p.put("flickers", "" + (Tile.kind(code) == Tile.LIGHT_FLICKER));
            }
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER -> {
                b = new String[] {"office_door", "stairwell_door", "boiler_door", "pool_door", "hotel_door", "elevator_door", "school_door",
                        "library_door"}[Tile.doorStyle(code)];
                p.put("half", Tile.kind(code) == Tile.DOOR_UPPER ? "upper" : "lower");
                p.put("facing", DIR[v & 3]);
                p.put("exit", "" + ((v & 4) != 0));
                p.put("pattern", "" + Math.min(2, (v >> 3) & 3));
                p.put("flipped", "" + ((v & 32) != 0));
            }
            case Tile.PARTITION -> {
                b = "cubicle_partition";
                p.put("north", "" + ((v & 1) != 0));
                p.put("east", "" + ((v & 2) != 0));
                p.put("south", "" + ((v & 4) != 0));
                p.put("west", "" + ((v & 8) != 0));
            }
            case Tile.DESK, Tile.CHAIR, Tile.MONITOR -> {
                b = Tile.kind(code) == Tile.DESK ? "office_desk" : Tile.kind(code) == Tile.CHAIR ? "office_chair" : "office_monitor";
                p.put("facing", DIR[v & 3]);
                p.put("lit", "" + (Tile.kind(code) == Tile.MONITOR && (v & 4) != 0));
                p.put("waterlogged", "" + ((v & Tile.WET) != 0));
                if (Tile.kind(code) == Tile.DESK) p.put("section", new String[] {"single", "leg", "middle", "pedestal"}[Tile.deskSection(v)]);
            }
            // ---- rf150: the deeper levels ----
            case Tile.CONCRETE -> { b = "backrooms_concrete"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.PARKADE_FLOOR -> { b = "parkade_floor"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.PILLAR -> { b = "parkade_pillar"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.BRICK -> { b = "boiler_brick"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.BOILER_FLOOR -> { b = "boiler_floor"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.POOL_TILE -> { b = "pool_tile"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.CONCRETE_SLAB -> { b = "backrooms_concrete_slab"; p.put("type", v == 1 ? "top" : "bottom"); }
            case Tile.SODIUM_LAMP, Tile.POOL_LIGHT -> {
                b = Tile.kind(code) == Tile.SODIUM_LAMP ? "sodium_lamp" : "pool_light";
                p.put("lit", "" + (v != Tile.LAMP_DEAD));
            }
            case Tile.CAGED_LAMP -> { b = "caged_lamp"; p.put("facing", DIR[v & 3]); p.put("lit", "" + (((v >> 2) & 3) != Tile.LAMP_DEAD)); }
            case Tile.CAR -> { b = "parked_car"; p.put("facing", DIR[v & 3]); p.put("part", "" + ((v >> 2) & 31)); p.put("colour", "" + ((v >> 7) & 3)); }
            case Tile.PIPES -> { b = "wall_pipes"; p.put("facing", DIR[v & 3]); }
            case Tile.VALVE -> { b = "valve_wheel"; p.put("facing", DIR[v & 3]); }
            case Tile.RAILING -> { b = "backrooms_railing"; p.put("facing", DIR[v & 3]); }
            case Tile.GRATE -> b = "catwalk_grate";
            case Tile.STEAM_VENT -> b = "steam_vent";
            case Tile.BOILER -> { b = "boiler"; p.put("part", "" + (v & 3)); p.put("facing", DIR[(v >> 3) & 3]); }
            case Tile.STEEL_STAIR, Tile.POOL_STAIR -> {
                b = Tile.kind(code) == Tile.STEEL_STAIR ? ((v & Tile.ESCALATOR) != 0 ? "mall_escalator" : "steel_stairs") : "pool_tile_stairs";
                p.put("facing", DIR[v & 3]);
                p.put("half", (v & 4) != 0 && Tile.kind(code) == Tile.POOL_STAIR ? "top" : "bottom");
                if (b.equals("mall_escalator")) p.put("far", "" + ((v & Tile.ESCALATOR_FAR) != 0));
                p.put("shape", "straight");
            }
            case Tile.POOL_LADDER -> { return null; }
            // ---- rf156: the Mall, the Hotel, the School, the Library ----
            case Tile.MALL_TILE -> { b = "mall_tile"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.MALL_WALL -> {
                b = "mall_wall";
                p.put("variant", "" + (v >= Tile.MALL_SKIRTING ? (v == Tile.MALL_SKIRTING ? 8 : v == Tile.MALL_CLADDING ? 2 : 9)
                        : (v & 3) == 2 ? 4 + ((v >> 2) & 3) : v & 3));
            }
            case Tile.STOREFRONT -> { b = "storefront"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.SHUTTER -> { b = "shop_shutter"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.MALL_LIGHT, Tile.CHANDELIER, Tile.PENDANT, Tile.READING_LAMP -> {
                b = switch (Tile.kind(code)) {
                    case Tile.MALL_LIGHT -> "mall_light";
                    case Tile.CHANDELIER -> (v & Tile.HUNG) != 0 ? "hung_chandelier" : "chandelier";
                    case Tile.PENDANT -> "pendant_lamp";
                    default -> "reading_lamp";
                };
                p.put("lit", "" + ((Tile.kind(code) == Tile.CHANDELIER ? v & 3 : v) != Tile.LAMP_DEAD));
            }
            case Tile.PLANTER -> b = "mall_planter";
            case Tile.DEAD_PLANT -> { return null; } // vanilla's dead bush: no texture here
            case Tile.GLASS_RAIL -> { b = "glass_railing"; p.put("facing", DIR[v & 3]); }
            case Tile.WOOD_RAIL -> { b = "wood_railing"; p.put("facing", DIR[v & 3]); }
            case Tile.HOTEL_CARPET -> { b = "hotel_carpet"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.HOTEL_WALL -> { b = "hotel_wall"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.HOTEL_CEILING -> { b = "hotel_ceiling"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.SCONCE -> { b = "hotel_sconce"; p.put("facing", DIR[v & 3]); p.put("lit", "" + (((v >> 2) & 3) != Tile.LAMP_DEAD)); }
            case Tile.LINOLEUM -> { b = "linoleum"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.SCHOOL_WALL -> { b = "school_wall"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.GYM_FLOOR -> { b = "gym_floor"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.LOCKER -> { b = "locker"; p.put("facing", DIR[v & 3]); p.put("variant", "" + ((v >> 2) & 3)); }
            case Tile.CHALKBOARD -> { b = "chalkboard"; p.put("facing", DIR[v & 3]); p.put("variant", "" + ((v >> 2) & 15)); }
            case Tile.BOOKSHELF -> { b = "library_bookshelf"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.LIBRARY_FLOOR -> { b = "library_floor"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.LIBRARY_WALL -> { b = "library_wall"; p.put("variant", "" + Math.min(9, v)); }
            // ---- rf161 ----
            case Tile.HOTEL_FURNITURE, Tile.HOTEL_PAINTING, Tile.MACHINE, Tile.MALL_FIXTURE, Tile.PROCESS, Tile.HOTEL_FIXTURE, Tile.POOL_FIXTURE,
                    Tile.LOUNGER, Tile.MALL_DECOR, Tile.MALL_SIGN, Tile.SCHOOL_FIXTURE, Tile.LIBRARY_FIXTURE, Tile.PARKADE_FIXTURE, Tile.OFFICE_FIXTURE, Tile.LOBBY_FURNITURE -> {
                b = switch (Tile.kind(code)) {
                    case Tile.SCHOOL_FIXTURE -> "school_fixture";
                    case Tile.OFFICE_FIXTURE -> "office_fixture";
                    case Tile.LOBBY_FURNITURE -> "lobby_furniture";
                    case Tile.LIBRARY_FIXTURE -> "library_fixture";
                    case Tile.PARKADE_FIXTURE -> "parkade_fixture";
                    case Tile.MALL_DECOR -> "mall_decor";
                    case Tile.MALL_SIGN -> Tile.signLit(code) ? "mall_sign_lit" : "mall_sign";
                    case Tile.HOTEL_FURNITURE -> "hotel_furniture";
                    case Tile.HOTEL_PAINTING -> "hotel_painting";
                    case Tile.MACHINE -> "machine";
                    case Tile.PROCESS -> "process_line";
                    case Tile.HOTEL_FIXTURE -> "hotel_fixture";
                    case Tile.POOL_FIXTURE -> "pool_fixture";
                    case Tile.LOUNGER -> "pool_lounger";
                    default -> "mall_fixture";
                };
                p.put("facing", DIR[v & 3]);
                p.put("variant", "" + Math.min(9, (v >> 2) & 15));
                if (Tile.kind(code) == Tile.MACHINE) p.put("active", "false");
            }
            case Tile.ROOM_DOOR -> {
                b = "hotel_room_door";
                p.put("facing", DIR[v & 3]);
                p.put("half", (v & 4) != 0 ? "upper" : "lower");
                p.put("open", "" + ((v & 8) != 0));
                p.put("hinge", (v & 16) != 0 ? "right" : "left");
                p.put("tag", "" + ((v & 32) != 0));
                p.put("number", "" + ((v >> 6) & 3));
            }
            case Tile.PRODUCT -> { b = "line_goods"; p.put("variant", "" + Math.min(9, v)); }
            case Tile.HOTEL_LAMP -> { b = "hotel_lamp"; p.put("lit", "" + (v != Tile.LAMP_DEAD)); }
            case Tile.CHAIN -> { return null; } // vanilla's chain: no texture here
            case Tile.HOTEL_STAIR, Tile.SCHOOL_STAIR, Tile.LIBRARY_STAIR -> {
                b = Tile.kind(code) == Tile.HOTEL_STAIR ? "hotel_stairs" : Tile.kind(code) == Tile.SCHOOL_STAIR ? "school_stairs" : "library_stairs";
                p.put("facing", DIR[v & 3]);
                p.put("half", "bottom");
                p.put("shape", "straight");
            }
            default -> { b = "backrooms_ceiling"; p.put("tile", "plain"); }
        }
        return new Object[] {b, p};
    }

    // ---- models ---------------------------------------------------------------------------------------

    /** One box of a model, in block units 0..1, with a texture and uv per face (null: no face). */
    record Face(BufferedImage tex, double[] uv) {}

    /** rf371: rot is an element's rotation (axis 0-2, angle in radians, origin), null for none. */
    record Box(double[] from, double[] to, Face[] faces, double[] rot) {
        Box(double[] from, double[] to, Face[] faces) {
            this(from, to, faces, null);
        }
    }

    /** Turns v by angle a about axis (0 x, 1 y, 2 z) round centre c (null: a direction), as Minecraft turns an element. */
    static double[] turn(double[] v, int axis, double a, double[] c) {
        double[] r = c == null ? v.clone() : new double[] {v[0] - c[0], v[1] - c[1], v[2] - c[2]};
        int i = (axis + 1) % 3, j = (axis + 2) % 3;
        double p = r[i] * Math.cos(a) - r[j] * Math.sin(a), q = r[i] * Math.sin(a) + r[j] * Math.cos(a);
        r[i] = p;
        r[j] = q;
        if (c != null) for (int k = 0; k < 3; k++) r[k] += c[k];
        return r;
    }

    /** A placed model: its boxes and the blockstate's x and y turns. */
    record Part(List<Box> boxes, int rx, int ry) {}

    static final Map<String, BufferedImage> TEXTURES = new HashMap<>();
    /** Textures a translucent model draws (glass): their part-clear pixels tint what's behind instead of hiding it. */
    static final java.util.Set<BufferedImage> GLASS = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    static final Map<String, List<Box>> MODELS = new HashMap<>();
    static final Map<Integer, List<Part>> BAKED = new HashMap<>();

    static BufferedImage texture(String ref) {
        BufferedImage img = TEXTURES.get(ref);
        if (img != null) return img;
        String path = ref.replace("relicforge:", "").replace("minecraft:", "");
        try {
            Path file = ASSETS.resolve("textures/" + path + ".png");
            if (!Files.exists(file)) file = STAND_INS.resolve("textures/" + path + ".png");
            img = ImageIO.read(file.toFile());
            if (img.getHeight() > img.getWidth()) img = img.getSubimage(0, 0, img.getWidth(), img.getWidth()); // animated: the first frame
        } catch (IOException e) {
            throw new RuntimeException("texture " + ref, e);
        }
        TEXTURES.put(ref, img);
        return img;
    }

    static JsonObject json(String rel) {
        try {
            Path file = ASSETS.resolve(rel);
            if (!Files.exists(file)) file = STAND_INS.resolve(rel);
            return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        } catch (IOException e) {
            throw new RuntimeException(rel, e);
        }
    }

    static String resolve(Map<String, String> tex, String key) {
        String v = key;
        for (int i = 0; i < 8 && v != null && v.startsWith("#"); i++) v = tex.get(v.substring(1));
        return v;
    }

    static double[] vec(JsonArray a) {
        return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    /** Minecraft's default uv for a face of a box (pixels). */
    static double[] defaultUv(String face, double[] f, double[] t) {
        return switch (face) {
            case "north" -> new double[] {16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case "south" -> new double[] {f[0], 16 - t[1], t[0], 16 - f[1]};
            case "west" -> new double[] {f[2], 16 - t[1], t[2], 16 - f[1]};
            case "east" -> new double[] {16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
            case "up" -> new double[] {f[0], f[2], t[0], t[2]};
            default -> new double[] {f[0], 16 - t[2], t[0], 16 - f[2]};
        };
    }

    static List<Box> model(String ref) {
        List<Box> cached = MODELS.get(ref);
        if (cached != null) return cached;
        String r = ref;
        {
            Map<String, String> tex = new HashMap<>();
            JsonArray elements = null;
            String parent = r;
            List<JsonObject> chain = new ArrayList<>();
            boolean glass = false;
            while (parent != null && parent.startsWith("relicforge:")) {
                JsonObject m = json("models/" + parent.substring("relicforge:".length()) + ".json");
                chain.add(m);
                if (m.has("render_type") && m.get("render_type").getAsString().endsWith("translucent")) glass = true;
                parent = m.has("parent") ? m.get("parent").getAsString() : null;
            }
            for (int i = chain.size() - 1; i >= 0; i--) {
                JsonObject m = chain.get(i);
                if (m.has("textures")) for (var e : m.getAsJsonObject("textures").entrySet()) tex.put(e.getKey(), e.getValue().getAsString());
                if (m.has("elements")) elements = m.getAsJsonArray("elements");
            }
            if (elements == null) elements = builtin(parent);
            List<Box> boxes = new ArrayList<>();
            for (JsonElement el : elements) {
                JsonObject o = el.getAsJsonObject();
                double[] f = vec(o.getAsJsonArray("from")), t = vec(o.getAsJsonArray("to"));
                Face[] faces = new Face[6];
                for (var e : o.getAsJsonObject("faces").entrySet()) {
                    JsonObject fo = e.getValue().getAsJsonObject();
                    String tr = resolve(tex, fo.get("texture").getAsString());
                    double[] uv = fo.has("uv") ? new double[] {fo.getAsJsonArray("uv").get(0).getAsDouble(), fo.getAsJsonArray("uv").get(1).getAsDouble(),
                            fo.getAsJsonArray("uv").get(2).getAsDouble(), fo.getAsJsonArray("uv").get(3).getAsDouble()} : defaultUv(e.getKey(), f, t);
                    faces[List.of(DIR).indexOf(e.getKey())] = new Face(texture(tr), uv);
                    if (glass) GLASS.add(texture(tr));
                }
                double[] rot = null;
                if (o.has("rotation")) {
                    JsonObject ro = o.getAsJsonObject("rotation");
                    double[] c = vec(ro.getAsJsonArray("origin"));
                    rot = new double[] {"xyz".indexOf(ro.get("axis").getAsString()), Math.toRadians(ro.get("angle").getAsDouble()), c[0] / 16, c[1] / 16, c[2] / 16};
                }
                boxes.add(new Box(new double[] {f[0] / 16, f[1] / 16, f[2] / 16}, new double[] {t[0] / 16, t[1] / 16, t[2] / 16}, faces, rot));
            }
            MODELS.put(ref, boxes);
            return boxes;
        }
    }

    /** The vanilla parents our models use, written out (their elements aren't in this repository). */
    static JsonArray builtin(String parent) {
        String all = "{\"north\":{\"texture\":\"#%1$s\"},\"south\":{\"texture\":\"#%1$s\"},\"east\":{\"texture\":\"#%1$s\"},\"west\":{\"texture\":\"#%1$s\"},";
        String cube = switch (parent) {
            case "minecraft:block/cube_all" -> "[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "all")
                    + "\"up\":{\"texture\":\"#all\"},\"down\":{\"texture\":\"#all\"}}}]";
            case "minecraft:block/cube_column" -> "[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "side")
                    + "\"up\":{\"texture\":\"#end\"},\"down\":{\"texture\":\"#end\"}}}]";
            case "minecraft:block/cube_bottom_top" -> "[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "side")
                    + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}}]";
            case "minecraft:block/cube" -> "[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"north\":{\"texture\":\"#north\"},"
                    + "\"south\":{\"texture\":\"#south\"},\"east\":{\"texture\":\"#east\"},\"west\":{\"texture\":\"#west\"},"
                    + "\"up\":{\"texture\":\"#up\"},\"down\":{\"texture\":\"#down\"}}}]";
            case "minecraft:block/slab" -> "[{\"from\":[0,0,0],\"to\":[16,8,16],\"faces\":" + String.format(all, "side")
                    + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}}]";
            case "minecraft:block/slab_top" -> "[{\"from\":[0,8,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "side")
                    + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}}]";
            case "minecraft:block/stairs", "minecraft:block/inner_stairs", "minecraft:block/outer_stairs" ->
                    "[{\"from\":[0,0,0],\"to\":[16,8,16],\"faces\":" + String.format(all, "side") + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}},"
                    + "{\"from\":[8,8,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "side") + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}}]";
            default -> throw new IllegalStateException("no built-in for " + parent);
        };
        return JsonParser.parseString(cube).getAsJsonArray();
    }

    static List<Part> baked(int code) {
        List<Part> cached = BAKED.get(code);
        if (cached != null) return cached;
        {
            Object[] s = state(code);
            List<Part> parts = new ArrayList<>();
            BAKED.put(code, parts);
            if (s == null || s[0].equals("water")) return parts;
            @SuppressWarnings("unchecked") Map<String, String> props = (Map<String, String>) s[1];
            JsonObject bs = json("blockstates/" + s[0] + ".json");
            if (bs.has("variants")) {
                for (var e : bs.getAsJsonObject("variants").entrySet()) {
                    if (!matches(e.getKey(), props)) continue;
                    JsonElement v = e.getValue();
                    parts.add(part(v.isJsonArray() ? v.getAsJsonArray().get(0).getAsJsonObject() : v.getAsJsonObject()));
                    break;
                }
                if (parts.isEmpty()) throw new IllegalStateException("no variant for " + s[0] + " " + props);
            } else {
                for (JsonElement e : bs.getAsJsonArray("multipart")) {
                    JsonObject o = e.getAsJsonObject();
                    boolean ok = true;
                    if (o.has("when")) for (var w : o.getAsJsonObject("when").entrySet()) ok &= w.getValue().getAsString().equals(props.get(w.getKey()));
                    if (ok) parts.add(part(o.getAsJsonObject("apply")));
                }
            }
            return parts;
        }
    }

    static boolean matches(String key, Map<String, String> props) {
        if (key.isEmpty()) return true;
        for (String kv : key.split(",")) {
            String[] a = kv.split("=");
            if (!a[1].equals(props.get(a[0]))) return false;
        }
        return true;
    }

    static Part part(JsonObject v) {
        return new Part(model(v.get("model").getAsString()), v.has("x") ? v.get("x").getAsInt() : 0, v.has("y") ? v.get("y").getAsInt() : 0);
    }

    // ---- tracing ----------------------------------------------------------------------------------------

    /** World point/direction (block-local, 0..1) into a part's model space: undo its y turn, then its x turn. */
    static double[] toModel(double[] p, int rx, int ry, boolean point) {
        double x = p[0] - (point ? 0.5 : 0), y = p[1] - (point ? 0.5 : 0), z = p[2] - (point ? 0.5 : 0);
        // Blockstate turns are clockwise seen from above (y) and from the east (x); undo y first.
        for (int i = 0; i < ((ry / 90) & 3); i++) { double t = x; x = z; z = -t; }
        for (int i = 0; i < ((rx / 90) & 3); i++) { double t = y; y = -z; z = t; }
        return point ? new double[] {x + 0.5, y + 0.5, z + 0.5} : new double[] {x, y, z};
    }

    static double[] fromModel(double[] d, int rx, int ry) {
        double x = d[0], y = d[1], z = d[2];
        for (int i = 0; i < ((rx / 90) & 3); i++) { double t = z; z = -y; y = t; }
        for (int i = 0; i < ((ry / 90) & 3); i++) { double t = z; z = x; x = -t; }
        return new double[] {x, y, z};
    }

    /** The nearest hit in one block: {t, face index (model), u, v, world normal x, y, z} and the face. */
    record Hit(double t, double[] normal, int rgb, double alpha) {}

    Hit traceBlock(int code, int bx, int by, int bz, double[] o, double[] d, double tMin, double tMax) {
        Hit best = null;
        for (Part part : baked(code)) {
            double[] mo = toModel(new double[] {o[0] - bx, o[1] - by, o[2] - bz}, part.rx, part.ry, true);
            double[] md = toModel(d, part.rx, part.ry, false);
            for (Box b : part.boxes) {
                double[] lo = mo, ld = md;
                if (b.rot != null) { // into the element's own frame
                    double[] c = {b.rot[2], b.rot[3], b.rot[4]};
                    lo = turn(mo, (int) b.rot[0], -b.rot[1], c);
                    ld = turn(md, (int) b.rot[0], -b.rot[1], null);
                }
                double t0 = tMin - 1e-6, t1 = tMax + 1e-6;
                int axis = -1;
                boolean neg = false;
                for (int a = 0; a < 3; a++) {
                    if (Math.abs(ld[a]) < 1e-12) {
                        if (lo[a] < b.from[a] || lo[a] > b.to[a]) { t0 = 1; t1 = 0; }
                        continue;
                    }
                    double ta = (b.from[a] - lo[a]) / ld[a], tb = (b.to[a] - lo[a]) / ld[a];
                    boolean n = ld[a] > 0;
                    if (ta > tb) { double t = ta; ta = tb; tb = t; }
                    if (ta > t0) { t0 = ta; axis = a; neg = n; }
                    if (tb < t1) t1 = tb;
                }
                if (t0 > t1 || axis < 0 || (best != null && t0 >= best.t)) continue;
                // Which face: entering through the min side means the face looking the negative way.
                int face = switch (axis) {
                    case 0 -> neg ? 3 : 1;
                    case 1 -> neg ? 5 : 4;
                    default -> neg ? 0 : 2;
                };
                Face f = b.faces[face];
                if (f == null) continue;
                double[] p = {lo[0] + ld[0] * t0, lo[1] + ld[1] * t0, lo[2] + ld[2] * t0};
                // Where on the face, 0..1 across it in Minecraft's uv orientation.
                double s, tt;
                switch (face) {
                    case 0 -> { s = (b.to[0] - p[0]) / (b.to[0] - b.from[0]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 2 -> { s = (p[0] - b.from[0]) / (b.to[0] - b.from[0]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 3 -> { s = (p[2] - b.from[2]) / (b.to[2] - b.from[2]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 1 -> { s = (b.to[2] - p[2]) / (b.to[2] - b.from[2]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 4 -> { s = (p[0] - b.from[0]) / (b.to[0] - b.from[0]); tt = (p[2] - b.from[2]) / (b.to[2] - b.from[2]); }
                    default -> { s = (p[0] - b.from[0]) / (b.to[0] - b.from[0]); tt = (b.to[2] - p[2]) / (b.to[2] - b.from[2]); }
                }
                double u = f.uv[0] + (f.uv[2] - f.uv[0]) * clamp(s), v = f.uv[1] + (f.uv[3] - f.uv[1]) * clamp(tt);
                int tw = f.tex.getWidth();
                int px = Math.min(tw - 1, Math.max(0, (int) Math.floor(u / 16 * tw))), py = Math.min(tw - 1, Math.max(0, (int) Math.floor(v / 16 * tw)));
                int argb = f.tex.getRGB(px, py);
                // -Dbleed=true: where the game would read past the texture's edge into its atlas neighbours (rf464).
                if (BLEED && (u < -0.05 || u > 16.05 || v < -0.05 || v > 16.05)) argb = 0xFFFF00FF;
                boolean glass = GLASS.contains(f.tex);
                if ((argb >>> 24) < (glass ? 8 : 128)) continue;
                double[] nm = new double[3];
                nm[axis] = neg ? -1 : 1;
                if (b.rot != null) nm = turn(nm, (int) b.rot[0], b.rot[1], null);
                best = new Hit(t0, fromModel(nm, part.rx, part.ry), argb & 0xFFFFFF, glass ? Math.min(1, (argb >>> 24) / 255.0) : 1);
            }
        }
        return best;
    }

    static double clamp(double v) {
        return Math.max(0, Math.min(0.99999, v));
    }

    /** Minecraft's lightmap for block light alone (no sky), with its warm tint and the default gamma. */
    static double[] lightmap(double level) {
        double f = level / 15.0, b = f / (4 - 3 * f);
        double r = b, g = b * ((b * 0.6 + 0.4) * 0.6 + 0.4), bl = b * (b * b * 0.6 + 0.4);
        double[] c = {r, g, bl};
        for (int i = 0; i < 3; i++) {
            double x = Math.max(0.03 + c[i] * 0.97, 0);
            double notGamma = 1 - Math.pow(1 - x, 4);
            c[i] = Math.min(1, x + (notGamma - x) * 0.5);
        }
        return c;
    }

    /** Smooth light and ambient occlusion at a hit point on a face with world normal nm. */
    double[] shade(double[] p, double[] nm) {
        int ax = Math.abs(nm[0]) > 0.5 ? 0 : Math.abs(nm[1]) > 0.5 ? 1 : 2;
        double[] q = {p[0] + nm[0] * 0.01, p[1] + nm[1] * 0.01, p[2] + nm[2] * 0.01};
        int[] c = {(int) Math.floor(q[0]), (int) Math.floor(q[1]), (int) Math.floor(q[2])};
        // A face set into a full block (a recessed door leaf, a lens) takes its light from the block it looks at,
        // as Minecraft does for full-collision blocks.
        if (opaque(at(c[0], c[1], c[2]))) c[ax] += nm[ax] > 0 ? 1 : -1;
        // The two in-plane axes, and where in the cell we are along them (from the cell's centre, -0.5..0.5).
        int a1 = (ax + 1) % 3, a2 = (ax + 2) % 3;
        double f1 = q[a1] - c[a1] - 0.5, f2 = q[a2] - c[a2] - 0.5;
        int s1 = f1 >= 0 ? 1 : -1, s2 = f2 >= 0 ? 1 : -1;
        // Bilinear over the 2x2 cells nearest the point, each sampled in front of the face.
        double sum = 0, wsum = 0, ao = 0;
        for (int i = 0; i <= 1; i++) for (int j = 0; j <= 1; j++) {
            int[] cc = c.clone();
            cc[a1] += i * s1;
            cc[a2] += j * s2;
            double w = (i == 0 ? 1 - Math.abs(f1) : Math.abs(f1)) * (j == 0 ? 1 - Math.abs(f2) : Math.abs(f2));
            int t = at(cc[0], cc[1], cc[2]);
            if (opaque(t) && (i | j) != 0) {
                ao += w;
                continue;
            }
            sum += lightAt(cc[0], cc[1], cc[2]) * w;
            wsum += w;
        }
        double level = wsum > 0 ? sum / wsum : lightAt(c[0], c[1], c[2]);
        double[] lm = lightmap(level);
        double faceShade = ax == 1 ? (nm[1] > 0 ? 1.0 : 0.5) : ax == 2 ? 0.8 : 0.6;
        double k = faceShade * (1 - 0.45 * ao);
        return new double[] {lm[0] * k, lm[1] * k, lm[2] * k};
    }

    static final int[][] NEIGHBOURS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    static boolean protrudes(int code) {
        return switch (Tile.kind(code)) {
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER, Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD,
                    Tile.SODIUM_LAMP, Tile.CAR, Tile.RAILING, Tile.GLASS_RAIL, Tile.WOOD_RAIL, Tile.CHANDELIER, Tile.PENDANT,
                    Tile.HOTEL_FURNITURE, Tile.HOTEL_PAINTING, Tile.MACHINE, Tile.MALL_FIXTURE, Tile.PROCESS, Tile.PRODUCT, Tile.ROOM_DOOR, Tile.HOTEL_LAMP, Tile.HOTEL_FIXTURE, Tile.POOL_FIXTURE, Tile.LOUNGER, Tile.MALL_DECOR,
                    Tile.SCHOOL_FIXTURE, Tile.LIBRARY_FIXTURE, Tile.PARKADE_FIXTURE, Tile.OFFICE_FIXTURE, Tile.LOBBY_FURNITURE -> true;
            case Tile.CEILING -> Tile.variant(code) == Tile.VENT;
            case Tile.STEEL_STAIR -> (Tile.variant(code) & Tile.ESCALATOR) != 0; // its balustrade stands up into the step above
            case Tile.WALL, Tile.BASEBOARD, Tile.CROWN -> Tile.decor(code) == Tile.OUTLET || Tile.decor(code) == Tile.WALL_VENT || Tile.decor(code) == Tile.PEEL_END;
            default -> false;
        };
    }

    boolean wetAt(int x, int y, int z) {
        return wet(at(x, y, z)) || in(x, y, z) && sunk[idx(x, y, z)];
    }

    /** Water in the cell: open water, or furniture or a partition standing in it. */
    static boolean wet(int code) {
        return switch (Tile.kind(code)) {
            case Tile.WATER, Tile.AIR_BLADDER -> true;
            case Tile.ABYSS_PROP -> !Tile.propSolid(Tile.variant(code) & 15) && (Tile.variant(code) & Tile.PROP_DRY) == 0;
            case Tile.DESK, Tile.CHAIR, Tile.MONITOR -> (Tile.variant(code) & Tile.WET) != 0;
            case Tile.PARTITION -> (Tile.variant(code) & Tile.PARTITION_WET) != 0;
            default -> false;
        };
    }

    /** Traces one ray: colour 0..1. */
    double[] trace(double[] o, double[] d) {
        double[] col = {0, 0, 0};
        double through = 1; // how much still shows (water in front)
        int x = (int) Math.floor(o[0]), y = (int) Math.floor(o[1]), z = (int) Math.floor(o[2]);
        int sx = d[0] > 0 ? 1 : -1, sy = d[1] > 0 ? 1 : -1, sz = d[2] > 0 ? 1 : -1;
        double ix = Math.abs(1 / d[0]), iy = Math.abs(1 / d[1]), iz = Math.abs(1 / d[2]);
        double mx = (sx > 0 ? x + 1 - o[0] : o[0] - x) * ix, my = (sy > 0 ? y + 1 - o[1] : o[1] - y) * iy, mz = (sz > 0 ? z + 1 - o[2] : o[2] - z) * iz;
        double t = 0;
        boolean inWater = wetAt(x, y, z);
        double tGlass = 0; // past a pane of glass already drawn
        for (int step = 0; step < 400 && t < FOG_FAR + 2; step++) {
            double next = Math.min(mx, Math.min(my, mz));
            int code = at(x, y, z);
            if (wetAt(x, y, z) && !inWater) {
                // The surface: a translucent blue skin over whatever's under it (water's top sits at 14/16).
                double ty = (y + 14 / 16.0 - o[1]) / d[1];
                if (d[1] < 0 && ty >= t - 1e-6 && ty <= next) {
                    double[] p = {o[0] + d[0] * ty, o[1] + d[1] * ty, o[2] + d[2] * ty};
                    double[] l = shade(p, new double[] {0, 1, 0});
                    double ripple = 0.9 + 0.1 * Math.sin(p[0] * 3.1 + Math.sin(p[2] * 2.3) * 2);
                    double[] w = {0.22 * ripple, 0.40 * ripple, 0.72 * ripple};
                    double a = 0.55 * through, f = fog(ty);
                    for (int i = 0; i < 3; i++) col[i] += a * (w[i] * l[i] * 1.6 * (1 - f) + FOG[i] * f);
                    through *= 0.45;
                    inWater = true;
                }
            } else if (!wetAt(x, y, z)) {
                inWater = false;
            }
            // Partitions stand a block and a half tall: their top half shows in the cell above.
            int under = at(x, y - 1, z);
            double t0 = Math.max(t, tGlass);
            Hit tall = Tile.kind(under) == Tile.PARTITION ? traceBlock(under, x, y - 1, z, o, d, t0, next) : null;
            if (tall != null) {
                code = under;
            }
            // Doors, lamps, vents and outlets stand a little proud of their block, into this one.
            if (tall == null && (Tile.kind(code) == Tile.AIR || Tile.kind(code) == Tile.WATER)) {
                for (int[] n : NEIGHBOURS) {
                    int nc = at(x + n[0], y + n[1], z + n[2]);
                    if (!protrudes(nc)) continue;
                    Hit h = traceBlock(nc, x + n[0], y + n[1], z + n[2], o, d, t0, next);
                    if (h != null && (tall == null || h.t < tall.t)) { tall = h; code = nc; }
                }
            }
            if (tall != null || Tile.kind(code) != Tile.AIR && Tile.kind(code) != Tile.WATER) {
                Hit hit = tall != null ? tall : traceBlock(code, x, y, z, o, d, t0, next);
                if (hit != null && hit.alpha < 1) {
                    // Glass: tint by what it shows, then look on through it.
                    double[] p = {o[0] + d[0] * hit.t, o[1] + d[1] * hit.t, o[2] + d[2] * hit.t};
                    double[] l = shade(p, hit.normal);
                    double f = fog(hit.t);
                    for (int i = 0; i < 3; i++) {
                        double c = ((hit.rgb >> (16 - 8 * i)) & 255) / 255.0 * l[i];
                        col[i] += through * hit.alpha * (c * (1 - f) + FOG[i] * f);
                    }
                    through *= 1 - hit.alpha;
                    tGlass = hit.t + 1e-4;
                    hit = null;
                    tall = null;
                    code = at(x, y, z);
                    // Anything else in this cell past the glass (furniture behind a rail).
                    if (Tile.kind(code) != Tile.AIR && Tile.kind(code) != Tile.WATER && Tile.kind(code) != Tile.STOREFRONT
                            && Tile.kind(code) != Tile.GLASS_RAIL) hit = traceBlock(code, x, y, z, o, d, tGlass, next);
                    if (hit != null && hit.alpha < 1) hit = null;
                }
                if (hit != null) {
                    double[] p = {o[0] + d[0] * hit.t, o[1] + d[1] * hit.t, o[2] + d[2] * hit.t};
                    // A sodium lamp's lens is the underside of its housing, hung below the block.
                    boolean lens = Tile.kind(code) == Tile.SODIUM_LAMP && Tile.variant(code) != Tile.LAMP_DEAD && hit.normal[1] < -0.5
                            && p[1] - Math.floor(p[1]) > 0.5;
                    // rf156: whatever hangs below a chandelier or a pendant (and a sconce's shade, a reading lamp) glows.
                    int kk = Tile.kind(code);
                    if ((kk == Tile.CHANDELIER || kk == Tile.PENDANT) && (Tile.variant(code) & 3) != Tile.LAMP_DEAD && p[1] - Math.floor(p[1]) > 0.3
                            && p[1] - Math.floor(p[1]) < 0.999) lens = true;
                    if ((kk == Tile.SCONCE && ((Tile.variant(code) >> 2) & 3) != Tile.LAMP_DEAD) || (kk == Tile.READING_LAMP && Tile.variant(code) != Tile.LAMP_DEAD)
                            || (kk == Tile.HOTEL_LAMP && Tile.variant(code) != Tile.LAMP_DEAD)) lens = true;
                    double[] l = glows(code, hit.normal) || lens ? new double[] {1.05, 1.05, 1.02} : shade(p, hit.normal);
                    if (Tile.kind(code) == Tile.BOILER && emits(code) > 0 && hit.normal[1] == 0) l = new double[] {Math.max(l[0], 0.9), Math.max(l[1], 0.7), Math.max(l[2], 0.5)};
                    if (Tile.kind(code) == Tile.MONITOR && emits(code) > 0) l = new double[] {Math.max(l[0], 0.8), Math.max(l[1], 0.8), Math.max(l[2], 0.8)};
                    double f = fog(hit.t);
                    for (int i = 0; i < 3; i++) {
                        double c = ((hit.rgb >> (16 - 8 * i)) & 255) / 255.0 * l[i];
                        col[i] += through * (c * (1 - f) + FOG[i] * f);
                    }
                    return col;
                }
            }
            if (mx < my && mx < mz) { t = mx; x += sx; mx += ix; }
            else if (my < mz) { t = my; y += sy; my += iy; }
            else { t = mz; z += sz; mz += iz; }
        }
        for (int i = 0; i < 3; i++) col[i] += through * FOG[i];
        return col;
    }

    static double fog(double dist) {
        return Math.max(0, Math.min(1, (dist - FOG_NEAR) / (FOG_FAR - FOG_NEAR)));
    }

    BufferedImage render(double ex, double ey, double ez, double yawDeg, double pitchDeg, int w, int hgt, double fov) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
        // Minecraft: yaw 0 looks +z, 90 looks -x; pitch positive looks down.
        double[] fwd = {-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)};
        double[] right = {-Math.cos(yaw), 0, -Math.sin(yaw)};
        double[] cross = {right[1] * fwd[2] - right[2] * fwd[1], right[2] * fwd[0] - right[0] * fwd[2], right[0] * fwd[1] - right[1] * fwd[0]};
        double[] up = cross[1] < 0 ? new double[] {-cross[0], -cross[1], -cross[2]} : cross;
        double tan = Math.tan(Math.toRadians(fov) / 2);
        BufferedImage img = new BufferedImage(w, hgt, BufferedImage.TYPE_INT_RGB);
        int ss = 2;
        java.util.stream.IntStream.range(0, hgt).parallel().forEach(py -> {
            for (int px = 0; px < w; px++) {
                double[] acc = new double[3];
                for (int sy = 0; sy < ss; sy++) for (int sx = 0; sx < ss; sx++) {
                    double nx = ((px + (sx + 0.5) / ss) / w * 2 - 1) * tan * w / hgt;
                    double ny = (1 - (py + (sy + 0.5) / ss) / hgt * 2) * tan;
                    double[] d = {fwd[0] + right[0] * nx + up[0] * ny, fwd[1] + right[1] * nx + up[1] * ny, fwd[2] + right[2] * nx + up[2] * ny};
                    double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
                    double[] c = trace(new double[] {ex, ey, ez}, new double[] {d[0] / len, d[1] / len, d[2] / len});
                    for (int i = 0; i < 3; i++) acc[i] += c[i];
                }
                int r = (int) Math.min(255, acc[0] / (ss * ss) * 255), g = (int) Math.min(255, acc[1] / (ss * ss) * 255), b = (int) Math.min(255, acc[2] / (ss * ss) * 255);
                img.setRGB(px, py, (r << 16) | (g << 8) | b);
            }
        });
        return img;
    }

    public static void main(String[] a) throws IOException {
        long seed = Long.parseLong(a[1]);
        switch (a[0]) {
            case "list" -> {
                BackroomsLayout l = new BackroomsLayout(seed);
                int r = a.length > 2 ? Integer.parseInt(a[2]) : 3;
                for (int rz = -r; rz <= r; rz++) for (int rx = -r; rx <= r; rx++) {
                    BackroomsLayout.Placed last = null;
                    for (BackroomsLayout.Placed p : l.placements(rx, rz, Epochs.MODERN)) {
                        if (p == null || p == last) continue;
                        last = p;
                        int[] s = p.piece().showcase(p.ctx());
                        System.out.printf("%-18s floor %d  showcase %d %d %d  box %d,%d to %d,%d  mood %s%n", p.piece().id(), p.floor(), s[0], s[1], s[2],
                                p.ctx().bx0, p.ctx().bz0, p.ctx().bx1, p.ctx().bz1, p.ctx().mood);
                    }
                }
            }
            case "find" -> { // find <seed> <tile kind> <x> <z>: the nearest few blocks of that kind
                LevelPlan l = plan(seed);
                int kind = Integer.parseInt(a[2]), cx = Integer.parseInt(a[3]), cz = Integer.parseInt(a[4]);
                List<int[]> hits = new ArrayList<>();
                l.fill(cx - 48, cz - 48, 96, 96, Epochs.FRESH, (x, y, z, t) -> { if (Tile.kind(t) == kind) hits.add(new int[] {x, y, z, t}); });
                hits.sort(java.util.Comparator.comparingInt(q -> Math.abs(q[0] - cx) + Math.abs(q[2] - cz)));
                for (int[] q : hits.subList(0, Math.min(6, hits.size()))) System.out.println(q[0] + " " + q[1] + " " + q[2] + " variant " + Tile.variant(q[3]));
            }
            case "arrive" -> {
                int[] at = plan(seed).arrival(Long.parseLong(a[2]), Epochs.FRESH);
                System.out.println(at[0] + " " + at[1] + " " + at[2]);
            }
            case "shot" -> {
                double x = Double.parseDouble(a[2]), y = Double.parseDouble(a[3]), z = Double.parseDouble(a[4]);
                shot(seed, x, y, z, a, 5);
            }
            case "piece" -> {
                BackroomsLayout l = new BackroomsLayout(seed);
                String id = a[2];
                int nth = Integer.parseInt(a[3]);
                outer:
                for (int r = 0; r < 12; r++) for (int rz = -r; rz <= r; rz++) for (int rx = -r; rx <= r; rx++) {
                    if (Math.max(Math.abs(rx), Math.abs(rz)) != r) continue;
                    BackroomsLayout.Placed last = null;
                    for (BackroomsLayout.Placed p : l.placements(rx, rz, Epochs.MODERN)) {
                        if (p == null || p == last || !p.piece().id().equals(id)) continue;
                        last = p;
                        if (nth-- > 0) continue;
                        int[] s = p.piece().showcase(p.ctx());
                        Piece.Ctx c = p.ctx();
                        System.out.println(id + " at " + c.bx0 + "," + c.bz0 + " to " + c.bx1 + "," + c.bz1 + " floor " + p.floor() + " showcase " + java.util.Arrays.toString(s));
                        shot(seed, s[0] + 0.5 + Double.parseDouble(a[4]), s[1] + 1.62 + Double.parseDouble(a[5]), s[2] + 0.5 + Double.parseDouble(a[6]), a, 7);
                        break outer;
                    }
                }
            }
            default -> throw new IllegalArgumentException(a[0]);
        }
    }

    static void shot(long seed, double x, double y, double z, String[] a, int i) throws IOException {
        BackroomsPreview p = new BackroomsPreview(seed, (int) Math.floor(x), (int) Math.floor(z));
        int w = a.length > i + 3 ? Integer.parseInt(a[i + 3]) : 960, h = a.length > i + 4 ? Integer.parseInt(a[i + 4]) : 540;
        double fov = a.length > i + 5 ? Double.parseDouble(a[i + 5]) : 70;
        BufferedImage img = p.render(x, y, z, Double.parseDouble(a[i]), Double.parseDouble(a[i + 1]), w, h, fov);
        File out = new File(a[i + 2]);
        if (out.getParentFile() != null) out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        System.out.println("wrote " + out);
    }
}
