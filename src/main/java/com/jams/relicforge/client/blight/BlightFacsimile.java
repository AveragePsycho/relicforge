package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.blight.FacsimileBlight;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.entity.Facsimile;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.List;

/**
 * A blighted Facsimile, client side (core.blight.FacsimileBlight): its posed bone frames are changed as the model
 * poses it (FacsimileModel calls {@link #mangle}), and {@link BlightLayer} draws the plates, spines, comb and threads
 * from the same frames. Its feet step on the Hive's counts (Facsimile's own rig, in the hive gait).
 */
public final class BlightFacsimile {
    private BlightFacsimile() {}

    static final class Cached {
        final BodyAssembly.Assembled body;
        final int stage, strain;
        final long seed;
        final FacsimileBlight plan;
        /** Threads across the gaps opened this frame, body space: {from xyz, to xyz}. */
        final List<double[]> threads = new ArrayList<>();
        /** Shards and copies to draw this frame (FacsimileModel draws them with the body, so every pass has them). */
        List<FacsimileBlight.Extra> extras = List.of();

        Cached(BodyAssembly.Assembled body, int stage, int strain, long seed, FacsimileBlight plan) {
            this.body = body;
            this.stage = stage;
            this.strain = strain;
            this.seed = seed;
            this.plan = plan;
        }
    }

    private static final Int2ObjectOpenHashMap<Cached> PLANS = new Int2ObjectOpenHashMap<>();
    /** The root's frame in body space: half a turn about Z off the model's ground (see FacsimileBlight). */
    static final Mat4 ROOT = Mat4.identity().translate(0, 24, 0).rotate(0, 0, 180);

    /** Changes this frame's bone frames for a blighted Facsimile; the bones not to draw, or null. */
    public static boolean[] mangle(Facsimile e, BodyAssembly.Assembled body, Mat4[] frames, float time) {
        ClientBlight.Look look = ClientBlight.get(e.getId());
        if (look == null || look.stage() < Strain.BLIGHTED || body == null || frames == null || frames.length != body.bones().size()) {
            PLANS.remove(e.getId());
            return null;
        }
        Cached c = PLANS.get(e.getId());
        if (c == null || c.body != body || c.stage != look.stage() || c.strain != look.strain() || c.seed != look.seed()) {
            List<Mutation> muts = Mutation.roll(look.seed(), Strain.mutations(look.strain()));
            c = new Cached(body, look.stage(), look.strain(), look.seed(), FacsimileBlight.plan(body, look.seed(), look.stage(), muts));
            PLANS.put(e.getId(), c);
        }
        c.threads.clear();
        c.plan.apply(body, frames, time, c.threads);
        c.extras = c.plan.warp(body, frames, time, detail(e));
        return c.plan.hidden;
    }

    /** Up close the whole fractal; past 12 blocks fewer copies and cells; past 28 only the shards and the crown. */
    private static int detail(Facsimile e) {
        net.minecraft.client.Camera cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
        double d2 = cam.getPosition().distanceToSqr(e.getX(), e.getY(), e.getZ());
        return d2 < 12 * 12 ? FacsimileBlight.DETAIL_NEAR : d2 < 28 * 28 ? FacsimileBlight.DETAIL_MID : FacsimileBlight.DETAIL_FAR;
    }

    /** This frame's shards and copies for a blighted Facsimile (after {@link #mangle}), or none. */
    public static List<FacsimileBlight.Extra> extras(Facsimile e) {
        Cached c = PLANS.get(e.getId());
        return c == null ? List.of() : c.extras;
    }

    static Cached current(int id) {
        return PLANS.get(id);
    }

    static void forget(int id) {
        PLANS.remove(id);
    }

    static void clear() {
        PLANS.clear();
    }
}
