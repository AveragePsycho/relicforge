package com.jams.relicforge.core.visual;

import java.util.List;

/**
 * P7b (audit 2026-10-25, finding 14): the small things in the world the Backrooms floor stock's payloads leave, so a
 * Falling Tile drops a tile and a Live Outlet throws a spark instead of only a vanilla effect swirl. A payload names one
 * with the {@code "prop"} effect ({@code {"type": "prop", "prop": "ceiling_tile"}}); it lands on what the power hits (or
 * on the caster, with {@code "target": "self"}), changes nothing, and is drawn client-side (client.vfx.FloorPropVfx) as
 * PowerCue.PROP, whose theme is the prop's place in {@link #NAMES}. Append only: the index is sent.
 */
public final class FloorProps {
    private FloorProps() {}

    public static final List<String> NAMES = List.of(
            // the Lobby
            "outlet_spark", "ceiling_tile", "almond_water",
            // the Parkade
            "sodium_halo", "fender_bender", "oil_splash",
            // the Boiler Rooms
            "tenderiser", "shrink_wrap", "meat_hook",
            // the Pool Rooms
            "cannonball", "aquamarine", "cold_plunge",
            // the Mall
            "muzak", "free_sample", "posed",
            // the Hotel
            "room_217", "minibar", "sleepwalker",
            // the School
            "chalk_outline", "fire_drill", "spitball",
            // the Library
            "paper_cut", "fine_print", "bookmark",
            // Nether/End step 7: the Plenum's slag, the Interstice's staples
            "slag", "staples");

    /** The prop's index (its cue theme), or -1 for one the mod doesn't know. */
    public static int index(String name) {
        return NAMES.indexOf(name);
    }
}
