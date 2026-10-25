package com.jams.relicforge.core.cast;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * How a relic's shot flies (rf201): everything entity.RelicProjectile does in the air, as numbers a datapack
 * can write. Before rf201 a shot was one of four fixed kinds (bolt, flask, spear, grenade); now those are
 * presets and any delivery, form, motif or modifier can carry a {@link Tweak} under {@code "projectile"}.
 *
 * <p>A delivery or form sets values outright: {@code "projectile": {"look": "lance", "speed": 2.8, "pierce": 3}}.
 * A motif or modifier adjusts what's there: {@code "projectile": {"add": {"pierce": 1}, "times": {"speed": 1.2}}},
 * and {@code "per_tier"} adds that much per rank above Common. They apply in that order: delivery, form, motifs,
 * modifiers. Fields (all optional):
 * <ul>
 *   <li>{@code look}: how it's drawn: bolt, flask, spear, grenade, lance, orb, disc, pellet or charge (and the {@link Look}s since)</li>
 *   <li>{@code speed} blocks a tick at the base range of 24 (extended range throws it faster); {@code gravity}
 *       blocks a tick per tick; {@code drag} speed kept each tick</li>
 *   <li>{@code life} seconds before it fizzles; {@code size} extra reach of its hitbox in blocks</li>
 *   <li>{@code count} shots per cast, {@code spread} degrees between neighbouring shots, {@code scatter} random
 *       degrees off true per shot, {@code share} the hit each shot lands (1 is the relic's full hit)</li>
 *   <li>{@code pierce} creatures it passes through before it stops; each one costs {@code falloff} of its force</li>
 *   <li>{@code bounces} surfaces (and, once it can't pierce, creatures) it glances off, keeping {@code bounciness}
 *       of its speed; off a creature it glances toward the next creature nearby</li>
 *   <li>{@code returns}: flies out to its range, then back to the caster's hand, striking each creature once a way</li>
 *   <li>{@code fuse} seconds it clings to what it hit before it bursts (0: it bursts at once)</li>
 *   <li>{@code splash} radius of the burst where it lands (0: only the creature it touched)</li>
 *   <li>{@code fragments} shards it bursts into, each landing {@code fragment_share} of a hit</li>
 *   <li>{@code homing} how hard it turns toward the nearest creature ahead each tick (0 to 1)</li>
 *   <li>{@code drop} (rf257) blocks above the aim point the shots fall from, like arrows loosed high (0: from the
 *       hand); they land scattered over a patch that widens with their count</li>
 *   <li>{@code trip} (rf257) a clinging shot bursts early when a creature comes this close (0: only its fuse); one
 *       that strikes a creature head on goes off at once</li>
 *   <li>{@code carom} (rf257) force it gains each time it glances off a surface or creature (0.25: a quarter more)</li>
 * </ul>
 * Pure Java and unit tested; the runtime is entity.RelicProjectile.
 */
public record ProjectileSpec(
        Look look,
        double speed,
        double gravity,
        double drag,
        int lifeTicks,
        double size,
        int count,
        double spread,
        double scatter,
        double share,
        int pierce,
        double falloff,
        int bounces,
        double bounciness,
        boolean returns,
        int fuseTicks,
        double splash,
        int fragments,
        double fragmentShare,
        double homing,
        double drop,
        double trip,
        double carom
) {
    /** How a shot is drawn. The first four are the shots from before rf201. */
    public enum Look {
        BOLT, FLASK, SPEAR, GRENADE,
        /** A long white-hot needle. */
        LANCE,
        /** A heavy, slow ball of the element. */
        ORB,
        /** A flat spinning ring. */
        DISC,
        /** A small hard pellet (scattershot, fragments). */
        PELLET,
        /** A charge that clings and pulses faster as its fuse runs down. */
        CHARGE,
        /** rf257: a small faceted arcane dart that weaves as it seeks (magic missile). */
        DART,
        /** rf257: a shaft of light with a fletched tail, falling point first (arrow storm). */
        ARROW,
        /** rf257: a vast slow sphere that drinks the light round it (death orb). */
        GLOBE,
        /** rf257: a flat spiked mine with a blinking eye that waits where it sticks (limpet mine). */
        MINE,
        /** rf291: an index card, thin and pale, spinning flat as it flies (the Library's Card Fan). */
        CARD,
        /** rf291: a big red rubber ball, spinning, that thunks off what it meets (the School's dodgeball). */
        BALL,
        /** P7b: a folded paper dart that glides, banking gently as it turns after what it seeks (the School's Paper Planes). */
        PLANE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Look byId(String id, Look fallback) {
            for (Look l : values()) if (l.id().equals(id)) return l;
            return fallback;
        }
    }

    public static final int TICKS_PER_SECOND = 20;
    /** Vanilla's own per-tick drag on a thrown thing. */
    public static final double DRAG = 0.99;
    /** The pre-rf201 fan: neighbouring shots 7 degrees apart. */
    public static final double FAN_DEGREES = 7;
    /** How far a glancing shot looks for the next creature. */
    public static final double GLANCE_RANGE = 8;
    /** Speed of a shot coming home, as a share of its outward speed. */
    public static final double RETURN_SPEED = 1.15;

    /** Every field's limits, so a datapack can't make a shot that freezes the server or never lands. */
    static final Map<String, double[]> LIMITS = new LinkedHashMap<>();
    static {
        LIMITS.put("speed", new double[] {0.1, 4});
        LIMITS.put("gravity", new double[] {0, 0.2});
        LIMITS.put("drag", new double[] {0.8, 1});
        LIMITS.put("life", new double[] {0.25, 20});
        LIMITS.put("size", new double[] {0, 1.5});
        LIMITS.put("count", new double[] {1, 12});
        LIMITS.put("spread", new double[] {0, 45});
        LIMITS.put("scatter", new double[] {0, 30});
        LIMITS.put("share", new double[] {0.05, 2});
        LIMITS.put("pierce", new double[] {0, 16});
        LIMITS.put("falloff", new double[] {0.1, 1});
        LIMITS.put("bounces", new double[] {0, 12});
        LIMITS.put("bounciness", new double[] {0.2, 1});
        LIMITS.put("fuse", new double[] {0, 10});
        LIMITS.put("splash", new double[] {0, 8});
        LIMITS.put("fragments", new double[] {0, 12});
        LIMITS.put("fragment_share", new double[] {0.05, 1});
        LIMITS.put("homing", new double[] {0, 1});
        LIMITS.put("drop", new double[] {0, 24});
        LIMITS.put("trip", new double[] {0, 4});
        LIMITS.put("carom", new double[] {0, 1});
    }

    /** A plain relic bolt: what every shot was before it had a spec. */
    public static final ProjectileSpec BOLT = new ProjectileSpec(Look.BOLT, 1.6, 0, DRAG, 100, 0, 1, FAN_DEGREES, 0, 1,
            0, 0.8, 0, 0.6, false, 0, 0, 0, 0.3, 0, 0, 0, 0);

    /** Field names a tweak may use (the numeric ones, plus look and returns). */
    public static List<String> fields() {
        List<String> out = new ArrayList<>(LIMITS.keySet());
        out.add(0, "look");
        out.add("returns");
        return out;
    }

    public ProjectileSpec {
        if (look == null) look = Look.BOLT;
        speed = clamp("speed", speed);
        gravity = clamp("gravity", gravity);
        drag = clamp("drag", drag);
        lifeTicks = (int) Math.round(clamp("life", lifeTicks / (double) TICKS_PER_SECOND) * TICKS_PER_SECOND);
        size = clamp("size", size);
        count = (int) clamp("count", count);
        spread = clamp("spread", spread);
        scatter = clamp("scatter", scatter);
        share = clamp("share", share);
        pierce = (int) clamp("pierce", pierce);
        falloff = clamp("falloff", falloff);
        bounces = (int) clamp("bounces", bounces);
        bounciness = clamp("bounciness", bounciness);
        fuseTicks = (int) Math.round(clamp("fuse", fuseTicks / (double) TICKS_PER_SECOND) * TICKS_PER_SECOND);
        splash = clamp("splash", splash);
        fragments = (int) clamp("fragments", fragments);
        fragmentShare = clamp("fragment_share", fragmentShare);
        homing = clamp("homing", homing);
        drop = clamp("drop", drop);
        trip = clamp("trip", trip);
        carom = clamp("carom", carom);
    }

    private static double clamp(String field, double v) {
        double[] l = LIMITS.get(field);
        if (Double.isNaN(v)) return l[0];
        return Math.max(l[0], Math.min(l[1], v));
    }

    // --- reading values by name (tweaks and the explainer use these) --------------------------------

    /** The value of a numeric field, in the units a datapack writes (seconds for life and fuse). */
    public double get(String field) {
        return switch (field) {
            case "speed" -> speed;
            case "gravity" -> gravity;
            case "drag" -> drag;
            case "life" -> lifeTicks / (double) TICKS_PER_SECOND;
            case "size" -> size;
            case "count" -> count;
            case "spread" -> spread;
            case "scatter" -> scatter;
            case "share" -> share;
            case "pierce" -> pierce;
            case "falloff" -> falloff;
            case "bounces" -> bounces;
            case "bounciness" -> bounciness;
            case "fuse" -> fuseTicks / (double) TICKS_PER_SECOND;
            case "splash" -> splash;
            case "fragments" -> fragments;
            case "fragment_share" -> fragmentShare;
            case "homing" -> homing;
            case "drop" -> drop;
            case "trip" -> trip;
            case "carom" -> carom;
            case "returns" -> returns ? 1 : 0;
            default -> throw new IllegalArgumentException("no projectile field " + field);
        };
    }

    /** A copy with one field changed (numbers clamp to the field's limits). */
    public ProjectileSpec with(String field, Object value) {
        if (field.equals("look")) return withLook(Look.byId(String.valueOf(value), look));
        if (field.equals("returns")) {
            boolean r = value instanceof Boolean b ? b : value instanceof Number n && n.doubleValue() > 0;
            return new ProjectileSpec(look, speed, gravity, drag, lifeTicks, size, count, spread, scatter, share, pierce, falloff,
                    bounces, bounciness, r, fuseTicks, splash, fragments, fragmentShare, homing, drop, trip, carom);
        }
        if (!(value instanceof Number n)) return this;
        double v = n.doubleValue();
        Map<String, Double> m = new LinkedHashMap<>();
        for (String f : LIMITS.keySet()) m.put(f, get(f));
        if (!m.containsKey(field)) return this;
        m.put(field, v);
        return new ProjectileSpec(look, m.get("speed"), m.get("gravity"), m.get("drag"), ticks(m.get("life")), m.get("size"),
                (int) Math.round(m.get("count")), m.get("spread"), m.get("scatter"), m.get("share"),
                (int) Math.round(m.get("pierce")), m.get("falloff"), (int) Math.round(m.get("bounces")), m.get("bounciness"),
                returns, ticks(m.get("fuse")), m.get("splash"), (int) Math.round(m.get("fragments")), m.get("fragment_share"),
                m.get("homing"), m.get("drop"), m.get("trip"), m.get("carom"));
    }

    /** Every field by name, in a datapack's units: what {@link #fromValues} reads back (saves and network sync). */
    public Map<String, Object> values() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("look", look.id());
        for (String f : LIMITS.keySet()) m.put(f, get(f));
        m.put("returns", returns);
        return m;
    }

    /** A spec from {@link #values}; anything missing keeps a plain bolt's value. */
    public static ProjectileSpec fromValues(Map<String, Object> values) {
        return new Tweak(values, Map.of(), Map.of(), Map.of()).apply(BOLT, 0);
    }

    public ProjectileSpec withLook(Look newLook) {
        return new ProjectileSpec(newLook, speed, gravity, drag, lifeTicks, size, count, spread, scatter, share, pierce, falloff,
                bounces, bounciness, returns, fuseTicks, splash, fragments, fragmentShare, homing, drop, trip, carom);
    }

    private static int ticks(double seconds) {
        return (int) Math.round(seconds * TICKS_PER_SECOND);
    }

    // --- what it does ------------------------------------------------------------------------------

    /** Clings to what it hits and bursts later. */
    public boolean clings() {
        return fuseTicks > 0;
    }

    /** Force left after passing through {@code passed} creatures. */
    public double forceAfter(int passed) {
        return Math.pow(falloff, Math.max(0, passed));
    }

    /** rf257: falls on the aim point from above rather than flying from the hand. */
    public boolean drops() {
        return drop > 0;
    }

    /** rf257: a clinging shot that also bursts when a creature comes near (a mine). */
    public boolean trips() {
        return trip > 0 && clings();
    }

    /** rf257: a mine can't be set off until it has sat this long, so one dropped at your feet doesn't go off on you. */
    public static final int ARMING_TICKS = 10;

    /** rf257: force after glancing off {@code glanced} things, for a shot that gains with each glance. */
    public double caromAfter(int glanced) {
        return 1 + carom * Math.max(0, glanced);
    }

    /** rf257: how far from the aim point a falling volley of {@code shots} spreads, in blocks. */
    public static double dropPatch(int shots) {
        return 0.6 + 0.45 * Math.sqrt(Math.max(1, shots));
    }

    /**
     * rf257: where shot {@code i} of {@code n} falling shots comes down, as {x, z} blocks from the aim point: a sunflower
     * spiral over {@link #dropPatch}, so the patch is evenly covered and the same every cast.
     */
    public static double[] dropOffset(int i, int n) {
        double r = dropPatch(n) * Math.sqrt((i + 0.5) / Math.max(1, n));
        double a = i * Math.PI * (3 - Math.sqrt(5));
        return new double[] {Math.cos(a) * r, Math.sin(a) * r};
    }

    /**
     * The shard a shot bursts into: a small pellet flung out of the burst that lands {@link #fragmentShare} of a
     * hit and does nothing more (no splash, fragments, pierce, bounce or fuse of its own).
     */
    public ProjectileSpec fragment() {
        return new ProjectileSpec(Look.PELLET, 0.55, 0.05, 0.96, 18, 0.1, 1, 0, 0, fragmentShare, 0, falloff, 0, bounciness,
                false, 0, 0, 0, fragmentShare, 0, 0, 0, 0);
    }

    /**
     * Horizontal angles in degrees for {@code shots} shots (its own count plus any extra targets), centred on the
     * aim and {@link #spread} apart, as the pre-rf201 fan was.
     */
    public double[] fan(int shots) {
        double[] out = new double[Math.max(1, shots)];
        for (int i = 0; i < out.length; i++) out[i] = (i - (out.length - 1) / 2.0) * spread;
        return out;
    }

    /**
     * Where a fragment flies: {@code i} of {@code n} spread evenly round the surface's normal ({@code nx, ny, nz}, unit
     * length) and tipped {@code tilt} away from it (0 straight out along the normal, 1 flat along the surface). Unit
     * vector; deterministic so the burst always reads as a ring of shards.
     */
    public static double[] fragmentDirection(int i, int n, double nx, double ny, double nz, double tilt) {
        // Any vector not parallel to the normal gives the plane of the ring.
        double ax = Math.abs(ny) < 0.9 ? 0 : 1, ay = Math.abs(ny) < 0.9 ? 1 : 0, az = 0;
        double ux = ay * nz - az * ny, uy = az * nx - ax * nz, uz = ax * ny - ay * nx;
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        double vx = ny * uz - nz * uy, vy = nz * ux - nx * uz, vz = nx * uy - ny * ux;
        double a = 2 * Math.PI * i / Math.max(1, n);
        double t = Math.max(0, Math.min(1, tilt)) * Math.PI / 2;
        double s = Math.sin(t), c = Math.cos(t);
        double x = nx * c + (ux * Math.cos(a) + vx * Math.sin(a)) * s;
        double y = ny * c + (uy * Math.cos(a) + vy * Math.sin(a)) * s;
        double z = nz * c + (uz * Math.cos(a) + vz * Math.sin(a)) * s;
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[] {x / l, y / l, z / l};
    }

    /**
     * A shot glancing off a surface with unit normal ({@code nx, ny, nz}): the motion mirrored in the surface and
     * slowed to {@link #bounciness}. Returned as {x, y, z}.
     */
    public double[] reflect(double mx, double my, double mz, double nx, double ny, double nz) {
        double d = mx * nx + my * ny + mz * nz;
        return new double[] {(mx - 2 * d * nx) * bounciness, (my - 2 * d * ny) * bounciness, (mz - 2 * d * nz) * bounciness};
    }

    // --- tweaks ------------------------------------------------------------------------------------

    /**
     * What one axis entry does to a shot: values it sets, adds, multiplies, and adds per rank above Common. Read from
     * and written to the entry's {@code "projectile"} JSON object.
     */
    public record Tweak(Map<String, Object> set, Map<String, Double> add, Map<String, Double> times, Map<String, Double> perTier,
                        List<String> malformed) {
        public static final Tweak NONE = new Tweak(Map.of(), Map.of(), Map.of(), Map.of());

        public Tweak {
            set = Collections.unmodifiableMap(new LinkedHashMap<>(set == null ? Map.of() : set));
            add = Collections.unmodifiableMap(new LinkedHashMap<>(add == null ? Map.of() : add));
            times = Collections.unmodifiableMap(new LinkedHashMap<>(times == null ? Map.of() : times));
            perTier = Collections.unmodifiableMap(new LinkedHashMap<>(perTier == null ? Map.of() : perTier));
            malformed = List.copyOf(malformed == null ? List.of() : malformed);
        }

        /** A tweak read cleanly (everything but {@link #read}). */
        public Tweak(Map<String, Object> set, Map<String, Double> add, Map<String, Double> times, Map<String, Double> perTier) {
            this(set, add, times, perTier, List.of());
        }

        /** Values a delivery or form sets outright, as key-value pairs. */
        public static Tweak sets(Object... keyValues) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < keyValues.length; i += 2) m.put((String) keyValues[i], keyValues[i + 1]);
            return new Tweak(m, Map.of(), Map.of(), Map.of());
        }

        /** Amounts a motif or modifier adds, as key-value pairs. */
        public static Tweak adds(Object... keyValues) {
            return new Tweak(Map.of(), doubles(keyValues), Map.of(), Map.of());
        }

        public Tweak timesToo(Object... keyValues) {
            return new Tweak(set, add, doubles(keyValues), perTier);
        }

        public Tweak perTierToo(Object... keyValues) {
            return new Tweak(set, add, times, doubles(keyValues));
        }

        public static Map<String, Double> doubles(Object... keyValues) {
            Map<String, Double> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < keyValues.length; i += 2) m.put((String) keyValues[i], ((Number) keyValues[i + 1]).doubleValue());
            return m;
        }

        public boolean isEmpty() {
            return set.isEmpty() && add.isEmpty() && times.isEmpty() && perTier.isEmpty();
        }

        /** {@code spec} with this tweak applied for a relic of rank {@code tier} (0 Common to 4 Mythic). */
        public ProjectileSpec apply(ProjectileSpec spec, int tier) {
            ProjectileSpec s = spec;
            for (Map.Entry<String, Object> e : set.entrySet()) s = s.with(e.getKey(), e.getValue());
            for (Map.Entry<String, Double> e : add.entrySet()) s = adjust(s, e.getKey(), v -> v + e.getValue());
            for (Map.Entry<String, Double> e : times.entrySet()) s = adjust(s, e.getKey(), v -> v * e.getValue());
            for (Map.Entry<String, Double> e : perTier.entrySet()) s = adjust(s, e.getKey(), v -> v + e.getValue() * tier);
            return s;
        }

        private static ProjectileSpec adjust(ProjectileSpec s, String field, java.util.function.DoubleUnaryOperator op) {
            if (field.equals("look") || !LIMITS.containsKey(field) && !field.equals("returns")) return s;
            return s.with(field, op.applyAsDouble(s.get(field)));
        }

        /** Field names this tweak mentions that aren't projectile fields (a datapack typo), for the load log. */
        public List<String> unknownFields() {
            List<String> known = fields();
            List<String> out = new ArrayList<>();
            Consumer<String> check = f -> { if (!known.contains(f) && !out.contains(f)) out.add(f); };
            set.keySet().forEach(check);
            add.keySet().forEach(check);
            times.keySet().forEach(check);
            perTier.keySet().forEach(check);
            return out;
        }

        // --- JSON ---

        /**
         * Reads a {@code "projectile"} object; anything else (absent, malformed) is {@link #NONE}. A value of the wrong
         * kind ({@code "pierce": "2"}, {@code "returns": "yes"}, a growing number) is kept in {@link #malformed} for
         * the load check to refuse, rather than dropped (rf246).
         */
        @SuppressWarnings("unchecked")
        public static Tweak read(Object v) {
            if (!(v instanceof Map<?, ?> raw)) return NONE;
            Map<String, Object> j = (Map<String, Object>) raw;
            Map<String, Object> set = new LinkedHashMap<>();
            List<String> malformed = new ArrayList<>();
            for (Map.Entry<String, Object> e : j.entrySet()) {
                String k = e.getKey();
                Object val = e.getValue();
                switch (k) {
                    case "add", "times", "per_tier" -> { }
                    case "look" -> {
                        if (val instanceof String) set.put(k, val);
                        else malformed.add("\"look\" is a look's name, like \"spear\"");
                    }
                    case "returns" -> {
                        if (val instanceof Boolean) set.put(k, val);
                        else malformed.add("\"returns\" is true or false");
                    }
                    default -> {
                        if (val instanceof Number) set.put(k, val);
                        else if (LIMITS.containsKey(k)) malformed.add("\"" + k + "\" is a plain number (a shot's numbers don't grow; per_tier does that)");
                        else set.put(k, val); // an unknown field: unknownFields() names it
                    }
                }
            }
            return new Tweak(set, numbers(j.get("add"), "add", malformed), numbers(j.get("times"), "times", malformed),
                    numbers(j.get("per_tier"), "per_tier", malformed), malformed);
        }

        private static Map<String, Double> numbers(Object v, String block, List<String> malformed) {
            Map<String, Double> out = new LinkedHashMap<>();
            if (v == null) return out;
            if (!(v instanceof Map<?, ?> m)) {
                malformed.add("\"" + block + "\" is fields and numbers: {\"speed\": 0.5}");
                return out;
            }
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey());
                if (e.getValue() instanceof Number n) out.put(k, n.doubleValue());
                else malformed.add("\"" + block + "." + k + "\" needs a plain number");
            }
            return out;
        }

        /** As JSON, the shape {@link #read} takes. */
        public Map<String, Object> write() {
            Map<String, Object> j = new LinkedHashMap<>(set);
            if (!add.isEmpty()) j.put("add", new LinkedHashMap<>(add));
            if (!times.isEmpty()) j.put("times", new LinkedHashMap<>(times));
            if (!perTier.isEmpty()) j.put("per_tier", new LinkedHashMap<>(perTier));
            return j;
        }
    }

    // --- a relic's own shot ------------------------------------------------------------------------

    /**
     * The shot {@code g} fires: a plain bolt with the tweaks of its delivery, form, motifs and modifiers applied in
     * that order (motifs and modifiers include those its dormant shifts have unlocked).
     */
    public static ProjectileSpec of(RelicGenome g, AxisPool pool) {
        return of(g, pool, com.jams.relicforge.core.compose.RuleBook.EMPTY);
    }

    /** Stats a profile modifier (an artifact affix, a set, a tweak) can change on a relic's shot (rf257). */
    public static final List<String> BOOK_STATS = List.of("pierce", "bounces", "fragments");

    /**
     * As {@link #of(RelicGenome, AxisPool)}, then the profile modifiers in {@code book} and the relic's own tweaks
     * (core.compose.RelicTweaks) whose scope matches it, for {@link #BOOK_STATS}: "your shots pierce one more" from a
     * bow of Skewering (rf257). A boomerang already passes through everything and a clinging shot sticks to the first
     * thing it hits, so pierce never changes them, nor bounces a clinging one, nor fragments a returning one.
     */
    public static ProjectileSpec of(RelicGenome g, AxisPool pool, com.jams.relicforge.core.compose.RuleBook book) {
        ProjectileSpec s = own(g, pool);
        book = com.jams.relicforge.core.compose.RelicTweaks.with(book, g, pool);
        if (book.modifiers().isEmpty()) return s;
        java.util.Set<String> tags = com.jams.relicforge.core.compose.RelicTags.of(g, pool);
        if (!s.returns() && !s.clings()) s = s.with("pierce", Math.round(book.apply("pierce", s.pierce(), tags)));
        if (!s.clings()) s = s.with("bounces", Math.round(book.apply("bounces", s.bounces(), tags)));
        if (!s.returns()) s = s.with("fragments", Math.round(book.apply("fragments", s.fragments(), tags)));
        return s;
    }

    private static ProjectileSpec own(RelicGenome g, AxisPool pool) {
        int tier = g.rarity().ordinal();
        ProjectileSpec s = BOLT;
        s = tweak(pool, AxisType.DELIVERY, g.delivery()).apply(s, tier);
        if (g.hasForm()) {
            // rf242: a form written as data flies like the form it's made like, unless it says otherwise.
            Tweak form = tweak(pool, AxisType.FORM, g.form());
            if (form.isEmpty()) form = tweak(pool, AxisType.FORM, com.jams.relicforge.core.conjure.FormSpec.look(pool, g.form()));
            s = form.apply(s, tier);
        }
        for (String m : g.activeMotifs()) s = tweak(pool, AxisType.MOTIF, m).apply(s, tier);
        for (String m : g.activeModifiers()) s = tweak(pool, AxisType.MODIFIER, m).apply(s, tier);
        return s;
    }

    private static Tweak tweak(AxisPool pool, AxisType axis, String id) {
        if (id == null || id.isEmpty()) return Tweak.NONE;
        return pool.get(axis, id).map(AxisEntry::projectile).orElse(Tweak.NONE);
    }
}
