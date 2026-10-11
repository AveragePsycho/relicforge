package com.jams.relicforge.core.element;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a datapack element is (rf206): the optional {@code "element"} block of an element's JSON. Everything
 * here is optional. An element borrows whatever it doesn't set from the built-in element it is
 * {@code like}: its motion, its leanings (which rites, calamities, tenets and names suit it), its
 * stats, and any look or sound it leaves out. Example, wind:
 * <pre>
 * "element": {
 *   "like": "force",
 *   "name": "Wind",
 *   "color": "#CFEFE6",
 *   "damage_type": "gale",
 *   "particle": "minecraft:cloud",
 *   "look": {"body": "wisp", "debris": "puff", "accent": "twinkle", "decal": "ripple"},
 *   "cast_sound": "minecraft:entity.phantom.flap",
 *   "impact_sound": "minecraft:entity.player.attack.sweep",
 *   "stack_prefix": "Gusting",
 *   "stack_noun": "Windburn",
 *   "hit": {"effects": [{"type": "launch", "strength": 0.6}], "every": 4, "cue": "gust"},
 *   "rider": [{"type": "mob_effect", "effect": "minecraft:jump_boost", "target": "self"}]
 * }
 * </pre>
 *
 * @param like        the built-in element it borrows from ("" for the default, force)
 * @param name        its name in a sentence and on the guide ("" for its id, capitalised)
 * @param color       its colour as 0xRRGGBB, or -1 for its like's
 * @param damageType  the damage it deals, one of {@link ElementBook#DAMAGE_TYPES} ("" for its like's)
 * @param particle    a vanilla particle id for its plain sparks ("" for its like's)
 * @param look        the mod's particles it's drawn with, by role (body, debris, accent, decal), names from
 *                    {@link ElementBook#PARTICLES}; roles left out are its like's
 * @param castSound   a sound id for casting ("" for its like's)
 * @param impactSound a sound id for landing ("" for its like's)
 * @param stackPrefix the word before its marks' name ("Gusting Buffeting"), "" for its like's
 * @param stackNoun   its marks' name ("" for its like's)
 * @param unknown     fields this block has that aren't element fields (a typo), for the load log
 * @param hit         what its hits do besides their damage (rf255): {@link Hit}, or {@link Hit#NONE}
 * @param rider       what a passive relic of it keeps up on its wearer (rf255): "attribute", "resist" and "mob_effect"
 *                    effects on "self", as a data boon holds them; empty to ride as its like
 */
public record ElementSpec(String like, String name, int color, String damageType, String particle, Map<String, String> look,
                          String castSound, String impactSound, String stackPrefix, String stackNoun, List<String> unknown,
                          Hit hit, List<com.jams.relicforge.core.compose.EffectSpec> rider) {

    public static final ElementSpec NONE = new ElementSpec("", "", -1, "", "", Map.of(), "", "", "", "", List.of());

    /** The fields an element block may have. */
    public static final List<String> FIELDS = List.of("like", "name", "color", "damage_type", "particle", "look",
            "cast_sound", "impact_sound", "stack_prefix", "stack_noun", "hit", "rider");

    /** An element block with no hit or rider of its own (as rf206 wrote them). */
    public ElementSpec(String like, String name, int color, String damageType, String particle, Map<String, String> look,
                       String castSound, String impactSound, String stackPrefix, String stackNoun, List<String> unknown) {
        this(like, name, color, damageType, particle, look, castSound, impactSound, stackPrefix, stackNoun, unknown, Hit.NONE, List.of());
    }

    /** This element with a hit and a rider of its own. */
    public ElementSpec with(Hit hit, List<com.jams.relicforge.core.compose.EffectSpec> rider) {
        return new ElementSpec(like, name, color, damageType, particle, look, castSound, impactSound, stackPrefix, stackNoun, unknown,
                hit, rider);
    }

    /**
     * What an element's hits do besides their damage (rf255): {@code effects} land on each creature a power of it strikes
     * (the composed primitives that work on a target, {@link ElementBook#HIT_EFFECTS}), then that creature is spared them for
     * {@code every} seconds, so beams and auras don't hold it forever. {@code cue} is how the hit shows
     * ({@link ElementBook#HIT_CUES}; "" for a burst in the element's own particles). Example, wind:
     * <pre>
     * "hit": {"effects": [{"type": "launch", "strength": 0.6}], "every": 4, "cue": "gust"}
     * </pre>
     */
    public record Hit(List<com.jams.relicforge.core.compose.EffectSpec> effects, double every, String cue, List<String> unknown) {
        public static final Hit NONE = new Hit(List.of(), 0, "", List.of());
        /** How long a creature is spared when a hit block doesn't say. */
        public static final double DEFAULT_EVERY = 4;
        public static final List<String> FIELDS = List.of("effects", "every", "cue");

        public Hit {
            effects = List.copyOf(effects == null ? List.of() : effects);
            cue = cue == null ? "" : cue;
            unknown = List.copyOf(unknown == null ? List.of() : unknown);
        }

        public Hit(List<com.jams.relicforge.core.compose.EffectSpec> effects, double every, String cue) {
            this(effects, every, cue, List.of());
        }

        public boolean isEmpty() {
            return effects.isEmpty();
        }

        /** The seconds a creature is spared after a hit. */
        public double spared() {
            return every > 0 ? every : DEFAULT_EVERY;
        }

        static Hit read(Object v) {
            if (!(v instanceof Map<?, ?> m)) return NONE;
            List<String> unknown = new ArrayList<>();
            for (Object k : m.keySet()) if (!FIELDS.contains(String.valueOf(k))) unknown.add("hit." + k);
            Object every = m.get("every");
            return new Hit(com.jams.relicforge.core.data.AxisJson.effects(m.get("effects")),
                    every instanceof Number n ? n.doubleValue() : 0, str(m, "cue"), unknown);
        }

        Map<String, Object> write() {
            Map<String, Object> j = new LinkedHashMap<>();
            j.put("effects", com.jams.relicforge.core.data.AxisJson.writeEffects(effects));
            if (every > 0) j.put("every", every);
            if (!cue.isEmpty()) j.put("cue", cue);
            return j;
        }
    }
    /** The roles in its {@code look}. */
    public static final List<String> ROLES = List.of("body", "debris", "accent", "decal");

    public ElementSpec {
        like = like == null ? "" : like;
        name = name == null ? "" : name;
        damageType = damageType == null ? "" : damageType;
        particle = particle == null ? "" : particle;
        look = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(look == null ? Map.of() : look));
        castSound = castSound == null ? "" : castSound;
        impactSound = impactSound == null ? "" : impactSound;
        stackPrefix = stackPrefix == null ? "" : stackPrefix;
        stackNoun = stackNoun == null ? "" : stackNoun;
        unknown = List.copyOf(unknown == null ? List.of() : unknown);
        hit = hit == null ? Hit.NONE : hit;
        rider = List.copyOf(rider == null ? List.of() : rider);
    }

    public boolean isEmpty() {
        return equals(NONE);
    }

    /** A look written in order, role then particle: {@code roles("body", "wisp", "decal", "ripple")}. */
    public static Map<String, String> roles(String... roleParticle) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < roleParticle.length; i += 2) out.put(roleParticle[i], roleParticle[i + 1]);
        return out;
    }

    /** This element's look for {@code role}, or "" to borrow it. */
    public String look(String role) {
        return look.getOrDefault(role, "");
    }

    // --- JSON -------------------------------------------------------------------------------

    /** Reads an {@code "element"} block (anything that isn't an object reads as {@link #NONE}). */
    public static ElementSpec read(Object v) {
        if (!(v instanceof Map<?, ?> m)) return NONE;
        List<String> unknown = new ArrayList<>();
        for (Object k : m.keySet()) if (!FIELDS.contains(String.valueOf(k))) unknown.add(String.valueOf(k));
        Map<String, String> look = new LinkedHashMap<>();
        if (m.get("look") instanceof Map<?, ?> l) {
            for (Map.Entry<?, ?> e : l.entrySet()) {
                String role = String.valueOf(e.getKey());
                if (!ROLES.contains(role)) unknown.add("look." + role);
                else look.put(role, String.valueOf(e.getValue()).toLowerCase(Locale.ROOT));
            }
        }
        Object c = m.get("color");
        int color = c == null ? -1 : parseColor(String.valueOf(c));
        if (c != null && color < 0) unknown.add("color \"" + c + "\" (colours are written #RRGGBB)");
        Hit hit = Hit.read(m.get("hit"));
        unknown.addAll(hit.unknown());
        if (m.containsKey("hit") && !(m.get("hit") instanceof Map)) unknown.add("hit (a hit is a block: {\"effects\": [...], \"every\": 4})");
        return new ElementSpec(str(m, "like"), str(m, "name"), color, str(m, "damage_type"), str(m, "particle"), look,
                str(m, "cast_sound"), str(m, "impact_sound"), str(m, "stack_prefix"), str(m, "stack_noun"), unknown,
                new Hit(hit.effects(), hit.every(), hit.cue()), com.jams.relicforge.core.data.AxisJson.effects(m.get("rider")));
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        if (!like.isEmpty()) j.put("like", like);
        if (!name.isEmpty()) j.put("name", name);
        if (color >= 0) j.put("color", String.format(Locale.ROOT, "#%06X", color));
        if (!damageType.isEmpty()) j.put("damage_type", damageType);
        if (!particle.isEmpty()) j.put("particle", particle);
        if (!look.isEmpty()) j.put("look", new LinkedHashMap<>(look));
        if (!castSound.isEmpty()) j.put("cast_sound", castSound);
        if (!impactSound.isEmpty()) j.put("impact_sound", impactSound);
        if (!stackPrefix.isEmpty()) j.put("stack_prefix", stackPrefix);
        if (!stackNoun.isEmpty()) j.put("stack_noun", stackNoun);
        if (!hit.isEmpty()) j.put("hit", hit.write());
        if (!rider.isEmpty()) j.put("rider", com.jams.relicforge.core.data.AxisJson.writeEffects(rider));
        return j;
    }

    /** "#RRGGBB" (or "RRGGBB", "0xRRGGBB") as 0xRRGGBB; -1 if it isn't one. */
    static int parseColor(String s) {
        String hex = s.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        else if (hex.startsWith("0x") || hex.startsWith("0X")) hex = hex.substring(2);
        if (!hex.matches("[0-9a-fA-F]{6}")) return -1;
        return Integer.parseInt(hex, 16);
    }

    private static String str(Map<?, ?> m, String key) {
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}
