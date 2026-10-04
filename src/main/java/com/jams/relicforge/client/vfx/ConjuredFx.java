package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.ConjuredItem;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Conjured items glow in the hand: the relic's element wisps off whatever a nearby player holds,
 * brighter as it nears the end of its time. Also keeps the clock the countdown bar reads.
 * No packets needed: the held item's NBT already reaches every client.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ConjuredFx {
    private ConjuredFx() {}

    private static final Map<Long, Fx> LOOKS = new HashMap<>();
    /** Fx holds the level it spawns into; a dimension change swaps the level, so the cache must go. */
    private static net.minecraft.client.multiplayer.ClientLevel lastLevel;
    private static final double RANGE_SQR = 48 * 48;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            LOOKS.clear();
            lastLevel = null;
            return;
        }
        if (mc.level != lastLevel) {
            LOOKS.clear();
            lastLevel = mc.level;
        }
        ConjuredItem.clientTime = mc.level.getGameTime();
        if (mc.isPaused() || mc.player == null) return;
        if (LOOKS.size() > 64) LOOKS.clear();
        for (Player p : mc.level.players()) {
            if (p.distanceToSqr(mc.player) > RANGE_SQR || p.isInvisible()) continue;
            ItemStack held = p.getMainHandItem();
            if (!(held.getItem() instanceof ConjuredItem)) continue;
            RelicGenome g = ConjuredItem.genome(held).orElse(null);
            if (g == null) continue;
            Fx f = LOOKS.computeIfAbsent(g.seed(), k -> new Fx(mc.level, g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()));
            boolean firstPerson = p == mc.player && mc.options.getCameraType() == CameraType.FIRST_PERSON;
            long left = ConjuredItem.expires(held) - ConjuredItem.clientTime;
            boolean fading = left < 60;
            if (!fading && p.tickCount % 2 != 0) continue; // a steady wisp; denser when it's about to go
            Vec3 hand = firstPerson ? viewHand(mc) : bodyHand(p);
            RelicVfx.handGlow(f, hand, p.getDeltaMovement(), firstPerson);
            if (fading && Fx.RANDOM.nextFloat() < 0.4f) WorldFx.flash(hand, firstPerson ? 0.15f : 0.3f, f.highlight(), 3);
        }
    }

    private static Vec3 bodyHand(Player p) {
        double yaw = Math.toRadians(p.yBodyRot);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        double side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float swing = p.getAttackAnim(0);
        return p.position().add(0, p.getBbHeight() * 0.5, 0).add(forward.scale(0.3 + swing * 0.5)).add(right.scale(0.36 * side));
    }

    private static Vec3 viewHand(Minecraft mc) {
        var cam = mc.gameRenderer.getMainCamera();
        Vector3f look = cam.getLookVector(), up = cam.getUpVector(), left = cam.getLeftVector();
        boolean rightHanded = mc.options.mainHand().get() == HumanoidArm.RIGHT;
        return cam.getPosition().add(look.x() * 0.7, look.y() * 0.7, look.z() * 0.7)
                .add(left.x() * (rightHanded ? -0.35 : 0.35), left.y() * (rightHanded ? -0.35 : 0.35), left.z() * (rightHanded ? -0.35 : 0.35))
                .add(up.x() * -0.2, up.y() * -0.2, up.z() * -0.2);
    }
}
