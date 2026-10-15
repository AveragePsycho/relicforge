package com.jams.relicforge.core.nav;

import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The minimap's motifs (Jams, 2026-10-15: "a passive minimap relic along with the suite of motifs that give it granular
 * utility"). The {@code minimap} boon draws the land around you in a corner of the screen with you and your waymark on
 * it; each motif adds one thing to it. They are motifs only a relic with the minimap boon rolls (they need the
 * {@link #TAG} its boon provides), and since a pure passive has no payloads its minimap motifs take those slots too
 * ({@link com.jams.relicforge.core.role.Roles#boonMotifSlots}). The client reads them off the working minimap relic (client.nav.ClientMinimap).
 */
public enum MapMotif {
    /** Monsters as red pips; any closing on you pulse. */
    WATCH("map_watch", 8, Rarity.COMMON, "of the Watch", "of Sentries"),
    /** Animals, villagers and other peaceable creatures as pale pips; your tamed ones green. */
    HERD("map_herd", 7, Rarity.COMMON, "of the Herd", "of Pastures"),
    /** Other players as blue arrows that face the way they face, named when close. */
    KIN("map_kin", 6, Rarity.COMMON, "of Kinship", "of the Fellowship"),
    /** Ore veins near you, a gem pin each in the ore's colour. */
    LODES("map_lodes", 4, Rarity.UNCOMMON, "of Lodes", "of the Seam"),
    /** Chests, barrels and other containers as small box pins. */
    HOARDS("map_hoards", 5, Rarity.COMMON, "of Hoards", "of Plunder"),
    /** Monster spawners as cage pins, with the ring they wake inside. */
    CAGES("map_cages", 4, Rarity.UNCOMMON, "of Cages", "of the Brood"),
    /** Where you last died: a cross, or a cross on the rim pointing the way with how far. */
    FALLEN("map_fallen", 6, Rarity.COMMON, "of the Fallen", "of Last Rites"),
    /** Your bed (or the world's spawn): a hearth pin, or on the rim the way home with how far. */
    HEARTH("map_hearth", 6, Rarity.COMMON, "of Hearths", "of Homecoming"),
    /** Your coordinates, facing and biome on a plaque under the map (and your chunk with Charts). */
    BEARINGS("map_bearings", 8, Rarity.COMMON, "of Bearings", "of the Sextant"),
    /** The map turns with you, the way you face always up, north marked on the rim. */
    HELM("map_helm", 7, Rarity.COMMON, "of the Helm", "of the Wheel"),
    /** Chunk borders ruled over the map. */
    CHARTS("map_charts", 5, Rarity.COMMON, "of Charts", "of the Surveyor"),
    /** A dotted trail of where you walked these last five minutes, fading with age. */
    FOOTSTEPS("map_footsteps", 6, Rarity.COMMON, "of Footsteps", "of the Wanderer"),
    /** Ground dark enough for monsters to rise on is hatched red. */
    SHADOWS("map_shadows", 5, Rarity.UNCOMMON, "of Shadows", "of the Lightless"),
    /** Shots in the air streak across the map; the rim flashes toward monsters close behind you. */
    WARNING("map_warning", 4, Rarity.UNCOMMON, "of Warning", "of the Alarm"),
    /** Contour lines every few blocks of height, and land tinted by how high it stands. */
    CONTOURS("map_contours", 5, Rarity.COMMON, "of Contours", "of Relief"),
    /** The map shows twice the land, at half the detail. */
    HORIZONS("map_horizons", 3, Rarity.RARE, "of Horizons", "of the Far Reach");

    /** What the minimap boon provides, and every map motif needs. */
    public static final String TAG = "minimap";

    public final String id;
    public final int weight;
    public final Rarity minRarity;
    public final List<String> phrases;

    MapMotif(String id, int weight, Rarity minRarity, String... phrases) {
        this.id = id;
        this.weight = weight;
        this.minRarity = minRarity;
        this.phrases = List.of(phrases);
    }

    public static MapMotif byId(String id) {
        for (MapMotif m : values()) if (m.id.equals(id)) return m;
        return null;
    }

    /** The map motifs among a relic's motif ids, in its order. */
    public static List<MapMotif> of(List<String> motifs) {
        List<MapMotif> out = new ArrayList<>();
        for (String id : motifs) {
            MapMotif m = byId(id.toLowerCase(Locale.ROOT));
            if (m != null && !out.contains(m)) out.add(m);
        }
        return out;
    }
}
