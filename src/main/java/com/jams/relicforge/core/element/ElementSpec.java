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
 *   "damage_type": "slashing",
 *   "particle": "minecraft:cloud",
 *   "look": {"body": "puff", "debris": "puff", "accent": "wisp", "decal": "ripple"},
 *   "cast_sound": "minecraft:entity.phantom.flap",
 *   "impact_sound": "minecraft:entity.player.attack.sweep",
 *   "stack_prefix": "Gusting",
 *   "stack_noun": "Buffeting"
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
 */
public record ElementSpec(String like, String name, int color, String damageType, String particle, Map<String, String> look,
                          String castSound, String impactSound, String stackPrefix, String stackNoun, List<String> unknown) {

    public static final ElementSpec NONE = new ElementSpec("", "", -1, "", "", Map.of(), "", "", "", "", List.of());

    /** The fields an element block may have. */
    public static final List<String> FIELDS = List.of("like", "name", "color", "damage_type", "particle", "look",
            "cast_sound", "impact_sound", "stack_prefix", "stack_noun");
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
        return new ElementSpec(str(m, "like"), str(m, "name"), color, str(m, "damage_type"), str(m, "particle"), look,
                str(m, "cast_sound"), str(m, "impact_sound"), str(m, "stack_prefix"), str(m, "stack_noun"), unknown);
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
