package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.InfusionPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Glowing hands for players (and relic-bearing mobs) whose touch relic is charged. Third person: both hands, found from
 * the body's facing. First person (your own hands): placed where the view model's hands sit, so
 * you see your fists burning, dripping or crackling as you swing.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class InfusionFx {
    private InfusionFx() {}

    private static final Map<Integer, Fx> INFUSED = new HashMap<>();

    public static void apply(InfusionPacket msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (msg.active()) INFUSED.put(msg.entityId(), new Fx(level, msg.seed(), msg.elements(), msg.delivery(), msg.rarity()));
        else INFUSED.remove(msg.entityId());
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) INFUSED.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || INFUSED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        Iterator<Map.Entry<Integer, Fx>> it = INFUSED.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Entity e = mc.level.getEntity(entry.getKey());
            // Gone, dead or out of range: forget it. Watching it again resends its state (StartTracking).
            if (!(e instanceof LivingEntity player) || !player.isAlive()) {
                it.remove();
                continue;
            }
            Fx f = entry.getValue();
            boolean firstPerson = player == mc.player && mc.options.getCameraType() == CameraType.FIRST_PERSON;
            Vec3 velocity = player.getDeltaMovement();
            for (Vec3 hand : firstPerson ? viewHands(mc) : bodyHands(player)) {
                RelicVfx.handGlow(f, hand, velocity, firstPerson);
                WorldFx.flash(hand, firstPerson ? 0.16f : 0.28f, f.primary(), 3);
            }
        }
    }

    /** Both hands at the sides of a standing (or swinging) player. */
    private static Vec3[] bodyHands(LivingEntity p) {
        double yaw = Math.toRadians(p.yBodyRot);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        double height = p.getBbHeight() * (p.isCrouching() ? 0.45 : 0.42);
        Vec3 base = p.position().add(0, height, 0).add(forward.scale(0.12));
        // Swinging pushes the main hand forward.
        float swing = p.getAttackAnim(0);
        double mainSide = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 main = base.add(right.scale(0.36 * mainSide)).add(forward.scale(swing * 0.5)).add(0, swing * 0.3, 0);
        Vec3 off = base.add(right.scale(-0.36 * mainSide));
        return new Vec3[]{main, off};
    }

    /** Where the first-person hands appear: low at the bottom corners of the view. */
    private static Vec3[] viewHands(Minecraft mc) {
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 eye = cam.getPosition();
        Vector3f look = cam.getLookVector(), up = cam.getUpVector(), left = cam.getLeftVector();
        Vec3 l = new Vec3(look.x(), look.y(), look.z()), u = new Vec3(up.x(), up.y(), up.z()), lf = new Vec3(left.x(), left.y(), left.z());
        boolean rightHanded = mc.options.mainHand().get() == HumanoidArm.RIGHT;
        Vec3 main = eye.add(l.scale(0.6)).add(lf.scale(rightHanded ? -0.32 : 0.32)).add(u.scale(-0.3));
        Vec3 off = eye.add(l.scale(0.6)).add(lf.scale(rightHanded ? 0.32 : -0.32)).add(u.scale(-0.3));
        return new Vec3[]{main, off};
    }
}
