package com.jams.relicforge.core.dream;

import java.util.List;
import java.util.Set;

/**
 * What a creature's dream is built from (cornerstone 25): a small round arena in the pocket dimension, its floor and
 * scattered pieces chosen by what the dreamer is, and the fears that come for the walkers. A zombie dreams a graveyard
 * full of the living that hunt it, a villager its village overrun, a sheep a meadow of wolves, a Facsimile its own
 * workshop tangle of the things it hides as. Pure: the runtime (dream.DreamService) says what kind of creature it is.
 *
 * @param id      the theme's name, for its lang line
 * @param floor   floor blocks, picked at random cell by cell
 * @param scatter blocks dotted over the floor
 * @param tangle  blocks drawn hanging and tumbling in the air above (props), the dream's look
 * @param fears   what comes at the walkers (entity type ids), picked at random
 */
public record DreamTheme(String id, List<String> floor, List<String> scatter, List<String> tangle, List<String> fears) {
    /** What the runtime knows a creature to be. */
    public static final String UNDEAD = "undead", ARTHROPOD = "arthropod", AQUATIC = "aquatic", NETHER = "nether", ILLAGER = "illager",
            VILLAGER = "villager", PLAYER = "player", GOLEM = "golem", ANIMAL = "animal", ENDER = "ender", FACSIMILE = "facsimile";

    public static final DreamTheme GRAVEYARD = new DreamTheme("graveyard", List.of("minecraft:podzol", "minecraft:coarse_dirt", "minecraft:soul_soil"),
            List.of("minecraft:cobblestone_wall", "minecraft:mossy_cobblestone_wall", "minecraft:dead_bush"),
            List.of("minecraft:cobblestone_wall", "minecraft:lantern"), List.of("minecraft:pillager"));
    public static final DreamTheme WEBS = new DreamTheme("webs", List.of("minecraft:stone", "minecraft:mossy_cobblestone", "minecraft:tuff"),
            List.of("minecraft:cobweb", "minecraft:mossy_cobblestone"), List.of("minecraft:cobweb"), List.of("minecraft:silverfish"));
    public static final DreamTheme DEEP = new DreamTheme("deep", List.of("minecraft:prismarine", "minecraft:sand", "minecraft:dark_prismarine"),
            List.of("minecraft:sea_pickle", "minecraft:tube_coral_block"), List.of("minecraft:sea_lantern", "minecraft:prismarine"),
            List.of("minecraft:drowned"));
    public static final DreamTheme INFERNO = new DreamTheme("inferno", List.of("minecraft:netherrack", "minecraft:basalt", "minecraft:blackstone"),
            List.of("minecraft:magma_block", "minecraft:nether_wart_block"), List.of("minecraft:shroomlight", "minecraft:basalt"),
            List.of("minecraft:magma_cube"));
    public static final DreamTheme MANOR = new DreamTheme("manor", List.of("minecraft:dark_oak_planks", "minecraft:spruce_planks"),
            List.of("minecraft:bookshelf", "minecraft:dark_oak_fence"), List.of("minecraft:bookshelf", "minecraft:white_carpet"),
            List.of("minecraft:vex"));
    public static final DreamTheme VILLAGE = new DreamTheme("village", List.of("minecraft:dirt_path", "minecraft:cobblestone", "minecraft:grass_block"),
            List.of("minecraft:hay_block", "minecraft:composter", "minecraft:oak_fence"), List.of("minecraft:bell", "minecraft:hay_block"),
            List.of("minecraft:zombie", "minecraft:zombie_villager"));
    public static final DreamTheme MEADOW = new DreamTheme("meadow", List.of("minecraft:grass_block", "minecraft:moss_block"),
            List.of("minecraft:poppy", "minecraft:dandelion", "minecraft:oxeye_daisy", "minecraft:tall_grass"), List.of("minecraft:oak_leaves"),
            List.of("minecraft:wolf"));
    public static final DreamTheme VOID = new DreamTheme("void", List.of("minecraft:end_stone", "minecraft:obsidian", "minecraft:purpur_block"),
            List.of("minecraft:end_rod", "minecraft:chorus_plant"), List.of("minecraft:end_stone", "minecraft:obsidian"),
            List.of("minecraft:endermite"));
    public static final DreamTheme WORKSHOP = new DreamTheme("workshop", List.of("minecraft:oak_planks", "minecraft:spruce_planks", "minecraft:stripped_oak_log"),
            List.of("minecraft:barrel", "minecraft:crafting_table", "minecraft:oak_stairs"),
            List.of("minecraft:chest", "minecraft:barrel", "minecraft:oak_log", "minecraft:crafting_table"), List.of("minecraft:vex"));
    public static final DreamTheme NOWHERE = new DreamTheme("nowhere", List.of("minecraft:gray_concrete", "minecraft:light_gray_concrete"),
            List.of("minecraft:white_concrete"), List.of("minecraft:white_concrete", "minecraft:gray_concrete"), List.of("minecraft:zombie"));

    public static final List<DreamTheme> ALL = List.of(GRAVEYARD, WEBS, DEEP, INFERNO, MANOR, VILLAGE, MEADOW, VOID, WORKSHOP, NOWHERE);

    /** The dream of a creature that is all of {@code kinds}: the first that matches, most telling first. */
    public static DreamTheme of(Set<String> kinds) {
        if (kinds.contains(FACSIMILE)) return WORKSHOP;
        if (kinds.contains(ENDER)) return VOID;
        if (kinds.contains(NETHER)) return INFERNO;
        if (kinds.contains(UNDEAD)) return GRAVEYARD;
        if (kinds.contains(ARTHROPOD)) return WEBS;
        if (kinds.contains(AQUATIC)) return DEEP;
        if (kinds.contains(ILLAGER)) return MANOR;
        if (kinds.contains(VILLAGER) || kinds.contains(PLAYER) || kinds.contains(GOLEM)) return VILLAGE;
        if (kinds.contains(ANIMAL)) return MEADOW;
        return NOWHERE;
    }

    /**
     * The memory a boss's dream sends last (a fight against it as it remembers itself): something big for a big boss,
     * a wither skeleton for the undead, else a vindicator.
     */
    public static String memory(Set<String> kinds, double width) {
        if (width >= 1.4) return "minecraft:ravager";
        if (kinds.contains(UNDEAD)) return "minecraft:wither_skeleton";
        return "minecraft:vindicator";
    }

    /** The arena's radius (floor), and the barrier wall's height round it. */
    public static final int RADIUS = 11, WALL = 5;

    /** Whether a floor cell {@code dx, dz} from the middle is part of the arena. */
    public static boolean floor(int dx, int dz) {
        return dx * dx + dz * dz <= RADIUS * RADIUS;
    }
}
