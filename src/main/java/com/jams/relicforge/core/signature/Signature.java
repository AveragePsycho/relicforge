package com.jams.relicforge.core.signature;

import com.jams.relicforge.core.rite.Rite;

import java.util.List;
import java.util.Objects;

/**
 * A relic's one-of-a-kind named effect (rf50), such as "Creeping Frost" or "Void's Blessing". It is
 * composed from parts ({@link SignatureParts}) by {@link SignatureGenerator}, deterministically from
 * the relic's seed, and saved on the item so it never changes under the relic.
 *
 * <p>An <b>affliction</b> builds stacks on whatever the relic hits; a <b>blessing</b> builds stacks on
 * the bearer. Either way: a {@code trigger} earns stacks, each {@link Facet} acts in proportion to the
 * stacks held (shaped by {@code scaling}), a {@code consume} rule spends them, {@code decay} says how
 * they fall away, and a Mythic {@code twist} bends one of those rules.
 *
 * <p>Since rf63 a signature with a {@link Rite} may be the rite alone ({@link #riteOnly()}): no
 * trigger, facets or consume rule, so no stacks at all. Its side then only says which way the relic
 * leans (a pure boon relic's is a blessing).
 *
 * <p>Since rf119 a signature may instead be a {@link Tenet} (a brand, vow, bond or legacy): it builds no
 * stacks either, and its side is only its colour (a brand harms, the others are the bearer's). From
 * version 5 a Common relic's signature sleeps until the relic reaches {@link #WAKE_LEVEL}.
 *
 * @param version       generator version that made it ({@link SignatureGenerator#VERSION})
 * @param name          display name
 * @param side          affliction (on targets) or blessing (on the bearer)
 * @param element       the element that flavoured it (the relic's first), or "" for none
 * @param trigger       what earns a stack ({@link SignatureParts#AFFLICTION_TRIGGERS} or
 *                      {@link SignatureParts#BLESSING_TRIGGERS})
 * @param facets        what the stacks do; values are at full stacks
 * @param consume       what full stacks do ("" for nothing: they just fade)
 * @param consumePower  the consume rule's strength (its meaning depends on the rule, see {@link SignatureParts})
 * @param scaling       how value grows with stacks: steady, building, waning or dormant
 * @param decay         fade (all at once when the timer runs out) or drip (one at a time)
 * @param maxStacks     the most it can hold
 * @param durationTicks how long stacks last after the last one was gained
 * @param twist         a Mythic twist ("" for none): spread, linger or surge
 * @param rite          a complex effect at its heart (rf58, {@link Rite}): a pocket realm, necromancy, or
 *                      any kind registered in {@link com.jams.relicforge.core.rite.Rites}; {@link Rite#NONE} for none
 * @param tenet         a signature that builds no stacks (rf119, {@link Tenet}); {@link Tenet#NONE} for none
 */
