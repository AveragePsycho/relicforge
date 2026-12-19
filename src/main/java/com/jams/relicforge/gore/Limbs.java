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

    /**
     * Whether an entity can't use its limb of {@code role} on {@code side} (-1 left, +1 right, 0 any): every such limb
     * Broken or gone (core.gore.LimbQuery). False for a mob with no gore plan.
     */
    public static boolean unusable(LivingEntity e, com.jams.relicforge.core.gore.BodyPlan.Role role, int side) {
        Limbs l = get(e);
        return l != null && com.jams.relicforge.core.gore.LimbQuery.unusable(l.plan(), l.state, role, side);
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

    /** Client: the state the server sent. A limb gone or healed whole forgets its blows. */
    public void accept(long state, GoreFluid fluid) {
        for (int i = 0; i < LimbState.MAX; i++) {
            int now = LimbState.stage(state, i);
            if ((now == LimbState.GONE || (now == LimbState.WHOLE && LimbState.stage(this.state, i) != LimbState.WHOLE)) && hits[i] != null && !hits[i].isEmpty()) {
                hits[i].clear();
                hitsVersion[i]++;
            }
        }
        this.state = state;
        this.fluid = fluid;
    }

    /** Client: one blow's mark on a limb (impact pass step 2), as network.GoreHitPacket sent it. */
    public record Hit(int face, float fx, float fy, float fz, float share, int style, int family, int element, int angle,
                      boolean broken, long tick, long seed) {}

    /**
     * Client: the most blows a limb keeps. Every blow stays carved (Jams playtest 2026-12-10: a blow landing next to an
     * old one used to replace it, so the first wound vanished); past this many a limb is in ribbons and a new blow
     * only deepens the nearest old one instead of adding its own.
     */
    public static final int HITS = 24;
    /** Client: each limb's blows, oldest first. */
    @SuppressWarnings("unchecked")
    public final java.util.List<Hit>[] hits = new java.util.List[LimbState.MAX];
    /** Client: bumped whenever a limb's blows change (its carving is rebuilt). */
    public final int[] hitsVersion = new int[LimbState.MAX];
    /** Client: game time of the last blow on each limb, and how big it was (flinches read these). */
    public final long[] lastHitTick = new long[LimbState.MAX];
    public final float[] lastHitShare = new float[LimbState.MAX];
    public final int[] lastHitFace = new int[LimbState.MAX];

    /** Client: tickCount it went down (a leg gave way: it trips over 10 ticks), or -1000. */
    public int tripAt = -1000;
    /** Client: cut in two (core.gore.Bisect), and the limbs that went with the lost half (a bit each); null/0 if whole. */
    @Nullable
    public com.jams.relicforge.core.gore.Bisect.Cut cut;
    public int cutAway;
    /** Client: tickCount an arm broke and which (the other hand clutches it a moment), or -1000. */
    public int clutchAt = -1000;
    public int clutchLimb = -1;

    /** Client: whether any limb has a blow carved in it. */
    public boolean anyHits() {
        for (java.util.List<Hit> h : hits) if (h != null && !h.isEmpty()) return true;
        return false;
    }

    /** Client: adds a blow (kept alongside every earlier one; when the limb is full, it deepens the nearest instead). */
    public void addHit(int limb, Hit h) {
        if (limb < 0 || limb >= LimbState.MAX) return;
        java.util.List<Hit> list = hits[limb];
        if (list == null) hits[limb] = list = new java.util.ArrayList<>();
        if (list.size() >= HITS) {
            int best = -1;
            float bestD = Float.MAX_VALUE;
            for (int i = 0; i < list.size(); i++) {
                Hit o = list.get(i);
                if (o.face() != h.face()) continue;
                float d = Math.abs(o.fx() - h.fx()) + Math.abs(o.fy() - h.fy()) + Math.abs(o.fz() - h.fz());
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            if (best < 0) return;
            Hit o = list.get(best);
            // Same place, same shape (its seed kept): only bigger and deeper, so nothing already there vanishes.
            list.set(best, new Hit(o.face(), o.fx(), o.fy(), o.fz(), Math.min(1, o.share() + 0.3f * h.share()), o.style(), o.family(),
                    o.element(), o.angle(), o.broken() || h.broken(), o.tick(), o.seed()));
            hitsVersion[limb]++;
            return;
        }
        list.add(h);
        hitsVersion[limb]++;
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
