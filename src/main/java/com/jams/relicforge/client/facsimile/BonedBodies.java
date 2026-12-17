package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.BonedBody;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Each drawn Facsimile's {@link BonedBody} (horde rework W7), baked off the render thread on its own worker and kept
 * per entity until its assembled body changes (a growth broken, a piece lost, a new genome: Facsimile.body() makes a
 * new Assembled, and that identity is the key). Until a bake is in, FacsimileModel draws the old per-cube way.
 * Render thread only, except the worker's write of a ticket's result.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BonedBodies {
    private BonedBodies() {}

    /** Bakes queued or running at once (a crowd of new bodies arriving bakes a few at a time; the rest wait a frame). */
    static final int MAX_IN_FLIGHT = 4;
    /** Past this many entities kept, the map is dropped and refilled (ids of entities long gone). */
    private static final int MAX_KEPT = 4096;

    /** One entity's bake: the body it is for, and the result when it is in. */
    static final class Ticket {
        final BodyAssembly.Assembled body;
        final String skin;
        volatile BonedBody result;
        volatile boolean failed;
        /** The carving last converted (ClientGore's map for this body, by identity) and its meshes by bone (render thread). */
        Map<Integer, com.jams.relicforge.client.gore.FacsCarve.Carved> carvedFrom = Map.of();
        BakedMesh[] carved;

        Ticket(BodyAssembly.Assembled body, String skin) {
            this.body = body;
            this.skin = skin;
        }

        /** Bone meshes with this frame's wounds carved in: null if none are carved (converted once per wound state). */
        BakedMesh[] carved(Map<Integer, com.jams.relicforge.client.gore.FacsCarve.Carved> now) {
            if (now == carvedFrom) return carved;
            carvedFrom = now;
            carved = null;
            BonedBody b = result;
            if (now.isEmpty() || b == null) return null;
            BakedMesh[] out = new BakedMesh[b.bones()];
            for (Map.Entry<Integer, com.jams.relicforge.client.gore.FacsCarve.Carved> e : now.entrySet()) {
                int bone = e.getKey();
                if (bone < 0 || bone >= out.length) continue;
                List<BonedBody.CarvedQuad> qs = new ArrayList<>(e.getValue().quads().size());
                for (com.jams.relicforge.client.gore.FacsCarve.CQuad q : e.getValue().quads())
                    qs.add(new BonedBody.CarvedQuad(q.pos(), q.uv(), q.mat(), q.shade(), q.face()));
                out[bone] = b.carved(bone, e.getValue().replaced(), qs);
            }
            carved = out;
            return out;
        }
    }

    private static final Int2ObjectOpenHashMap<Ticket> BY_ID = new Int2ObjectOpenHashMap<>();
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();
    private static boolean warned;
    private static final Executor BAKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "relicforge-bone-bake");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** The entity's ticket if it is for this body (no lookup of anything else), else null. */
    static Ticket current(int id, BodyAssembly.Assembled body) {
        Ticket t = BY_ID.get(id);
        return t != null && t.body == body ? t : null;
    }

    /**
     * The entity's ticket for this body, queuing its bake if there is none yet (or null when the queue is full: asked
     * again next frame).
     */
    static Ticket get(int id, BodyAssembly.Assembled body, BodyGenome genome, String skin) {
        Ticket t = BY_ID.get(id);
        if (t != null && t.body == body && t.skin.equals(skin)) return t;
        if (IN_FLIGHT.get() >= MAX_IN_FLIGHT) return null;
        if (BY_ID.size() >= MAX_KEPT) BY_ID.clear();
        Ticket nt = new Ticket(body, skin);
        BY_ID.put(id, nt);
        IN_FLIGHT.incrementAndGet();
        BAKER.execute(() -> {
            try {
                nt.result = BodyBaker.bakeBones(body, genome, skin);
            } catch (RuntimeException e) {
                // A body the baker can't read is drawn the old way.
                nt.failed = true;
                if (!warned) {
                    warned = true;
                    RelicForge.LOGGER.error("Relicforge: a Facsimile body couldn't be baked; drawing it per cube", e);
                }
            } finally {
                IN_FLIGHT.decrementAndGet();
            }
        });
        return nt;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) BY_ID.clear();
    }
}
