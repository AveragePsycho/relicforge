package com.jams.relicforge.gore;

import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.LimbState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

import javax.annotation.Nullable;
import java.util.Arrays;

/**
 * One creature's limbs (gore, 2026-12-10): which body plan it has, each limb's health left and the packed
 * {@link LimbState}. Kept on both sides: the server owns it and sends the packed state (gore.LimbStatePacket); the
 * client keeps the last state it was sent. The plan is worked out the first time it's wanted ({@link GorePlans}).
 */
public final class Limbs {
    public static final Capability<Limbs> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {});

    /** The plan, or null while unknown or for a creature that has none (bosses, unknown kinds). */
    @Nullable
    BodyPlan plan;
    /** What the plan was made from (a Facsimile's body), so a new body starts it over. */
    @Nullable
    Object planKey;
    boolean planResolved;
    float[] health = new float[0];
    long state;
    GoreFluid fluid = GoreFluid.RED;
    /** A boss with breakable parts (core.gore.LimbRules' boss rules). */
    boolean boss;
    /** An arena boss: its parts only take wounds while it's opened up (gore.BossParts). */
    boolean arena;
    /** Server, not saved: game time its open window ends (an arena boss's ward just broke, or it's reeling). */
    long openUntil;
    /** Server, not saved: damage an arena boss's parts were dealt while it was closed this phase. */
    float[] tally = new float[LimbState.MAX];
    /** Which parts have already given their trophy, a bit a limb. */
    int trophies;
    /** Health fractions read from a save before the plan is known. */
    @Nullable
    private float[] loadedHealth;

    @Nullable
    public static Limbs get(LivingEntity e) {
        return e.getCapability(CAPABILITY).resolve().orElse(null);
    }

    public long state() {
        return state;
    }

    public GoreFluid fluid() {
        return fluid;
    }

    @Nullable
    public BodyPlan plan() {
        return plan;
    }

    void setPlan(@Nullable BodyPlan plan, @Nullable Object key) {
        // A new body (a Facsimile that mutated) starts whole when its pieces changed; a rebuilt copy of the same keeps its wounds.
        boolean fresh = this.plan != null && plan != null && key != planKey && !samePieces(this.plan, plan);
        this.plan = plan;
        this.planKey = key;
        this.planResolved = true;
        if (plan == null) return;
        if (fresh || health.length != plan.size()) {
            health = new float[plan.size()];
            Arrays.fill(health, 1f);
            if (fresh) state = 0;
        }
        if (loadedHealth != null && loadedHealth.length == plan.size()) health = loadedHealth;
        loadedHealth = null;
    }

    private static boolean samePieces(BodyPlan a, BodyPlan b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.limb(i).role() != b.limb(i).role()) return false;
        return true;
    }

    /** Client: the creature's tickCount when a limb last got worse (pose layers blend in from it). */
    public int changedAt = -1000;

    /** Client: the state the server sent. */
    public void accept(long state, GoreFluid fluid) {
        this.state = state;
        this.fluid = fluid;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (trophies != 0) tag.putInt("trophies", trophies);
        if (state == 0) return tag;
        tag.putLong("state", state);
        int[] bits = new int[health.length];
        for (int i = 0; i < bits.length; i++) bits[i] = Float.floatToIntBits(health[i]);
        tag.putIntArray("health", bits);
        return tag;
    }

    public void load(CompoundTag tag) {
        state = tag.getLong("state");
        trophies = tag.getInt("trophies");
        int[] bits = tag.getIntArray("health");
        if (bits.length > 0 && bits.length <= LimbState.MAX) {
            float[] h = new float[bits.length];
            for (int i = 0; i < h.length; i++) h[i] = Float.intBitsToFloat(bits[i]);
            if (plan != null && plan.size() == h.length) health = h;
            else loadedHealth = h;
        }
    }
}
