package com.jams.relicforge.effect;

import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.effect.AfflictionState;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Everything relics have done to one creature: stacks per relic, damage over time, and the
 * Prison and Sunder states. Attached to every living entity. Not saved: afflictions are
 * short-lived and simply end if the world is reloaded.
 */
public final class Afflictions {
    public static final Capability<Afflictions> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {});

    /** One relic's stacks on this creature. Keyed by relic seed so different relics stack separately. */
    public static final class RelicStacks {
        public final AfflictionState state = new AfflictionState();
        public RelicGenome genome;
        public CastProfile profile;
        public EffectProfile effects;
        public ElementStyle style;
        public UUID caster;
        /** Game time of the last beam exposure, to tell continuous exposure from a new one. */
    }

    /** One relic's damage over time on this creature. */
    public static final class Dot {
        public RelicGenome genome;
        public double variantDps;
        public int ticksLeft;
        public ElementStyle style;
        public UUID caster;
    }

    /**
     * A relic signature's stacks (core.signature, rf50): an affliction laid on this creature, or a
     * blessing it bears. Keyed by relic seed.
     */
    public static final class SignatureStacks {
        public final com.jams.relicforge.core.signature.SignatureState state = new com.jams.relicforge.core.signature.SignatureState();
        public com.jams.relicforge.core.signature.Signature sig;
        public RelicGenome genome;
        /** Whose relic it is: the caster for an affliction, the bearer for a blessing. */
        public UUID owner;
        /** The relic's damage per hit when the stacks were laid, for rot, shatter, reap, siphon and nova. */
        public double refDamage;
        public ElementStyle style;
        /** Doom (rf71): damage stored while marked, dealt again when the stacks end. Variant health units. */
        public double doomStored;
    }

    /** A signature brand on this creature (rf119): one mark, no count. Keyed by relic seed. */
    public static final class Brand {
        public com.jams.relicforge.core.signature.Signature sig;
        public RelicGenome genome;
        public UUID owner;
        public double refDamage;
        public ElementStyle style;
        public int ticksLeft;
        /** Ticks it has worn this brand (reckoning waits on it). */
        public int age;
    }

    /** A signature vow this creature keeps (rf119). Keyed by relic seed. */
    public static final class Vow {
        public com.jams.relicforge.core.signature.Signature sig;
        public RelicGenome genome;
        /** Ticks it has been kept unbroken. */
        public int keptTicks;
        /** Kept long enough to hold, and since when (game time). */
        public boolean held;
        public long heldSince;
    }

    /** Signature brands on this creature. */
    public final Map<Long, Brand> brands = new HashMap<>();
    /** Signature vows this creature keeps (one per equipped vow relic, held or not). */
    public final Map<Long, Vow> vows = new HashMap<>();
    /**
     * What its tenets add up to now (rf119), worked out each second by TenetService: shares of damage it
     * deals more, takes less (aegis, shelter, hide) and takes more (a brittle price); healing it gets less
     * (scarred); speed up (swiftness) and down (leaden).
     */
    public double tenetMight, tenetWard, tenetBrittle, tenetScarred, tenetSwift, tenetLeaden;
    /** Game time it was last hurt, last landed a blow or relic hit, and last ate (vows, rf119); 0 for not yet. */
    public long lastHurt, lastBlow, lastAte;
    /** Game time of the last strike a legacy counted, and where it stood a second ago (a wanderer's legacy). */
    public long lastStrikeTally;
    public net.minecraft.world.phys.Vec3 tenetPos;
    /** Imprints (rf120): game time each relic last left one, and where the last trail one was left. */
    public final Map<Long, Long> lastImprint = new HashMap<>();
    public net.minecraft.world.phys.Vec3 trailPos;

    /** Signature afflictions on this creature. */
    public final Map<Long, SignatureStacks> marks = new HashMap<>();
    /** Signature blessings this creature bears. */
    public final Map<Long, SignatureStacks> blessings = new HashMap<>();

    public final Map<Long, RelicStacks> stacks = new HashMap<>();
    public final Map<Long, Dot> dots = new HashMap<>();
    /** The damage payloads' wounds on it (effect.Wounds, 2026-10-23), by kind and relic. */
    public final Map<String, Wounds.Mark> wounds = new HashMap<>();
    /** Relics with a delayed detonation already ticking on this creature. */
    public final Set<Long> pendingFuses = new HashSet<>();

    public int prisonTicks;
    public double prisonFireTaken;
    public RelicGenome prisonGenome;
    public int sunderTicks;
    public RelicGenome sunderGenome;
    /** Set by the payoff that froze or sundered it (rf33: payoffs are rules with parameters). */
    public double prisonThaw = 50;
    public double sunderMultiplier = 1.5;
    /** Where it stood a second ago (bleed, rf71). */
    public net.minecraft.world.phys.Vec3 lastPos;
    /** The anchor drag on it now (rf71), kept for fliers. */
    public double anchor;
    /** Lasting status on it now (rf258, {@link Statuses}), by key. */
    public final Map<String, Statuses.Status> statuses = new java.util.LinkedHashMap<>();
    /** What the stack display was last sent (rf71, {@link StackSync}). */
    public int syncKey;
    public boolean synced;
    public java.util.List<com.jams.relicforge.core.ui.StackEntry> syncedEntries = java.util.List.of();
    public int syncedAt;

    public boolean isEmpty() {
        return stacks.isEmpty() && dots.isEmpty() && prisonTicks <= 0 && sunderTicks <= 0 && marks.isEmpty() && blessings.isEmpty()
                && brands.isEmpty() && vows.isEmpty() && wounds.isEmpty();
    }

    public boolean imprisoned() {
        return prisonTicks > 0;
    }

    public int stacksFrom(long relicSeed) {
        RelicStacks s = stacks.get(relicSeed);
        return s == null ? 0 : s.state.stacks();
    }

    public static Optional<Afflictions> get(LivingEntity entity) {
        return entity.getCapability(CAPABILITY).resolve();
    }
}