public record Signature(int version, String name, Side side, String element, String trigger, List<Facet> facets,
                        String consume, double consumePower, String scaling, String decay, int maxStacks,
                        int durationTicks, String twist, Rite rite, Tenet tenet) {

    /** A signature without a tenet (as every one was before rf119). */
    public Signature(int version, String name, Side side, String element, String trigger, List<Facet> facets, String consume,
                     double consumePower, String scaling, String decay, int maxStacks, int durationTicks, String twist, Rite rite) {
        this(version, name, side, element, trigger, facets, consume, consumePower, scaling, decay, maxStacks, durationTicks, twist,
                rite, Tenet.NONE);
    }

    /** A signature that is a tenet and nothing else (rf119). */
    public static Signature of(int version, String name, String element, Tenet tenet) {
        return new Signature(version, name, Tenets.side(tenet.kind()), element, "", List.of(), "", 0, SignatureParts.STEADY,
                SignatureParts.FADE, 1, 20, "", Rite.NONE, tenet);
    }

    /** From version 5, a Common relic's signature sleeps until the relic reaches this level (rf119). */
    public static final int WAKE_LEVEL = 5;

    /** A signature without a rite (as every one was before rf58). */
    public Signature(int version, String name, Side side, String element, String trigger, List<Facet> facets, String consume,
                     double consumePower, String scaling, String decay, int maxStacks, int durationTicks, String twist) {
        this(version, name, side, element, trigger, facets, consume, consumePower, scaling, decay, maxStacks, durationTicks, twist,
                Rite.NONE);
    }

    public enum Side {
        AFFLICTION, BLESSING;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Side byId(String id) {
            return valueOf(id.toUpperCase(java.util.Locale.ROOT));
        }
    }

    /** One stack effect: {@code kind} from {@link SignatureParts}, worth {@code atFull} at full stacks. */
    public record Facet(String kind, double atFull) {
        public Facet {
            Objects.requireNonNull(kind);
        }
    }

    /** No signature at all (stand-in relics, such as the one an artifact's rules fire as). */
    public static final Signature NONE = new Signature(0, "", Side.AFFLICTION, "", "", List.of(), "", 0, null, null, 1, 20, "");

    public Signature {
        Objects.requireNonNull(side);
        name = Objects.requireNonNullElse(name, "");
        element = Objects.requireNonNullElse(element, "");
        trigger = Objects.requireNonNullElse(trigger, "");
        facets = List.copyOf(facets);
        consume = Objects.requireNonNullElse(consume, "");
        scaling = Objects.requireNonNullElse(scaling, SignatureParts.STEADY);
        decay = Objects.requireNonNullElse(decay, SignatureParts.FADE);
        maxStacks = Math.max(1, maxStacks);
        durationTicks = Math.max(20, durationTicks);
        twist = Objects.requireNonNullElse(twist, "");
        rite = Objects.requireNonNullElse(rite, Rite.NONE);
        tenet = Objects.requireNonNullElse(tenet, Tenet.NONE);
    }

    public boolean hasTenet() {
        return !tenet.none();
    }

    /** Whether it is a tenet of this kind (brand, vow, bond or legacy). */
    public boolean is(String tenetKind) {
        return tenet.is(tenetKind);
    }

    /**
     * Asleep on a relic of this rarity and level (rf119): a Common relic's signature, from version 5,
     * does nothing until the relic reaches {@link #WAKE_LEVEL}. Older signatures never sleep.
     */
    public boolean asleep(com.jams.relicforge.core.relic.Rarity rarity, int level) {
        return version >= 5 && rarity == com.jams.relicforge.core.relic.Rarity.COMMON && level < WAKE_LEVEL && !inert();
    }

    /** Does nothing (see {@link #NONE}). */
    public boolean inert() {
        return facets.isEmpty() && consume.isEmpty() && rite.none() && tenet.none();
    }

    public boolean hasRite() {
        return !rite.none();
    }

    /** It has stacks: a stack effect or a consume rule (every signature but a lone rite). */
    public boolean stacked() {
        return !facets.isEmpty() || !consume.isEmpty();
    }

    /** The rite is the whole signature: no affliction or blessing around it (rf63). */
    public boolean riteOnly() {
        return hasRite() && !stacked();
    }

    /** What kind of signature it reads as: "affliction", "blessing", "rite" for a lone rite, or a tenet's kind. */
    public String kindId() {
        return hasTenet() ? tenet.kind() : riteOnly() ? "rite" : side.id();
    }

    public boolean affliction() {
        return side == Side.AFFLICTION;
    }

    public boolean blessing() {
        return side == Side.BLESSING;
    }

    public boolean hasConsume() {
        return !consume.isEmpty();
    }

    public boolean has(String facetKind) {
        for (Facet f : facets) if (f.kind().equals(facetKind)) return true;
        return false;
    }

    /** The facet's value with {@code stacks} held (0 if it has no such facet). */
    public double value(String facetKind, int stacks) {
        double v = 0;
        for (Facet f : facets) if (f.kind().equals(facetKind)) v += f.atFull() * fill(stacks);
        return v;
    }

    /** Share of full strength {@code stacks} give, after scaling: 0 with none, 1 when full. */
    public double fill(int stacks) {
        return SignatureParts.fill(scaling, Math.min(stacks, maxStacks), maxStacks);
    }

    /** Stacks one trigger earns. */
    public int gainPerTrigger() {
        return twist.equals(SignatureParts.SURGE) ? 2 : 1;
    }

    /** Stacks kept after a consume. */
    public int keptAfterConsume(int stacks) {
        return twist.equals(SignatureParts.LINGER) ? stacks / 2 : 0;
    }

    /** A consume rule that goes off by itself the moment the stacks fill (nova, rally, overdrive). */
    public boolean consumesAtOnce() {
        return SignatureParts.AT_ONCE.contains(consume);
    }

    /** Whether the consume rule waits for full stacks (all but rescue, which spends whatever is there). */
    public boolean consumeNeedsFull() {
        return hasConsume() && !consume.equals("rescue") && !consume.equals("contagion");
    }

    /** Identity string, for tests and debugging. */
    public String describe() {
        StringBuilder sb = new StringBuilder(side.id()).append('/').append(trigger);
        for (Facet f : facets) sb.append('/').append(f.kind());
        return sb.append('/').append(consume).append('/').append(scaling).append('/').append(decay).append('/')
                .append(maxStacks).append('/').append(twist).append('/').append(rite.describe())
                .append('/').append(tenet.describe()).toString();
    }

    /**
     * The same signature with its facets and consume rule {@code factor} times as strong (rf124: a bargain's
     * power and a Fabled or Mythic relic's awakening). Stacks, timings and the rite stay as they are.
     */
    public Signature scaled(double factor) {
        if (factor == 1) return this;
        List<Facet> f = new java.util.ArrayList<>(facets.size());
        for (Facet x : facets) f.add(new Facet(x.kind(), x.atFull() * factor));
        return new Signature(version, name, side, element, trigger, f, consume, consumePower * factor, scaling, decay, maxStacks,
                durationTicks, twist, rite);
    }
}
