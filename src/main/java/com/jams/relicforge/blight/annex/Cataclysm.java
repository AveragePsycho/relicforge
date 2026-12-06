package com.jams.relicforge.blight.annex;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.network.AnnexReachPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Cataclysm (rf276; Jams chose "fog and Hegemon" for the Collapse): a Hegemon larger than life walks in the
 * Collapse's fog, round its edge toward the party, and reaches out of the wall at whoever is near it. A blow lands
 * where you stood when it reached (the ground is marked) and drags you toward the fog. The client draws it
 * (client.blight.AnnexFx) where the server says it is; it's nothing you can fight, only outrun.
 */
final class Cataclysm {
    private Cataclysm() {}

    /** How fast it walks round the edge (blocks a second), how near the fog you must be for it to reach, and its tell. */
    static final double PACE = 16, REACH = 56;
    static final int TELL = 40;

    private static final class Giant {
        double angle = Double.NaN;
        long nextReach;
        final List<Object[]> reaches = new ArrayList<>();
    }

    private static final Map<Integer, Giant> GIANTS = new HashMap<>();

    /** Where it stands round the edge (radians), for the client; NaN while there's no Collapse. */
    static double angle(Breaches.Region r) {
        Giant g = GIANTS.get(r.cell);
        return g == null ? Double.NaN : g.angle;
    }

    /** Once a second through a Collapse, with the edge at {@code edge}. */
    static void second(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here, double edge, long now) {
        Giant g = GIANTS.computeIfAbsent(r.cell, k -> new Giant());
        int[] c = AnnexRegions.centre(r.cell);
        // It walks toward whoever is nearest the fog.
        ServerPlayer quarry = null;
        double best = -1;
        for (ServerPlayer p : here) {
            if (p.isCreative() || p.isSpectator()) continue;
            double d = Math.hypot(p.getX() - c[0], p.getZ() - c[1]);
            if (d > best) {
                best = d;
                quarry = p;
            }
        }
        if (quarry == null) return;
        double want = Math.atan2(quarry.getZ() - c[1], quarry.getX() - c[0]);
        if (Double.isNaN(g.angle)) g.angle = want + Math.PI / 3;
        double turn = Math.IEEEremainder(want - g.angle, 2 * Math.PI), step = PACE / Math.max(edge, 24);
        g.angle += Math.max(-step, Math.min(step, turn));
        // Blows that land this second.
        double hurt = 10 + r.strain() * 0.06;
        for (Object[] reach : List.copyOf(g.reaches)) {
            if ((long) reach[1] > now) continue;
            g.reaches.remove(reach);
            // One whose moment passed while no one was here (they left, or logged out) never lands unwarned.
            if ((long) reach[1] < now - 25) continue;
            Vec3 at = (Vec3) reach[0];
            SceneFx.play(annex, SceneVerb.SHATTER, SceneLook.CHITIN, new Vec3(at.x, at.y + 0.5, at.z), 3f, 10); // was EXPLOSION_EMITTER
            annex.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3f, 0.5f);
            for (ServerPlayer p : here) {
                if (p.isCreative() || p.isSpectator() || p.position().distanceTo(at) > 4.5) continue;
                p.hurt(annex.damageSources().magic(), (float) hurt);
                Vec3 out = new Vec3(p.getX() - c[0], 0, p.getZ() - c[1]).normalize();
                p.setDeltaMovement(out.x * 1.4, 0.5, out.z * 1.4);
                p.hurtMarked = true;
            }
        }
        // A new reach, at whoever is near the fog.
        if (now < g.nextReach || edge < 8) return;
        List<ServerPlayer> near = new ArrayList<>();
        for (ServerPlayer p : here) {
            if (p.isCreative() || p.isSpectator()) continue;
            double d = Math.hypot(p.getX() - c[0], p.getZ() - c[1]);
            if (d < edge && edge - d < REACH) near.add(p);
        }
        if (near.isEmpty()) return;
        ServerPlayer p = near.get(annex.getRandom().nextInt(near.size()));
        Vec3 at = p.position();
        long land = now + TELL;
        g.reaches.add(new Object[]{at, land});
        g.nextReach = now + 140 + annex.getRandom().nextInt(4) * 20;
        AnnexReachPacket msg = new AnnexReachPacket(at.x, at.y, at.z, land);
        for (ServerPlayer q : here) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> q), msg);
        p.displayClientMessage(Component.translatable("annex.relicforge.cataclysm_reach"), true);
        annex.playSound(null, BlockPos.containing(c[0] + Math.cos(g.angle) * edge, at.y, c[1] + Math.sin(g.angle) * edge),
                SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 6f, 0.4f);
    }

    /** The Collapse ended (the region fell, or calmed). */
    static void forget(Breaches.Region r) {
        GIANTS.remove(r.cell);
    }

    static void clearAll() {
        GIANTS.clear();
    }
}
