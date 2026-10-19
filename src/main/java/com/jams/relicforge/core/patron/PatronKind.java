package com.jams.relicforge.core.patron;

import java.util.List;
import java.util.Map;

/**
 * One kind of patron a relic can be bound to (idea 16, the Patron cornerstone): what it is, which elements
 * draw it, the kills and offerings it likes, the deeds it asks for, its boon and the gifts it grants one by one.
 * Pure data; {@link #ALL} is the built-in table. Effect ids are registry ids the Minecraft layer looks up.
 *
 * @param id        stable id, saved in the rite ({@code patron} param)
 * @param title     its English title ("the Drowned God"), part of the signature's name
 * @param lean      element to weight: how strongly a relic of that element draws this patron
 * @param likes     kill categories it counts as offerings ({@link Categories})
 * @param offerings item id to favour, what it takes from your hands on the panel
 * @param boon      what a boon gives, for the boon's seconds
 * @param gifts     what it grants for good once unlocked, in order (while its mood is content or better)
 * @param asks      the deeds it asks for, weighted
 * @param tint      its colour (the called patron's body, the panel's gauge)
 */
public record PatronKind(String id, String title, Map<String, Integer> lean, List<String> likes, Map<String, Double> offerings,
                         List<Effect> boon, List<Effect> gifts, List<Ask> asks, int tint) {

    /** A mob effect by registry id, at an amplifier (0 is level I). */
    public record Effect(String id, int amplifier) {}

    /**
     * A deed it may ask for.
     *
     * @param type   {@link PatronRequest#SLAY}, {@link PatronRequest#VISIT}, {@link PatronRequest#KEEP} or {@link PatronRequest#OFFER}
     * @param target a kill category, a place, a rule or an item id
     * @param weight how often it asks this
     */
    public record Ask(String type, String target, int weight) {}

    public PatronKind {
        lean = Map.copyOf(lean);
        likes = List.copyOf(likes);
        offerings = Map.copyOf(offerings);
        boon = List.copyOf(boon);
        gifts = List.copyOf(gifts);
        asks = List.copyOf(asks);
    }

    /** How strongly a relic with these elements draws it. */
    public int pull(List<String> elements) {
        int w = 0;
        for (String e : elements) w += lean.getOrDefault(e, 0);
        return w;
    }

    public boolean likes(String category) {
        return likes.contains(category);
    }

    private static Effect fx(String id, int amp) {
        return new Effect(id, amp);
    }

    private static Ask ask(String type, String target, int weight) {
        return new Ask(type, target, weight);
    }

    public static final PatronKind DROWNED_GOD = new PatronKind("drowned_god", "the Drowned God",
            Map.of("water", 3, "ice", 2, "sound", 1),
            List.of(Categories.WATER, Categories.UNDEAD),
            Map.of("minecraft:cod", 1.5, "minecraft:salmon", 1.5, "minecraft:tropical_fish", 2.5, "minecraft:pufferfish", 3.0,
                    "minecraft:prismarine_shard", 2.0, "minecraft:prismarine_crystals", 3.0, "minecraft:nautilus_shell", 12.0,
                    "minecraft:heart_of_the_sea", 40.0),
            List.of(fx("minecraft:dolphins_grace", 0), fx("minecraft:water_breathing", 0), fx("minecraft:regeneration", 1)),
            List.of(fx("minecraft:water_breathing", 0), fx("minecraft:dolphins_grace", 0), fx("minecraft:conduit_power", 0),
                    fx("minecraft:resistance", 0)),
            List.of(ask(PatronRequest.SLAY, Categories.WATER, 3), ask(PatronRequest.SLAY, Categories.UNDEAD, 2),
                    ask(PatronRequest.VISIT, Places.OCEAN, 2), ask(PatronRequest.VISIT, Places.DEEP, 1),
                    ask(PatronRequest.OFFER, "minecraft:cod", 2), ask(PatronRequest.KEEP, Rules.UNARMOURED, 1)),
            0x3E8FA8);

    public static final PatronKind STARVED_SAINT = new PatronKind("starved_saint", "the Starved Saint",
            Map.of("radiance", 3, "blood", 2, "verdant", 1),
            List.of(Categories.UNDEAD, Categories.ILLAGER),
            Map.of("minecraft:bread", 1.0, "minecraft:honey_bottle", 2.0, "minecraft:cake", 6.0, "minecraft:golden_carrot", 3.0,
                    "minecraft:golden_apple", 10.0, "minecraft:enchanted_golden_apple", 50.0),
            List.of(fx("minecraft:instant_health", 1), fx("minecraft:absorption", 1), fx("minecraft:regeneration", 0)),
            List.of(fx("minecraft:saturation", 0), fx("minecraft:absorption", 0), fx("minecraft:health_boost", 0),
                    fx("minecraft:resistance", 0)),
            List.of(ask(PatronRequest.KEEP, Rules.FASTING, 3), ask(PatronRequest.SLAY, Categories.UNDEAD, 3),
                    ask(PatronRequest.SLAY, Categories.ILLAGER, 1), ask(PatronRequest.OFFER, "minecraft:bread", 2),
                    ask(PatronRequest.KEEP, Rules.UNSCATHED, 1)),
            0xE8D9A0);

    public static final PatronKind ARCHIVIST_ECHO = new PatronKind("archivist_echo", "the Archivist's Echo",
            Map.of("psychic", 3, "void", 2, "spatial", 1, "sound", 1),
            List.of(Categories.ENDER, Categories.ILLAGER),
            Map.of("minecraft:paper", 0.5, "minecraft:book", 2.0, "minecraft:writable_book", 3.0, "minecraft:written_book", 6.0,
                    "minecraft:ink_sac", 1.0, "minecraft:glow_ink_sac", 2.0, "minecraft:enchanted_book", 10.0,
                    "minecraft:experience_bottle", 4.0),
            List.of(fx("minecraft:night_vision", 0), fx("minecraft:haste", 1), fx("minecraft:luck", 1)),
            List.of(fx("minecraft:night_vision", 0), fx("minecraft:haste", 0), fx("minecraft:luck", 0), fx("minecraft:speed", 0)),
            List.of(ask(PatronRequest.SLAY, Categories.ENDER, 2), ask(PatronRequest.VISIT, Places.BACKROOMS, 2),
                    ask(PatronRequest.VISIT, Places.END, 1), ask(PatronRequest.OFFER, "minecraft:book", 3),
                    ask(PatronRequest.SLAY, Categories.ILLAGER, 1)),
            0x9B7FD0);

    public static final PatronKind ASH_TYRANT = new PatronKind("ash_tyrant", "the Ash Tyrant",
            Map.of("fire", 3, "metal", 1, "earth", 1, "lightning", 1),
            List.of(Categories.NETHER, Categories.MONSTER),
            Map.of("minecraft:coal", 0.5, "minecraft:charcoal", 0.5, "minecraft:blaze_powder", 2.0, "minecraft:blaze_rod", 4.0,
                    "minecraft:magma_cream", 3.0, "minecraft:gold_ingot", 3.0, "minecraft:netherite_scrap", 25.0),
            List.of(fx("minecraft:strength", 1), fx("minecraft:fire_resistance", 0)),
            List.of(fx("minecraft:fire_resistance", 0), fx("minecraft:strength", 0), fx("minecraft:resistance", 0), fx("minecraft:speed", 0)),
            List.of(ask(PatronRequest.SLAY, Categories.NETHER, 3), ask(PatronRequest.VISIT, Places.NETHER, 2),
                    ask(PatronRequest.SLAY, Categories.MONSTER, 2), ask(PatronRequest.OFFER, "minecraft:coal", 2),
                    ask(PatronRequest.KEEP, Rules.UNARMOURED, 1)),
            0xD0602A);

    public static final PatronKind GREEN_CRONE = new PatronKind("green_crone", "the Green Crone",
            Map.of("verdant", 3, "earth", 1, "corrosive", 1, "wind", 1),
            List.of(Categories.ARTHROPOD, Categories.ILLAGER),
            Map.of("minecraft:bone_meal", 0.5, "minecraft:wheat_seeds", 0.25, "minecraft:sweet_berries", 1.0, "minecraft:glow_berries", 2.0,
                    "minecraft:honeycomb", 2.0, "minecraft:oak_sapling", 1.0, "minecraft:spider_eye", 1.5),
            List.of(fx("minecraft:regeneration", 1), fx("minecraft:speed", 0), fx("minecraft:jump_boost", 1)),
            List.of(fx("minecraft:speed", 0), fx("minecraft:jump_boost", 0), fx("minecraft:regeneration", 0), fx("minecraft:luck", 0)),
            List.of(ask(PatronRequest.SLAY, Categories.ARTHROPOD, 3), ask(PatronRequest.SLAY, Categories.ILLAGER, 2),
                    ask(PatronRequest.OFFER, "minecraft:bone_meal", 2), ask(PatronRequest.VISIT, Places.HEIGHTS, 1),
                    ask(PatronRequest.KEEP, Rules.FASTING, 1)),
            0x6FA84A);

    public static final PatronKind HUNGERING_DARK = new PatronKind("hungering_dark", "the Hungering Dark",
            Map.of("shadow", 3, "necrotic", 2, "void", 1, "blood", 1),
            List.of(Categories.MONSTER, Categories.BEAST),
            Map.of("minecraft:rotten_flesh", 0.25, "minecraft:bone", 0.5, "minecraft:spider_eye", 1.0, "minecraft:ender_pearl", 3.0,
                    "minecraft:echo_shard", 8.0, "minecraft:wither_skeleton_skull", 30.0),
            List.of(fx("minecraft:strength", 0), fx("minecraft:speed", 1), fx("minecraft:invisibility", 0)),
            List.of(fx("minecraft:night_vision", 0), fx("minecraft:strength", 0), fx("minecraft:speed", 0), fx("minecraft:resistance", 0)),
            List.of(ask(PatronRequest.SLAY, Categories.MONSTER, 3), ask(PatronRequest.SLAY, Categories.BEAST, 1),
                    ask(PatronRequest.VISIT, Places.DEEP, 2), ask(PatronRequest.KEEP, Rules.UNSCATHED, 2),
                    ask(PatronRequest.OFFER, "minecraft:bone", 1)),
            0x4A3A5C);

    /** Every built-in patron, in a fixed order (rolls depend on it). */
    public static final List<PatronKind> ALL = List.of(DROWNED_GOD, STARVED_SAINT, ARCHIVIST_ECHO, ASH_TYRANT, GREEN_CRONE, HUNGERING_DARK);

    /** The patron with this id, or the Hungering Dark (a relic saved by a newer version keeps working). */
    public static PatronKind of(String id) {
        for (PatronKind k : ALL) if (k.id.equals(id)) return k;
        return HUNGERING_DARK;
    }

    /** What a kill can count as, for {@link #likes} and slay requests. The Minecraft layer sorts a creature into these. */
    public static final class Categories {
        private Categories() {}

        public static final String UNDEAD = "undead", ARTHROPOD = "arthropod", ILLAGER = "illager", WATER = "water",
                NETHER = "nether", ENDER = "ender", MONSTER = "monster", BEAST = "beast";
        public static final List<String> ALL = List.of(UNDEAD, ARTHROPOD, ILLAGER, WATER, NETHER, ENDER, MONSTER, BEAST);
    }

    /** Places a visit request names. */
    public static final class Places {
        private Places() {}

        /** The Nether, the End, the mod's Backrooms levels, under y 0, above y 150, out on the ocean. */
        public static final String NETHER = "nether", END = "the_end", BACKROOMS = "backrooms", DEEP = "deep", HEIGHTS = "heights",
                OCEAN = "ocean";
        public static final List<String> ALL = List.of(NETHER, END, BACKROOMS, DEEP, HEIGHTS, OCEAN);
    }

    /** Rules a keep request names: kept for a time, broken by the act. */
    public static final class Rules {
        private Rules() {}

        /** Take no damage; eat nothing; wear no armour. */
        public static final String UNSCATHED = "unscathed", FASTING = "fasting", UNARMOURED = "unarmoured";
        public static final List<String> ALL = List.of(UNSCATHED, FASTING, UNARMOURED);
    }
}
