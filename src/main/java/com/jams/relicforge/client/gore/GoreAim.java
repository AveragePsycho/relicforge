package com.jams.relicforge.client.gore;

import com.jams.relicforge.gore.LimbAim;
import com.jams.relicforge.network.AimLimbPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * The crosshair hits what it's on (Jams 2026-12-11, "posed boxes + precise aiming"). Right after the game picks what
 * the crosshair is on (GameRenderer.pick, GoreAimMixin), the pick is made again for creatures with a body plan:
 * against their limbs as drawn (gore.LimbAim), so the empty corners of a box are air and a zombie's reaching arms
 * can be struck. Everything else is picked by its box, as before. The limb under the crosshair goes to the server
 * when it changes (AimLimbPacket), so a blow lands on that limb.
 */
public final class GoreAim {
    private GoreAim() {}

    private static int sentEntity = -1, sentLimb = -1;

    public static void afterPick(float partial) {
        Minecraft mc = Minecraft.getInstance();
        Entity cam = mc.getCameraEntity();
        LocalPlayer player = mc.player;
        if (cam == null || player == null || mc.level == null || mc.gameMode == null) return;
        double entityReach = player.getEntityReach(), blockReach = player.getBlockReach();
        Vec3 eye = cam.getEyePosition(partial), look = cam.getViewVector(partial);
        Vec3 end = eye.add(look.scale(entityReach));
        HitResult block = cam.pick(blockReach, partial, false);
        double blockDist = block.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : block.getLocation().distanceTo(eye);
        AABB area = cam.getBoundingBox().expandTowards(look.scale(entityReach)).inflate(2);
        Entity best = null;
        double bestD = Math.min(entityReach, blockDist);
        int bestLimb = -1;
        boolean judged = false;
        int[] limb = {-1};
        for (Entity e : mc.level.getEntities(cam, area, x -> !x.isSpectator() && x.isPickable())) {
            if (e.getRootVehicle() == cam.getRootVehicle() && !e.canRiderInteract()) continue;
            double d = LimbAim.NOT_MINE;
            if (e instanceof LivingEntity le) {
                limb[0] = -1;
                d = LimbAim.hit(le, eye, look, limb, partial);
            }
            if (d == LimbAim.NOT_MINE) {
                AABB box = e.getBoundingBox().inflate(e.getPickRadius());
                if (box.contains(eye)) d = 0;
                else {
                    Optional<Vec3> at = box.clip(eye, end);
                    if (at.isEmpty()) continue;
                    d = at.get().distanceTo(eye);
                }
                limb[0] = -1;
            } else {
                judged = true;
                if (d < 0) continue;
            }
            if (d < bestD) {
                bestD = d;
                best = e;
                bestLimb = limb[0];
            }
        }
        // Nothing with a plan along the line: the game's own pick stands.
        if (!judged && !(mc.hitResult instanceof EntityHitResult eh && eh.getEntity() instanceof LivingEntity le && LimbAim.hit(le, eye, look, null) != LimbAim.NOT_MINE)) {
            send(mc.hitResult instanceof EntityHitResult eh2 ? eh2.getEntity().getId() : -1, -1);
            return;
        }
        if (best != null) {
            mc.hitResult = new EntityHitResult(best, eye.add(look.scale(bestD)));
            mc.crosshairPickEntity = best;
            send(best.getId(), bestLimb);
        } else {
            mc.hitResult = block;
            mc.crosshairPickEntity = null;
            send(-1, -1);
        }
    }

    private static void send(int entity, int limb) {
        if (entity == sentEntity && limb == sentLimb) return;
        sentEntity = entity;
        sentLimb = limb;
        if (Minecraft.getInstance().getConnection() == null) return;
        ModNetwork.CHANNEL.sendToServer(new AimLimbPacket(entity, limb));
    }
}
