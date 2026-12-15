package com.jams.relicforge.core.city;

import java.util.Locale;

/**
 * What a spot in an outbreak city is (zombie outbreak brief C, "site lookup"): the kind of building it stands in, read
 * from the loot tables its containers were given when the city was built. Ground Zero builds its cities in code, with no
 * structure pieces to ask, but every building's containers carry a table named for the building:
 * {@code groundzero:chests/<kind>}. {@link #NONE} is open street, or a building whose containers were already opened
 * before it was read: strains then follow the biome alone.
 */
public enum CitySite {
    NONE, HOME, SHOP, OFFICE, PENTHOUSE, GARAGE, INDUSTRIAL, HOSPITAL, MILITARY, METRO, SEWER;

    /** Mods whose {@code chests/<kind>} tables name city buildings. */
    public static final java.util.Set<String> CITY_MODS = java.util.Set.of("groundzero");

    public final String id = name().toLowerCase(Locale.ROOT);

    /** The site a container's loot table names, or {@link #NONE} (not a city table, or a kind this doesn't know). */
    public static CitySite fromTable(String table) {
        if (table == null) return NONE;
        int colon = table.indexOf(':');
        if (colon <= 0 || !CITY_MODS.contains(table.substring(0, colon))) return NONE;
        String path = table.substring(colon + 1);
        if (!path.startsWith("chests/")) return NONE;
        return byId(path.substring("chests/".length()));
    }

    /** By lower-case name, {@link #NONE} if unknown. */
    public static CitySite byId(String id) {
        for (CitySite s : values()) if (s.id.equals(id)) return s;
        return NONE;
    }

    /** Underground sites (dark, wet, close): metro and sewer. */
    public boolean underground() {
        return this == METRO || this == SEWER;
    }
}
