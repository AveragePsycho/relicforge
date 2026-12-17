package com.jams.relicforge.client.horde;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.crowd.CrowdRenderer;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.horde.HordeWire;
import com.jams.relicforge.network.HordePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The flow-tier horde on the client (outbreak brief B): agents from {@link HordePacket} snapshots, kept in
 * {@link CrowdRenderer#FRAME}'s {@code CrowdBodies} (horde rework W2) and drawn there from their baked bodies. What
 * is left here: taking packets in, the melee pick on crowd agents, and the hand-over to a promoted Bloomed entity
 * (until W4 removes swapping).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class HordeClient {
    private HordeClient() {}

    static {
        // A Bloomed made from a crowd figure takes its place: the figure goes as the body's first tick comes.
        com.jams.relicforge.entity.BloomedFacsimile.clientClaim = id -> {
            CrowdBodies b = CrowdRenderer.FRAME.bodies;
            int s = b.slot(id);
            if (s < 0) return null;
            ClientLevel level = Minecraft.getInstance().level;
            float now = level == null ? 0 : level.getGameTime() + Minecraft.getInstance().getFrameTime();
            b.play(s, now);
            float yaw = b.pyaw[s];
            // L6: hand the body the figure's stride and arms as drawn this frame, so it carries on from them.
            double stride = b.pstride[s];
            double moving = b.pmoving[s];
            com.jams.relicforge.entity.BloomedFacsimile.Handoff h = new com.jams.relicforge.entity.BloomedFacsimile.Handoff(
                    (float) (Math.toDegrees(yaw) - 90.0),   // crowd facing is atan2(z, x); an entity's yaw faces (-sin, cos)
                    (float) ((stride * HordeClient.STRIDE) % (Math.PI * 2)), raise(b.state[s], b.act[s], moving), (float) moving);
            b.remove(s);
            return h;
        };
    }

    /** Leg swing per block walked the entity's hand-over expects (sin(stride * STRIDE)). */
    private static final double STRIDE = 1.6;

    /** The arms' lift, 0 hanging to 1 straight out, as the hand-over expects it. */
    private static float raise(byte state, byte act, double moving) {
        boolean chase = state == com.jams.relicforge.core.horde.Horde.CHASE;
        boolean sleeper = state == com.jams.relicforge.core.horde.Horde.REST;
        boolean lean = !chase && act == com.jams.relicforge.core.horde.IdleLife.LEAN && moving < 0.3;
        return chase ? 1f : lean || sleeper ? 0.05f : 0.15f + 0.45f * (float) moving;
    }

    public static int count() {
        return CrowdRenderer.FRAME.bodies.n;
    }

    public static void receive(HordePacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        float pt = Minecraft.getInstance().getFrameTime();
        CrowdBodies b = CrowdRenderer.FRAME.bodies;
        for (int id : msg.gone()) CrowdRenderer.FRAME.gone(id, now + pt);
        CrowdRenderer.tint(msg.tint());
        HordeWire.Snapshot s = HordeWire.read(msg.snapshot());
        b.clock(s.tick, now + pt);
        Vec3 me = Minecraft.getInstance().player == null ? Vec3.ZERO : Minecraft.getInstance().player.position();
        for (int k = 0; k < s.n; k++) {
            int slot = b.slot(s.id[k]);
            if (slot < 0) {
                // No fade in: new bodies appear out of sight, or on the spot of the far figure they take over from.
                boolean near = Math.hypot(s.x[k] - me.x, s.z[k] - me.z) < HordeWire.NEAR;
                slot = b.add(s.id[k], (near ? HordeWire.NEAR_EVERY : HordeWire.FAR_EVERY) + 1.5f);
            }
            // Back in the snapshot after a gone (a fold and back): it is live again.
            b.goneAt[slot] = CrowdBodies.NEVER;
            b.sample(slot, s.tick, s.x[k], s.y[k], s.z[k], s.yaw[k]);   // the server's facing is already turned smoothly
            if (s.hasSeed[k] && (!b.hasSeed[slot] || b.seed[slot] != s.seed[k])) {
                b.seed[slot] = s.seed[k];
                b.hasSeed[slot] = true;
                b.body[slot] = null;   // baked again for the new seed
                b.main[slot] = -1;
            }
            b.state[slot] = s.state[k];
            b.act[slot] = s.act[k];
            b.seenAt[slot] = now;
            int lost = s.lost[k] & 0xFF;
            if (lost != b.lost[slot]) {   // W5: its lost parts changed (or a late viewer's first sight of a wounded body)
                b.lost[slot] = lost;
                com.jams.relicforge.core.horde.AgentEvents.CLIENT.add(s.id[k], com.jams.relicforge.core.horde.AgentEvents.LOST, lost, s.tick);
            }
        }
    }

    /**
     * A melee swing that hits no entity: the nearest crowd figure on the crosshair within reach (and before any block)
     * is struck on the server (HordeStrikePacket), which lands the blow where the crosshair meets it (W5). Figures are tested where
     * they were drawn this frame, in their own body's box.
     */
    @SubscribeEvent
    public static void attack(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        CrowdBodies b = CrowdRenderer.FRAME.bodies;
        if (!event.isAttack() || b.n == 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY) return;
        Vec3 eye = mc.player.getEyePosition(mc.getFrameTime()), look = mc.player.getViewVector(mc.getFrameTime());
        double reach = mc.gameMode.getPickRange();
        if (mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK)
            reach = Math.min(reach, mc.hitResult.getLocation().distanceTo(eye));
        Vec3 end = eye.add(look.scale(reach));
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < b.n; i++) {
            if (b.hn[i] == 0 || !Float.isNaN(b.goneAt[i]) || !Float.isNaN(b.dieAt[i])) continue;
            double x = b.px[i], y = b.py[i], z = b.pz[i];
            if ((x - eye.x) * (x - eye.x) + (z - eye.z) * (z - eye.z) > (reach + 1) * (reach + 1)) continue;
            com.jams.relicforge.core.bake.BakedBody body = b.body[i];
            double hw = body == null ? 0.4 : Math.max(0.3, body.width * 0.5), h = body == null ? 1.9 : Math.max(1, body.height);
            var hit = new net.minecraft.world.phys.AABB(x - hw, y, z - hw, x + hw, y + h, z + hw).clip(eye, end);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestD) { bestD = d; best = b.id[i]; }
        }
        if (best != 0) com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.HordeStrikePacket(best));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) CrowdRenderer.FRAME.clear();
    }
}
