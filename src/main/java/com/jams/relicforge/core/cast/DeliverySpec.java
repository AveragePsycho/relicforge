package com.jams.relicforge.core.cast;

import com.jams.relicforge.core.compose.Scaling;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A delivery's settings (rf240): the optional {@code "settings"} block of a delivery's JSON, so a new way of reaching
 * the world is data rather than Java. Everything is optional; what's left out comes from the delivery's tags as
 * before. Example, a wide short-range fan:
 * <pre>
 * "settings": {
 *   "shape": "cone",
 *   "angle": 120,
 *   "range": 9,
 *   "cooldown": 3
 * }
 * </pre>
 * Numbers may grow with rarity like any effect's ({@code {"base": 9, "per_tier": 1}}, core.compose.Scaling; not with
 * level, as a relic's reach is the same in every hand). A shot isn't a shape here: it's the {@code missile} tag and a
 * {@code projectile} block (rf201).
 *
 * @param shape    how it reaches the world, one of {@link #SHAPES} ("" for its tags' shape)
 * @param numbers  range, radius (blocks), cooldown (seconds), cost (times the usual), targets (more creatures), angle
 *                 (degrees of a cone or arc), hop (blocks a chain jumps), through (rf279: solid blocks a blink may pass
 *                 through to the open space beyond a wall, at most {@link #MAX_THROUGH}), belt (rf282: seconds an area's
 *                 conveyor runs, at most {@link #MAX_BELT}); plain or growing
 * @param look     how it is drawn: an area or a ring around you as "ring", "rain", "eruption" or "cataclysm" (rf256: the
 *                 ground splitting far and wide), an arc as "swing" (rf256: a heavy weapon's swing); rf257 "breath" (cone),
 *                 "nova" and "thorns" (around you), "meteor" (an area, landing a moment later), "rail" (ray), "searing"
 *                 (beam), "rift" (blink); rf282 "rope" (chain: a lane rope that hauls them in); "" for the usual (see
 *                 {@link #LOOK_SHAPES})
 * @param unknown  fields this block has that aren't settings (a typo), for the load log
 */
public record DeliverySpec(String shape, Map<String, Object> numbers, String look, List<String> unknown) {

    public static final DeliverySpec NONE = new DeliverySpec("", Map.of(), "", List.of());

    /**
     * The shapes a delivery can be set to: a line that strikes ("ray"), a held "beam", a "chain" that jumps, a "cone",
     * an "area" where the aim lands, all "around" you, an "arc" swept in front, charged hands ("touch"), a "dash", a
     * "blink", on you alone ("self"), a "trap", a "wall", a "sentinel".
     */
    public static final List<String> SHAPES = List.of("ray", "beam", "chain", "cone", "area", "around", "arc", "touch", "dash", "blink",
            "self", "trap", "wall", "sentinel");
    public static final List<String> NUMBERS = List.of("range", "radius", "cooldown", "cost", "targets", "angle", "hop", "through", "belt");
    public static final List<String> FIELDS = List.of("shape", "range", "radius", "cooldown", "cost", "targets", "angle", "hop", "through", "belt",
            "look");
    public static final List<String> LOOKS = List.of("ring", "rain", "eruption", "breath", "nova", "rail", "searing", "rift",
            "thorns", "meteor", "cataclysm", "swing", "rope", "ram",
            "door",   // rf289
            // rf289: the Mall's
            "mannequin",
            // Abyss step 6: the Leviathan's
            "maw",
            // P7b (audit 2026-10-25): the Backrooms floor stock's own, and the Lobby Head's Noclip
            "hall", "sodium", "steam", "wave", "tannoy", "peephole", "pages", "seam",
            // Withheld Index S1, Rigging: a line from above, a sandbag falling
            "flyline", "sandbag",
            // Withheld Index S4, Cat's Cradle: a guy line's post
            "guy_post",
            // The Bloom's (core.axis.BloomEntries): Cap Breath, Smokestack, Pod Volley, the Bulwark's Charge
            "spores", "smokestack", "pods", "shell");
    /**
     * rf257: the shapes each look can draw. ring, rain, eruption and cataclysm fit an area or all around you; swing an
     * arc; breath is a cone from the mouth; nova a bright shell bursting out round you; thorns a ring of spikes; meteor a
     * stone from the sky that lands a moment later; rail a straight hard line; searing a white-hot beam; rift a tear
     * along a blink; rf282 rope a floating lane rope strung along a chain, hauling what it strings in together.
     */
    public static final Map<String, List<String>> LOOK_SHAPES = Map.ofEntries(
            Map.entry("ring", List.of("area", "around")), Map.entry("rain", List.of("area", "around")),
            Map.entry("eruption", List.of("area", "around")), Map.entry("cataclysm", List.of("area", "around")),
            Map.entry("swing", List.of("arc")), Map.entry("breath", List.of("cone")), Map.entry("nova", List.of("around", "area")),
            Map.entry("thorns", List.of("around", "area")), Map.entry("meteor", List.of("area")), Map.entry("rail", List.of("ray")),
            Map.entry("searing", List.of("beam")), Map.entry("rift", List.of("blink")), Map.entry("rope", List.of("chain")),
            // rf282: a ghost car round a dash (the Parkade's Ram Raid).
            Map.entry("ram", List.of("dash")),
            // rf289: out by one door, in by another (the Hotel's Room Service).
            Map.entry("door", List.of("blink")),
            // rf289: a shop mannequin standing as a sentinel (the Mall's Window Display).
            Map.entry("mannequin", List.of("sentinel")),
            // Abyss step 6: a ghost of the Leviathan's jaws round a dash, closing on what it catches (Swallow).
            Map.entry("maw", List.of("dash")),
            // P7b: the floor stock. hall: a fluorescent corridor of a line that hits harder the further it reaches (Endless
            // Hall); sodium: an orange streetlight beam from a lamp over the head (Sodium Lamp); steam: a scalding cone
            // that leaves a cloud (Steam Line); wave: a swell racing out that throws what it passes (Wave Machine); tannoy:
            // a chime, then the announcement's rings a moment later (PA System); peephole: a door viewer's beam that looks
            // through doors and glass, a fish-eye at its end (Peephole); pages: torn pages fluttering down a while, cutting
            // twice (Torn Pages); seam: the wall peeling yellow where a blink passes through it (Noclip).
            Map.entry("hall", List.of("ray")), Map.entry("sodium", List.of("beam")), Map.entry("steam", List.of("cone")),
            Map.entry("wave", List.of("around", "area")), Map.entry("tannoy", List.of("around", "area")),
            Map.entry("peephole", List.of("beam")), Map.entry("pages", List.of("area", "around")), Map.entry("seam", List.of("blink")),
            // Withheld Index S1: flyline, a dark line dropping from the roof or the loft onto the aim and snatching what's
            // there up; sandbag, a weight let go from up there, landing a moment later and harder the further it fell.
            Map.entry("flyline", List.of("area")), Map.entry("sandbag", List.of("area")),
            // Withheld Index S4: a post planted where you aim; two make a line that lands on what crosses it.
            Map.entry("guy_post", List.of("area")),
            // The Bloom: spores, a cone of gill spores that hangs as a cloud; smokestack, a plume going up off you that
            // drifts downwind as haze; pods, seed pods lobbed high that burst where they come down; shell, a charge
            // behind a bracket shell that bursts weak blocks in a Bloom city.
            Map.entry("spores", List.of("cone")), Map.entry("smokestack", List.of("around")), Map.entry("pods", List.of("area")),
            Map.entry("shell", List.of("dash")));
    /** The cone and arc a delivery has without an angle (the built-in cone's, the sweeping arc's). */
    public static final double CONE_ANGLE = 2 * Math.toDegrees(Math.acos(0.75)), ARC_ANGLE = 140;
    /** The shortest cooldown a delivery can set (rf246): 0 would let a relic go off every tick. */
    public static final double MIN_COOLDOWN = 0.25;
    public static final double MAX_RANGE = 64, MAX_RADIUS = 16, MAX_COOLDOWN = 120, MAX_TARGETS = 8, MAX_HOP = 12, MAX_THROUGH = 8;
    /**
     * rf282: an area with a "belt" lays a running conveyor from your feet towards where you aim (as far as it reaches, at
     * most {@link #BELT_LENGTH} blocks, straight along the nearest of the four ways), carrying what stands on it to the
     * far end, where the payload stamps down when the belt stops after "belt" seconds.
     */
    public static final double MAX_BELT = 15;
    public static final int BELT_LENGTH = 15;

    public DeliverySpec {
        shape = shape == null ? "" : shape;
        look = look == null ? "" : look;
        numbers = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(numbers == null ? Map.of() : numbers));
        unknown = List.copyOf(unknown == null ? List.of() : unknown);
    }

    /** Settings of {@code shape} drawn as {@code look} with these numbers, as name-value pairs (a plain number or a growing one). */
    public static DeliverySpec of(String shape, String look, Object... numbers) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < numbers.length; i += 2) m.put((String) numbers[i], numbers[i + 1]);
        return new DeliverySpec(shape, m, look, List.of());
    }

    public boolean isEmpty() {
        return equals(NONE);
    }

    public boolean has(String number) {
        return numbers.containsKey(number);
    }

    /** A number at {@code tier} (Common 0), or {@code fallback} when it isn't set. */
    public double num(String number, int tier, double fallback) {
        Object v = numbers.get(number);
        if (v instanceof Number n) return n.doubleValue();
        if (Scaling.scaled(v)) return Scaling.value((Map<?, ?>) v, new Scaling.Scale(tier, 1));
        return fallback;
    }

    // --- JSON -------------------------------------------------------------------------------

    public static DeliverySpec read(Object v) {
        if (!(v instanceof Map<?, ?> m)) return NONE;
        List<String> unknown = new ArrayList<>();
        Map<String, Object> numbers = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            String k = String.valueOf(e.getKey());
            if (!FIELDS.contains(k)) unknown.add(k);
            else if (NUMBERS.contains(k)) numbers.put(k, e.getValue());
        }
        return new DeliverySpec(m.get("shape") instanceof String s ? s.toLowerCase(Locale.ROOT) : "", numbers,
                m.get("look") instanceof String l ? l.toLowerCase(Locale.ROOT) : "", unknown);
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        if (!shape.isEmpty()) j.put("shape", shape);
        for (String k : NUMBERS) if (numbers.containsKey(k)) j.put(k, numbers.get(k));
        if (!look.isEmpty()) j.put("look", look);
        return j;
    }

    /** Why a settings block can't be used, or null. */
    public static String problem(DeliverySpec s) {
        if (s.isEmpty()) return null;
        if (!s.unknown().isEmpty()) return "unknown \"settings\" field(s) " + s.unknown() + " (fields: " + FIELDS + ")";
        if (!s.shape().isEmpty() && !SHAPES.contains(s.shape())) {
            return "unknown delivery shape \"" + s.shape() + "\" (one of " + SHAPES + "; a shot is the missile tag and a projectile block)";
        }
        if (!s.look().isEmpty() && !LOOKS.contains(s.look())) return "a delivery's \"look\" is " + LOOKS;
        if (!s.look().isEmpty() && !s.shape().isEmpty() && !LOOK_SHAPES.get(s.look()).contains(s.shape())) {
            return "a \"" + s.look() + "\" look is drawn for a " + String.join(" or ", LOOK_SHAPES.get(s.look())) + " shape, not \"" + s.shape() + "\"";
        }
        for (Map.Entry<String, Object> e : s.numbers().entrySet()) {
            Object v = e.getValue();
            if (Scaling.scaled(v)) {
                Map<?, ?> m = (Map<?, ?>) v;
                for (Object f : m.keySet()) {
                    if (!Scaling.FIELDS.contains(String.valueOf(f))) return "unknown field \"" + f + "\" in \"" + e.getKey() + "\"";
                    if (!(m.get(f) instanceof Number)) return "\"" + e.getKey() + "." + f + "\" needs a number";
                }
                if (m.containsKey("per_level")) return "a delivery's \"" + e.getKey() + "\" grows with rarity (per_tier), not level";
            } else if (!(v instanceof Number)) {
                return "\"" + e.getKey() + "\" is a number or {\"base\": n, \"per_tier\": n}";
            }
            for (int tier = 0; tier <= Scaling.MAX_TIER; tier++) {
                String p = range(e.getKey(), s.num(e.getKey(), tier, 0));
                if (p != null) return Scaling.scaled(v) ? p + " (at tier " + tier + ")" : p;
            }
        }
        return null;
    }

    /**
     * Why a delivery entry's settings don't fit the entry itself, or null (rf246): a martial art strikes as its art
     * says, so settings on one would be explained but never used; a held beam is the {@code channel} tag (without
     * it, a "beam" would read as hits a second it never deals).
     */
    public static String problem(com.jams.relicforge.core.axis.AxisEntry e) {
        DeliverySpec s = e.settings();
        if (s.isEmpty()) return null;
        if (com.jams.relicforge.core.martial.MartialArt.is(e.id())) {
            return "a martial art strikes as its art says; it takes no \"settings\"";
        }
        // rf279: only a blink steps through walls.
        boolean blink = s.shape().equals("blink") || s.shape().isEmpty() && e.provides().contains("blink");
        if (s.has("through") && !blink) return "\"through\" is how far a blink steps through solid walls: it needs a blink (\"shape\": \"blink\")";
        // rf282: only an area lays a belt.
        if (s.has("belt") && !s.shape().equals("area")) return "\"belt\" is how long an area's conveyor runs: it needs \"shape\": \"area\"";
        if (s.has("belt") && !s.look().isEmpty()) return "a belt's area stamps down as a press does: it takes no \"look\"";
        if (s.shape().equals("beam") && !e.provides().contains("channel")) {
            return "a beam is held down: it needs \"provides\": [\"channel\"] (or use \"shape\": \"ray\" for one strike)";
        }
        return null;
    }

    private static String range(String k, double v) {
        return switch (k) {
            case "range" -> v < 1 || v > MAX_RANGE ? "a delivery's range is 1 to " + (int) MAX_RANGE + " blocks" : null;
            case "radius" -> v < 0.5 || v > MAX_RADIUS ? "a delivery's radius is 0.5 to " + (int) MAX_RADIUS + " blocks" : null;
            case "cooldown" -> v < MIN_COOLDOWN || v > MAX_COOLDOWN ? "a delivery's cooldown is " + MIN_COOLDOWN + " to " + (int) MAX_COOLDOWN + " seconds" : null;
            case "cost" -> v < 0 || v > 5 ? "a delivery's cost is 0 to 5 times the usual" : null;
            case "targets" -> v < 0 || v > MAX_TARGETS ? "a delivery's targets is 0 to " + (int) MAX_TARGETS + " more" : null;
            case "angle" -> v < 10 || v > 360 ? "a delivery's angle is 10 to 360 degrees" : null;
            case "hop" -> v < 1 || v > MAX_HOP ? "a chain's hop is 1 to " + (int) MAX_HOP + " blocks" : null;
            case "through" -> v < 1 || v > MAX_THROUGH ? "a blink passes through 1 to " + (int) MAX_THROUGH + " blocks of wall" : null;
            case "belt" -> v < 1 || v > MAX_BELT ? "a belt runs 1 to " + (int) MAX_BELT + " seconds" : null;
            default -> null;
        };
    }
}
