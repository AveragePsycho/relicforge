package com.jams.relicforge.core.mimicry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What every move a Mimicry relic can watch becomes once copied (rf443): a delivery, payloads and elements, so a copy
 * casts through the same machinery as any relic. Moves are named by who makes them and what they did:
 * <ul>
 *   <li>vanilla creatures by entity id and {@link Event} (a skeleton's {@code shot}, a creeper's {@code blast});</li>
 *   <li>Facsimiles by their kit move, the Blight Hegemon and the Leviathan by theirs;</li>
 *   <li>Department Heads by level and room move, read against the pool, since most of their moves share a name with
 *       the relic entry they drop ({@link #head});</li>
 *   <li>another relic's cast by that relic ({@link #relic}).</li>
 * </ul>
 * A move nobody wrote down here can't be copied: the hunt is for these.
 */
public final class MoveBook {
    private MoveBook() {}

    /** What a vanilla creature was seen doing. */
    public enum Event {
        /** It loosed something: an arrow, a fireball, a skull, spit, a thrown brew. */
        SHOT,
        /** It blew up, or set off a blast. */
        BLAST,
        /** It struck something (a bite, a slam, a beam's damage). */
        STRIKE,
        /** It teleported. */
        BLINK
    }

    /** A move as a copy casts it, before it's tied to whoever made it. */
    public record Template(String move, String delivery, List<String> payloads, List<String> elements) {
        public Template {
            payloads = List.copyOf(payloads);
            elements = List.copyOf(elements);
        }
    }

    private static Template t(String move, String delivery, List<String> payloads, String element) {
        return new Template(move, delivery, payloads, List.of(element));
    }

    private static final Map<String, Template> VANILLA = new HashMap<>();

    private static void v(String entity, Event e, Template t) {
        VANILLA.put(entity + "/" + e.name().toLowerCase(java.util.Locale.ROOT), t);
    }

    /** Vanilla creatures that count as bosses: their moves are trophies (Forge's boss tag adds any mod's). */
    public static final Set<String> VANILLA_BOSSES = Set.of("minecraft:wither", "minecraft:ender_dragon", "minecraft:warden",
            "minecraft:elder_guardian");

    static {
        // 2026-10-23 (Jams 9A): the moves that fit them land as the damage payloads do (impact, lacerate, hone, aftershock,
        // breach, grievous, spillover) rather than all as burst.
        String mc = "minecraft:";
        v(mc + "skeleton", Event.SHOT, t("arrow", "bolt", List.of("burst_damage"), "force"));
        v(mc + "stray", Event.SHOT, t("frost_arrow", "bolt", List.of("burst_damage", "slow"), "ice"));
        v(mc + "pillager", Event.SHOT, t("crossbow", "piercing_lance", List.of("burst_damage"), "metal"));
        v(mc + "piglin", Event.SHOT, t("crossbow", "piercing_lance", List.of("burst_damage"), "metal"));
        v(mc + "blaze", Event.SHOT, t("fireballs", "scattershot", List.of("ignite"), "fire"));
        v(mc + "ghast", Event.SHOT, t("fireball", "rebound_orb", List.of("burst_damage", "knockback"), "fire"));
        v(mc + "shulker", Event.SHOT, t("bullet", "magic_missile", List.of("levitate"), "spatial"));
        v(mc + "llama", Event.SHOT, t("spit", "bolt", List.of("spitball"), "water"));
        v(mc + "trader_llama", Event.SHOT, t("spit", "bolt", List.of("spitball"), "water"));
        v(mc + "witch", Event.SHOT, t("brew", "lobbed_flask", List.of("weaken", "slow"), "corrosive"));
        v(mc + "drowned", Event.SHOT, t("trident", "thrown_spear", List.of("burst_damage"), "water"));
        v(mc + "snow_golem", Event.SHOT, t("snowballs", "scattershot", List.of("slow"), "ice"));
        v(mc + "evoker", Event.SHOT, t("fangs", "ground_eruption", List.of("aftershock"), "shadow"));
        v(mc + "wither", Event.SHOT, t("wither_skull", "death_orb", List.of("grievous"), "necrotic"));
        v(mc + "ender_dragon", Event.SHOT, t("dragon_breath", "dragons_breath", List.of("damage_over_time"), "void"));
        v(mc + "creeper", Event.BLAST, t("blast", "nova", List.of("spillover", "knockback"), "force"));
        v(mc + "enderman", Event.BLINK, t("blink", "blink", List.of(), "spatial"));
        v(mc + "spider", Event.STRIKE, t("pounce", "dash_strike", List.of("lacerate"), "shadow"));
        v(mc + "cave_spider", Event.STRIKE, t("venom_bite", "touch", List.of("damage_over_time"), "corrosive"));
        v(mc + "bee", Event.STRIKE, t("sting", "touch", List.of("damage_over_time"), "verdant"));
        v(mc + "wither_skeleton", Event.STRIKE, t("withering_blow", "touch", List.of("damage_over_time"), "necrotic"));
        v(mc + "magma_cube", Event.STRIKE, t("searing_hop", "touch", List.of("ignite"), "fire"));
        v(mc + "phantom", Event.STRIKE, t("swoop", "dash_strike", List.of("burst_damage"), "shadow"));
        v(mc + "ravager", Event.STRIKE, t("charge", "dash_strike", List.of("impact"), "force"));
        v(mc + "hoglin", Event.STRIKE, t("toss", "touch", List.of("knockback"), "force"));
        v(mc + "iron_golem", Event.STRIKE, t("fling", "touch", List.of("impact"), "earth"));
        v(mc + "vindicator", Event.STRIKE, t("axe", "touch", List.of("burst_damage"), "metal"));
        v(mc + "guardian", Event.STRIKE, t("beam", "piercing_lance", List.of("hone"), "water"));
        v(mc + "elder_guardian", Event.STRIKE, t("laser", "piercing_lance", List.of("burst_damage", "slow"), "water"));
        v(mc + "warden", Event.STRIKE, t("sonic_boom", "piercing_lance", List.of("breach", "knockback"), "sound"));
    }

    /** A vanilla creature's move, or null if that isn't one worth copying. */
    public static Template vanilla(String entity, Event event) {
        return VANILLA.get(entity + "/" + event.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** Every vanilla move written down, as "entity/event" (for tests and the guide). */
    public static Set<String> vanillaKeys() {
        return Set.copyOf(VANILLA.keySet());
    }

    private static final Map<String, Template> FACSIMILE = Map.ofEntries(
            Map.entry("blade", t("blade", "cleave", List.of("burst_damage"), "metal")),
            Map.entry("grab", t("grab", "touch", List.of("root"), "force")),
            Map.entry("lunge", t("lunge", "dash_strike", List.of("burst_damage"), "force")),
            Map.entry("spit", t("spit", "bolt", List.of("damage_over_time"), "corrosive")),
            Map.entry("brood", t("brood", "nova", List.of("vex_swarm"), "necrotic")),
            Map.entry("slam", t("slam", "ground_eruption", List.of("burst_damage", "knockback"), "earth")),
            Map.entry("leap", t("leap", "dash_strike", List.of("knockback"), "force")),
            Map.entry("throw", t("throw", "touch", List.of("knockback", "levitate"), "force")),
            Map.entry("roar", t("roar", "nova", List.of("fear"), "sound")),
            Map.entry("swoop", t("swoop", "dash_strike", List.of("burst_damage"), "wind")),
            Map.entry("drown", t("drown", "touch", List.of("damage_over_time", "slow"), "water")),
            Map.entry("devour", t("devour", "touch", List.of("burst_damage"), "blood")),
            Map.entry("tether", t("tether", "chain", List.of("pull"), "shadow")),
            Map.entry("ram", t("ram", "dash_strike", List.of("knockback"), "water")),
            Map.entry("thrash", t("thrash", "nova", List.of("burst_damage"), "water")));

    /** A Facsimile's kit move (core.facsimile.FacsimileKit.Move ids), or null. */
    public static Template facsimile(String move) {
        Template t = FACSIMILE.get(move);
        return t == null ? null : new Template("facsimile_" + t.move(), t.delivery(), t.payloads(), t.elements());
    }

    private static final Map<String, Template> HEGEMON = Map.of(
            "beam", t("hegemon_beam", "piercing_lance", List.of("burst_damage"), "corrosive"),
            "pulse", t("hegemon_pulse", "nova", List.of("burst_damage", "knockback"), "corrosive"),
            "lance", t("hegemon_lance", "piercing_lance", List.of("burst_damage"), "corrosive"),
            "slam", t("hegemon_slam", "meteor", List.of("burst_damage"), "corrosive"),
            "lash", t("hegemon_lash", "chain", List.of("burst_damage", "slow"), "corrosive"),
            "tether", t("hegemon_tether", "chain", List.of("pull"), "corrosive"),
            "volley", t("hegemon_volley", "arrow_storm", List.of("burst_damage"), "corrosive"),
            "dive", t("hegemon_dive", "dash_strike", List.of("burst_damage"), "corrosive"));

    /** A Blight Hegemon's move (core.blight.hegemon.HegemonMoves.Move, lower case), or null. */
    public static Template hegemon(String move) {
        return HEGEMON.get(move);
    }

    private static final Map<String, Template> LEVIATHAN = Map.of(
            "lunge", t("leviathan_lunge", "dash_strike", List.of("burst_damage"), "water"),
            "coil", t("leviathan_coil", "nova", List.of("root"), "water"),
            "dive", t("leviathan_dive", "meteor", List.of("knockback"), "water"),
            "call", t("leviathan_call", "nova", List.of("call_the_pack"), "water"),
            "suction", t("leviathan_suction", "nova", List.of("pull"), "water"),
            "lights_out", t("leviathan_lights_out", "nova", List.of("lights_out"), "shadow"),
            "tear", t("leviathan_tear", "cone", List.of("damage_over_time"), "blood"),
            "swallow", t("leviathan_swallow", "touch", List.of("burst_damage", "root"), "water"));

    /** The Leviathan's move (BossSheet.LeviathanMoves), or null. */
    public static Template leviathan(String move) {
        return LEVIATHAN.get(move);
    }

    /** The element each Backrooms level's Department Head lends its copied moves. */
    static final Map<String, String> HEAD_ELEMENTS = Map.of("lobby", "radiance", "pool_rooms", "water", "parkade", "metal",
            "boiler_rooms", "fire", "hotel", "shadow", "mall", "psychic", "library", "sound", "school", "force",
            "research_floor", "lightning");

    /**
     * A Department Head's room move. Most share an id with the relic entry the boss drops: a delivery of that id is
     * cast as it is (with a blow), a payload of that id rides a bolt; anything else is a burst around you.
     *
     * @param level      the boss's level id (its BossSheet's)
     * @param isDelivery whether an id is a delivery a copy may cast (not a rite's)
     * @param isPayload  whether an id is a payload
     */
    public static Template head(String level, String move, Predicate<String> isDelivery, Predicate<String> isPayload) {
        String element = HEAD_ELEMENTS.getOrDefault(level, "force");
        String name = "head_" + move;
        if (isDelivery.test(move)) return new Template(name, move, List.of("burst_damage"), List.of(element));
        if (isPayload.test(move)) return new Template(name, "bolt", List.of(move), List.of(element));
        return new Template(name, "nova", List.of("burst_damage"), List.of(element));
    }

    /**
     * Another relic's cast as a copy: its delivery and form, up to {@link MimicryRules#PAYLOADS_MAX} of its payloads
     * (never {@link MimicryRules#UNCOPYABLE_PAYLOADS}) and its elements.
     */
    public static Technique relic(long seed, String name, String source, String delivery, String form, List<String> payloads,
                                  List<String> elements) {
        List<String> ps = new ArrayList<>();
        for (String p : payloads) if (!MimicryRules.UNCOPYABLE_PAYLOADS.contains(p) && ps.size() < MimicryRules.PAYLOADS_MAX) ps.add(p);
        return new Technique("relic:" + seed, name, true, "relic_cast", source, delivery, form, ps,
                elements.subList(0, Math.min(2, elements.size())), 0, List.of());
    }

    /** {@code t} as copied from {@code who} (an entity's description id), under the stable {@code id}. */
    public static Technique copy(Template t, String id, String who, String source) {
        return new Technique(id, who, false, t.move(), source, t.delivery(), "", t.payloads(), t.elements(), 0, List.of());
    }
}
