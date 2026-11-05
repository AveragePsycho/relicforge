package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.Signature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The registry of {@link RiteKind}s and the rules for which one a signature gets.
 *
 * <p>Built-in kinds are registered here; other mods can {@link #register} theirs; datapacks add
 * {@link ComposedRiteKind}s through {@link #installData}. Axis entries bind relics to kinds with the
 * tag {@code rite:<kind>} ({@link #bind}): the fold delivery provides {@code rite:pocket_realm}, so a
 * fold relic always folds space, and a pack can bind its own entries the same way.
 */
public final class Rites {
    private Rites() {}

    /** The tag prefix that binds an axis entry to a rite kind. */
    public static final String TAG = "rite:";
    /** From Rare up, the chance an unbound relic picks up a rite its elements lean towards. */
    public static final double AFFINITY_CHANCE = 0.2;
    /** Affinity weight that earns the whole chance; less earns a share (a blood relic's slight pull to necromancy). */
    public static final int FULL_AFFINITY = 4;
    /** The default chance a rite stands alone, with no affliction or blessing around it (rf63, {@link RiteKind#aloneChance}). */
    public static final double ALONE_CHANCE = 0.45;

    private static final Map<String, RiteKind> BUILT_IN = new LinkedHashMap<>();
    /** Built-in cornerstone kinds ({@link #cornerstones}); declared before the registrations below fill it. */
    private static final Set<String> CORNERSTONES = new LinkedHashSet<>();
    /** Datapack kinds; until a datapack load installs them, the ones the mod ships. */
    private static volatile Map<String, RiteKind> fromData = byId(RiteData.shipped());
    private static volatile Map<String, Set<String>> bindings;
    private static volatile Set<String> castBindings;

    static {
        cornerstone(new PocketRealmRite());
        cornerstone(new NecromancyRite());
        register(new HourglassRite());
        register(new WaygateRite());
        register(new TempestRite());
        register(new DominionRite());
        register(new DomainRite());
        register(new StasisRite());     // rf124: Fabled set pieces
        register(new InversionRite());
        register(new FaultLineRite());  // rf125
        register(new TidalWallRite());
        register(new DoppelgangerRite()); // rf126
        register(new FamiliarRite());
        register(new PossessionRite()); // rf127
        register(new SiegeEngineRite());
        register(new SlipStreamRite());
        cornerstone(new MimicryRite());    // rf443: a cornerstone
        cornerstone(new PuppetryRite());   // cornerstone puppetry
        cornerstone(new NullspaceRite()); // rf445: a cornerstone
        cornerstone(new ManifestRite());   // the Manifest cornerstone
        cornerstone(new CovenantRite());   // rf447
        cornerstone(new PatronRite());     // cornerstone 16
        cornerstone(new ExosuitRite());     // a cornerstone: the Exosuit (core.exo)
        cornerstone(new GroveRite());      // cornerstone: the Grove
        cornerstone(new ContagionRite()); // cornerstone 20
        cornerstone(new UmbralRite());     // cornerstone: Umbral
        cornerstone(new FortuneRite());    // rf453: cornerstone 18
        cornerstone(new HemomancyRite()); // rf454: a cornerstone (blood instead of Mana)
        cornerstone(new ReleaseRite());    // the Release cornerstone (2026-10-19)
        cornerstone(new ArcanaRite());     // rf456: a deck of cards
        cornerstone(new SwarmRite());      // the Swarm cornerstone
        cornerstone(new LookingGlassRite()); // cornerstone: the mirror world
        cornerstone(new TransmutationRite()); // the Transmutation cornerstone
        cornerstone(new SonanceRite()); // Sonance cornerstone
        cornerstone(new AtlasRite());      // cornerstone 24: a living map
        cornerstone(new com.jams.relicforge.core.rite.DreamwalkerRite());      // cornerstone 25: into a creature's dream
        cornerstone(new com.jams.relicforge.core.rite.SealsRite());      // cornerstone 26: store anything, let it out later
        cornerstone(new com.jams.relicforge.core.rite.MagnetismRite());      // cornerstone 27: polarity
        cornerstone(new com.jams.relicforge.core.rite.PrismRite());      // cornerstone 28: prism
        cornerstone(new com.jams.relicforge.core.rite.FlashMarksRite());      // cornerstone 30: flash marks
        cornerstone(new PhoenixRite());     // cornerstone 36: rebirth, and the Ashen after it
        cornerstone(new BarrierRite());     // cornerstone 40: boxes of force
        cornerstone(new MindlinkRite());    // cornerstone 38: a party mind
        cornerstone(new WarbandRite());     // cornerstone 33: a commander
        cornerstone(new RavenousRite());    // cornerstone 34: a weapon that evolves by what it eats
        cornerstone(new RitualistRite());   // cornerstone 32: slow, prepared power
        cornerstone(new StarchartRite());   // cornerstone 37: constellations
        cornerstone(new HexcraftRite());   // cornerstone 42: dolls and effigies
        cornerstone(new FateweaverRite()); // cornerstone 43: threads of fate
        cornerstone(new ClayArtRite());    // cornerstone 45: explosive sculptures
        cornerstone(new CultivationRite()); // cornerstone 49: realms and breakthroughs
        cornerstone(new RiggingRite());     // Withheld Index S1: the fly loft (withheld until its Vault is filed)
        cornerstone(new ConfiscationRite()); // Withheld Index S2: Lost Property
        cornerstone(new PipeworkRite()); // Withheld Index S3: the Blind Main
        cornerstone(new CradleRite()); // Withheld Index S4: the Unwoven Knot
        cornerstone(new BallastRite()); // Withheld Index S5: the Bathysphere
        cornerstone(new AblativeRite()); // Withheld Index S6: the Decommissioned Line
        cornerstone(new RefileRite()); // Withheld Index S7: Cell Zero
    }

    /**
     * Built-in kinds that are cornerstones (a collection shaped over time, a panel page, first-use and Mythic
     * advancements), in registration order. The one list every check reads: seating one awards {@code cornerstones/root},
     * the advancement data (tools/gen_advancements.py RITES) must cover each, and the bindings test walks them.
     */
    private static void cornerstone(RiteKind kind) {
        register(kind);
        CORNERSTONES.add(kind.id());
    }

    /** Whether {@code kind} is a cornerstone rite. */
    public static boolean cornerstone(String kind) {
        return CORNERSTONES.contains(kind);
    }

    /** Every cornerstone kind, in registration order. */
    public static List<String> cornerstones() {
        return List.copyOf(CORNERSTONES);
    }

    /**
     * The advancement a cornerstone's first use earns ({@code cornerstones/<name>}; its Mythic moment adds
     * {@code _mythic}). The fold's is named for the fold, not its kind id.
     */
    public static String advancement(String kind) {
        return "cornerstones/" + (kind.equals(PocketRealmRite.ID) ? "fold" : kind);
    }

    /** Adds a kind (from code). A later registration under the same id replaces the earlier. */
    public static synchronized void register(RiteKind kind) {
        BUILT_IN.put(kind.id(), kind);
    }

    /** Replaces the datapack kinds (on every reload). They can't replace a kind registered from code. */
    public static synchronized void installData(Collection<? extends RiteKind> kinds) {
        fromData = byId(kinds);
    }

    private static Map<String, RiteKind> byId(Collection<? extends RiteKind> kinds) {
        Map<String, RiteKind> m = new LinkedHashMap<>();
        for (RiteKind k : kinds) if (!BUILT_IN.containsKey(k.id())) m.put(k.id(), k);
        return Map.copyOf(m);
    }

    public static Optional<RiteKind> get(String id) {
        RiteKind k = BUILT_IN.get(id);
        return Optional.ofNullable(k != null ? k : fromData.get(id));
    }

    /** Every kind, built-in first (in registration order), then datapack kinds by id. */
    public static synchronized List<RiteKind> kinds() {
        List<RiteKind> out = new ArrayList<>(BUILT_IN.values());
        for (String id : new TreeSet<>(fromData.keySet())) out.add(fromData.get(id));
        return out;
    }

    // --- bindings -------------------------------------------------------------------------------

    /** Reads which entries bind which kinds from the live pool (called whenever the pool is installed). */
    public static void bind(AxisPool pool) {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        Set<String> cast = new LinkedHashSet<>();
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry e : pool.entries(axis)) {
                for (String tag : e.provides()) {
                    if (!tag.startsWith(TAG)) continue;
                    String kind = tag.substring(TAG.length());
                    m.computeIfAbsent(e.id(), k -> new LinkedHashSet<>()).add(kind);
                    if (axis == AxisType.DELIVERY) cast.add(e.id() + "|" + kind);
                }
            }
        }
        Map<String, Set<String>> frozen = new LinkedHashMap<>();
        m.forEach((k, v) -> frozen.put(k, Set.copyOf(v)));
        bindings = Map.copyOf(frozen);
        castBindings = Set.copyOf(cast);
    }

    /** Entry id to the kinds it binds. Until a pool is bound, the built-in pool's. */
    public static Map<String, Set<String>> bindings() {
        if (bindings == null) bind(DefaultAxisPool.create());
        return bindings;
    }

    private static Set<String> castBindings() {
        if (castBindings == null) bind(DefaultAxisPool.create());
        return castBindings;
    }

    /** Whether casting {@code delivery} performs a rite of {@code kind}. */
    public static boolean castBound(String delivery, String kind) {
        return castBindings().contains(delivery + "|" + kind);
    }

    /** The kinds casting {@code delivery} performs (empty for every ordinary delivery). */
    public static Set<String> castKinds(String delivery) {
        Set<String> out = new LinkedHashSet<>();
        for (String k : bindings().getOrDefault(delivery, Set.of())) if (castBound(delivery, k)) out.add(k);
        return out;
    }

    // --- rolling --------------------------------------------------------------------------------

    public static RiteContext context(long seed, Rarity rarity, List<String> roles, List<String> elements, Signature.Side side,
                                      String delivery, Collection<String> components) {
        Set<String> comps = new LinkedHashSet<>();
        for (String c : components) if (c != null && !c.isEmpty()) comps.add(c);
        Set<String> bound = new LinkedHashSet<>();
        Map<String, Set<String>> b = bindings();
        for (String c : comps) bound.addAll(b.getOrDefault(c, Set.of()));
        Set<String> cast = delivery == null || delivery.isEmpty() ? Set.of() : castKinds(delivery);
        return new RiteContext(seed, rarity, roles, elements, side, delivery == null ? "" : delivery, comps, bound, cast);
    }

    /**
     * The rite a signature gets, or {@link Rite#NONE}. A kind the delivery performs comes first, then
     * any other bound kind; failing those, from Rare up, an affinity roll ({@link #AFFINITY_CHANCE},
     * scaled by how strongly the relic leans: {@link #FULL_AFFINITY}).
     */
    public static Rite roll(RiteContext ctx, SeededRandom rng, double budget) {
        RiteKind kind = pick(ctx, rng);
        return kind == null ? Rite.NONE : kind.compose(ctx, rng.fork("compose:" + kind.id()), budget);
    }

    /** What {@link #rollForSignature} rolled: the rite, and whether it stands alone (no stacks around it). */
    public record Rolled(Rite rite, boolean alone) {
        public static final Rolled NONE = new Rolled(Rite.NONE, false);
    }

    /**
     * The rite a signature gets, as {@link #roll}, and whether it stands alone (rf63): a kind that
     * {@link RiteKind#fits} a relic with no stacks does so with its {@link RiteKind#aloneChance}, and is
     * then composed knowing it ({@link RiteContext#standsAlone()}).
     */
    public static Rolled rollForSignature(RiteContext ctx, SeededRandom rng, double budget) {
        RiteKind kind = pick(ctx, rng);
        if (kind == null) return Rolled.NONE;
        RiteContext alone = ctx.alone();
        boolean solo = kind.fits(alone) && rng.fork("alone").chance(Math.max(0, Math.min(1, kind.aloneChance())));
        return new Rolled(kind.compose(solo ? alone : ctx, rng.fork("compose:" + kind.id()), budget), solo);
    }

    /** The kind {@link #roll} would compose, or null. */
    public static RiteKind pick(RiteContext ctx, SeededRandom rng) {
        List<RiteKind> all = kinds();
        List<RiteKind> cast = new ArrayList<>(), bound = new ArrayList<>(), affine = new ArrayList<>();
        for (RiteKind k : all) {
            if (!ctx.rarity().atLeast(k.minRarity()) || !k.fits(ctx)) continue;
            if (ctx.castsAs(k.id())) cast.add(k);
            else if (ctx.bound().contains(k.id())) bound.add(k);
            else if (k.affinity(ctx) > 0) affine.add(k);
        }
        if (!cast.isEmpty()) return rng.fork("cast").pick(cast);
        if (!bound.isEmpty()) return rng.fork("bound").pick(bound);
        if (affine.isEmpty() || !ctx.rarity().atLeast(Rarity.RARE)) return null;
        int pull = 0;
        for (RiteKind k : affine) pull += k.affinity(ctx);
        if (!rng.fork("affinity").chance(AFFINITY_CHANCE * Math.min(1.0, pull / (double) FULL_AFFINITY))) return null;
        return rng.fork("affine").pickWeighted(affine, k -> k.affinity(ctx));
    }
}
