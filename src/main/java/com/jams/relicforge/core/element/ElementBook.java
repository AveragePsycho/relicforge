package com.jams.relicforge.core.element;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every element the live pool knows, built-in or from a datapack (rf206). The mod's thirteen elements
 * have their behaviour in code; an element a datapack adds names one of them as its {@code like} and
 * borrows everything it doesn't set from it ({@link ElementSpec}). Code that leans on an element (which
 * rites suit it, how its wings look, what its stars are called) asks {@link #base} first, so a pack
 * element is treated like its like there; code that shows an element (colour, name, damage, marks) asks
 * this book, so a pack element looks and reads as itself.
 *
 * <p>Installed with the pool (server and client alike) by {@code RelicContent.install}.
 */
public final class ElementBook {
    private ElementBook() {}

    /** The built-in elements, in the mod's order. */
    public static final List<String> BUILT_IN = List.of("water", "fire", "ice", "earth", "corrosive", "force", "psychic",
            "lightning", "blood", "void", "spatial", "necrotic", "verdant");

    /** What an element borrows from when its block doesn't say. */
    public static final String DEFAULT_LIKE = "force";

    /** The damage an element may deal: the mod's damage types (each has its own death message and armour). */
    public static final List<String> DAMAGE_TYPES = List.of("slashing", "scalding", "cold", "piercing", "corrosive", "psychic",
            "shock", "hemorrhage", "void", "kinetic", "spatial", "necrotic", "verdant",
            // rf255: the shipped data elements' own (any element may name them)
            "gale", "sonic", "rending", "radiant", "umbral",
            // rf282: the Boiler Rooms' steam (a payload's own: no element deals it, and nothing resists it as fire)
            "steam");

    /**
     * rf255: which element's resistance stat a damage type that no built-in element deals is resisted by (gale is force,
     * sonic psychic, rending earth, radiant fire, umbral void): the shipped data elements' likes.
     */
    private static final Map<String, String> RESISTED_AS = Map.of("gale", "force", "sonic", "psychic", "rending", "earth",
            "radiant", "fire", "umbral", "void");

    /** The built-in element whose resistance cuts {@code damageType}, or "" for none of the mod's. */
    public static String resistedAs(String damageType) {
        String own = RESISTED_AS.get(damageType);
        if (own != null) return own;
        for (Map.Entry<String, String> e : DAMAGE.entrySet()) if (e.getValue().equals(damageType)) return e.getKey();
        return "";
    }

    /**
     * rf255: what an element's {@code hit} may do to the creature struck: the composed primitives that work on a target and
     * last a moment (no damage, no drains or world changes; those are payloads).
     */
    public static final List<String> HIT_EFFECTS = List.of("mob_effect", "knockback", "pull", "launch", "ignite", "root", "fear",
            "confuse", "disarm", "stun", "vulnerable", "mark", "shred", "time_slow");

    /** rf255: how an element's hit can show (client.vfx.ElementHitFx draws each); "" is a burst of its own particles. */
    public static final List<String> HIT_CUES = List.of("gust", "peal", "shrapnel", "flare", "shroud");

    /** The mod's particles an element's look may name. */
    public static final List<String> PARTICLES = List.of("droplet", "flame", "ember", "frost", "shard", "rock", "bubble", "arc",
            "glyph", "rift", "splatter", "ripple", "crack", "puff", "leaf", "wisp", "spark", "twinkle");

    private static final Map<String, Integer> COLORS = Map.ofEntries(
            Map.entry("water", 0x3FA9F5), Map.entry("fire", 0xFF6A2B), Map.entry("ice", 0xBDEBFF), Map.entry("earth", 0xA07A4A),
            Map.entry("corrosive", 0x9BE33A), Map.entry("force", 0xE8E8E8), Map.entry("psychic", 0xC77DFF),
            Map.entry("lightning", 0xFFE44D), Map.entry("blood", 0xB3122E), Map.entry("void", 0x5B4A8A),
            Map.entry("spatial", 0x7FE0D0), Map.entry("necrotic", 0x9CAF88), Map.entry("verdant", 0x5DBB3F));
    /** The colour of an element nobody knows (a relic from a pack that's since been removed). */
    public static final int UNKNOWN_COLOR = 0xD8D0FF;

    private static final Map<String, String> DAMAGE = Map.ofEntries(
            Map.entry("water", "slashing"), Map.entry("fire", "scalding"), Map.entry("ice", "cold"), Map.entry("earth", "piercing"),
            Map.entry("corrosive", "corrosive"), Map.entry("force", "kinetic"), Map.entry("psychic", "psychic"),
            Map.entry("lightning", "shock"), Map.entry("blood", "hemorrhage"), Map.entry("void", "void"),
            Map.entry("spatial", "spatial"), Map.entry("necrotic", "necrotic"), Map.entry("verdant", "verdant"));

    private static final Map<String, String> PREFIX = Map.ofEntries(
            Map.entry("water", "Water"), Map.entry("fire", "Scorching"), Map.entry("ice", "Frostbite"), Map.entry("earth", "Faultline"),
            Map.entry("corrosive", "Caustic"), Map.entry("force", "Concussive"), Map.entry("psychic", "Psychic"),
            Map.entry("lightning", "Static"), Map.entry("blood", "Sanguine"), Map.entry("void", "Hollow"),
            Map.entry("spatial", "Folded"), Map.entry("necrotic", "Grave"), Map.entry("verdant", "Thorned"));

    private static final Map<String, String> NOUN = Map.ofEntries(
            Map.entry("water", "Erosion"), Map.entry("corrosive", "Erosion"), Map.entry("fire", "Burns"), Map.entry("ice", "Rime"),
            Map.entry("earth", "Fractures"), Map.entry("force", "Bruising"), Map.entry("psychic", "Migraine"),
            Map.entry("lightning", "Charge"), Map.entry("blood", "Bleed"), Map.entry("void", "Hollowing"),
            Map.entry("spatial", "Creases"), Map.entry("necrotic", "Rot"), Map.entry("verdant", "Overgrowth"));

    /** Element blocks by id; null until first asked, then the default pool's (as RelicContent starts). */
    private static volatile Map<String, ElementSpec> specs;

    /** The live synergy table (rf255: the guide's wheel draws a pack's elements and pairs too). */
    private static volatile com.jams.relicforge.core.axis.SynergyTable synergies;

    /** Takes the element blocks from {@code pool} and the pairs from {@code table}. */
    public static void install(AxisPool pool, com.jams.relicforge.core.axis.SynergyTable table) {
        install(pool);
        synergies = table;
    }

    /** The live synergy table (the mod's own until a pool is installed with one). */
    public static com.jams.relicforge.core.axis.SynergyTable synergies() {
        com.jams.relicforge.core.axis.SynergyTable t = synergies;
        return t != null ? t : com.jams.relicforge.core.axis.DefaultAxisPool.synergies();
    }

    /** Takes the element blocks from {@code pool} (every element entry, built-in or not). */
    public static void install(AxisPool pool) {
        Map<String, ElementSpec> out = new HashMap<>();
        java.util.Set<String> rolls = new java.util.TreeSet<>();
        for (AxisEntry e : pool.entries(AxisType.ELEMENT)) {
            out.put(e.id(), e.element());
            if (e.weight() > 0 && !builtIn(e.id())) rolls.add(e.id());
        }
        specs = Map.copyOf(out);
        rolling = List.copyOf(rolls);
    }

    /** The datapack elements that roll (weight above 0; wind ships at 0), by id. */
    private static volatile List<String> rolling = List.of();

    /** Back to the mod's own elements (tests). */
    public static void reset() {
        specs = null;
        synergies = null;
        rolling = List.of();
    }

    private static Map<String, ElementSpec> specs() {
        Map<String, ElementSpec> s = specs;
        if (s == null) {
            synchronized (ElementBook.class) {
                if (specs == null) install(com.jams.relicforge.core.axis.DefaultAxisPool.create());
                s = specs;
            }
        }
        return s;
    }

    /**
     * Every element that rolls: the built-in ones in the mod's order, then a datapack's that have a weight (by id), for
     * whatever picks an element at random (an artifact's "*" material, a forge essence) so pack elements roll there too.
     */
    public static List<String> all() {
        specs(); // the default pool's until one is installed (rf255: the guide asks before anything else has)
        List<String> out = new java.util.ArrayList<>(BUILT_IN);
        out.addAll(rolling);
        return out;
    }

    public static boolean builtIn(String element) {
        return BUILT_IN.contains(element);
    }

    /** Whether the live pool has this element (built-in elements always count). */
    public static boolean known(String element) {
        return builtIn(element) || specs().containsKey(element);
    }

    /** The element's block, or {@link ElementSpec#NONE}. */
    public static ElementSpec spec(String element) {
        return element == null ? ElementSpec.NONE : specs().getOrDefault(element, ElementSpec.NONE);
    }

    /**
     * The built-in element whose behaviour {@code element} uses: itself if it's built in, its {@code like}
     * if a datapack added it, and the element unchanged if nobody knows it (it then has no leanings).
     */
    public static String base(String element) {
        if (element == null || element.isEmpty() || builtIn(element)) return element == null ? "" : element;
        ElementSpec s = specs().get(element);
        if (s == null) return element;
        return builtIn(s.like()) ? s.like() : DEFAULT_LIKE;
    }

    /** {@code builtIn} and every datapack element like it (a fire_power stat feeds them all). */
    public static List<String> kin(String builtIn) {
        List<String> out = new java.util.ArrayList<>(List.of(builtIn));
        for (String id : new java.util.TreeSet<>(specs().keySet())) if (!builtIn(id) && base(id).equals(builtIn)) out.add(id);
        return out;
    }

    /** {@link #base} of each. */
    public static List<String> bases(List<String> elements) {
        return elements.stream().map(ElementBook::base).toList();
    }

    /** Whether {@code element} is {@code builtIn} or a pack element like it. */
    public static boolean is(String element, String builtIn) {
        return base(element).equals(builtIn);
    }

    /** Whether any of {@code elements} is {@code builtIn} or like it. */
    public static boolean any(List<String> elements, String builtIn) {
        for (String e : elements) if (is(e, builtIn)) return true;
        return false;
    }

    // --- what an element shows ----------------------------------------------------------------

    public static int color(String element) {
        ElementSpec s = spec(element);
        if (s.color() >= 0) return s.color();
        return COLORS.getOrDefault(base(element), UNKNOWN_COLOR);
    }

    /** The damage it deals, one of {@link #DAMAGE_TYPES}; "kinetic" for no element. */
    public static String damageType(String element) {
        ElementSpec s = spec(element);
        if (DAMAGE_TYPES.contains(s.damageType())) return s.damageType();
        return DAMAGE.getOrDefault(base(element), "kinetic");
    }

    /** Its name in a sentence ("Wind"), from its block or its id. */
    public static String name(String element) {
        ElementSpec s = spec(element);
        if (!s.name().isEmpty()) return s.name();
        if (element == null || element.isEmpty()) return "";
        String bare = element.substring(element.indexOf(':') + 1).replace('_', ' ');
        return Character.toUpperCase(bare.charAt(0)) + bare.substring(1);
    }

    /** The word before its marks' name ("Scorching Burns"). */
    public static String stackPrefix(String element) {
        ElementSpec s = spec(element);
        if (!s.stackPrefix().isEmpty()) return s.stackPrefix();
        String own = PREFIX.get(base(element));
        return own != null ? own : "Strange";
    }

    /** Its marks' name ("Burns"). */
    public static String stackNoun(String element) {
        ElementSpec s = spec(element);
        if (!s.stackNoun().isEmpty()) return s.stackNoun();
        return NOUN.getOrDefault(base(element), "Marks");
    }

    /**
     * rf255: what a hit by {@code element} does besides its damage: its own {@code hit} block. Built-in elements have none here
     * (verdant's vines are code, cast.Verdant), and a pack element without one borrows nothing: its like's hits are plain.
     */
    public static ElementSpec.Hit hit(String element) {
        return spec(element).hit();
    }

    /** rf255: whether {@code element} rides with a rider of its own (its {@code rider} block) rather than as its like. */
    public static boolean ownRider(String element) {
        return !spec(element).rider().isEmpty();
    }

    /** What a passive relic of {@code element} rides as: itself if it has a rider of its own, else its like. */
    public static String ridesAs(String element) {
        return ownRider(element) ? element : base(element);
    }

    /**
     * rf255: the lang key that names it on the guide's pages, or a literal ("=" + its name) for a pack element the mod has no
     * key for. The mod's own elements, built-in and shipped as data (bare ids), have keys.
     */
    public static String guideKey(String element) {
        if (element == null || element.isEmpty()) return "=";
        return element.indexOf(':') < 0 ? "guide.relicforge.element." + element : "=" + name(element);
    }

    // --- validation ---------------------------------------------------------------------------

    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+|[a-z0-9_./-]+");

    /** Why an element block can't be used, or null if it's fine. */
    public static String problem(String id, ElementSpec s) {
        if (s.isEmpty()) return null;
        if (!s.unknown().isEmpty()) return "unknown \"element\" field(s) " + s.unknown() + " (fields: " + ElementSpec.FIELDS + ")";
        if (!s.like().isEmpty() && !builtIn(s.like())) {
            return "an element is \"like\" one of the mod's own elements " + BUILT_IN + ", not \"" + s.like() + "\"";
        }
        if (builtIn(id) && !s.like().isEmpty() && !s.like().equals(id)) return "a built-in element can't be like another";
        if (!s.damageType().isEmpty() && !DAMAGE_TYPES.contains(s.damageType())) {
            return "unknown damage_type \"" + s.damageType() + "\" (one of " + DAMAGE_TYPES + ")";
        }
        for (Map.Entry<String, String> e : s.look().entrySet()) {
            if (!PARTICLES.contains(e.getValue())) {
                return "unknown " + e.getKey() + " particle \"" + e.getValue() + "\" (one of " + PARTICLES + ")";
            }
        }
        for (String[] f : new String[][]{{"particle", s.particle()}, {"cast_sound", s.castSound()}, {"impact_sound", s.impactSound()}}) {
            if (!f[1].isEmpty() && !ID.matcher(f[1]).matches()) {
                return "bad " + f[0] + " id \"" + f[1] + "\" (ids are lower case, like minecraft:cloud)";
            }
        }
        if (s.name().length() > 32 || s.stackPrefix().length() > 32 || s.stackNoun().length() > 32) {
            return "an element's name, stack_prefix and stack_noun are a word or two";
        }
        // rf255: its own hit and rider.
        ElementSpec.Hit hit = s.hit();
        if (!hit.cue().isEmpty() && !HIT_CUES.contains(hit.cue())) return "unknown hit cue \"" + hit.cue() + "\" (one of " + HIT_CUES + ")";
        if (hit.every() < 0 || hit.every() > 60) return "a hit's \"every\" is the seconds a creature is spared after it, 0 to 60";
        if (hit.isEmpty() && (!hit.cue().isEmpty() || hit.every() > 0)) return "a hit block needs \"effects\"";
        for (com.jams.relicforge.core.compose.EffectSpec fx : hit.effects()) {
            if (!HIT_EFFECTS.contains(fx.type())) {
                return "an element's hit does " + HIT_EFFECTS + " to what it strikes; \"" + fx.type() + "\" belongs in a payload";
            }
            if (!fx.target().equals("target")) return "an element's hit lands on what it strikes (\"target\"), not \"" + fx.target() + "\"";
        }
        for (com.jams.relicforge.core.compose.EffectSpec fx : s.rider()) {
            if (!com.jams.relicforge.core.role.DataBoons.HELD.contains(fx.type())) {
                return "an element's rider keeps up " + com.jams.relicforge.core.role.DataBoons.HELD + " effects, not \"" + fx.type() + "\"";
            }
            if (!fx.target().equals("self")) return "an element's rider is on its wearer (\"target\": \"self\")";
        }
        return null;
    }
}
