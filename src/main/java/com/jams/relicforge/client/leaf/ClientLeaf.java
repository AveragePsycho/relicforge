package com.jams.relicforge.client.leaf;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientStats;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.shape.ShapeRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * New Leaf on your own client (players move themselves): a Feral walker with no weapon or tool in hand climbs whatever wall they walk
 * into, the way Metamorph's clingers do, regripping now and then, and hangs on, sliding, while sneaking.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientLeaf {
    private ClientLeaf() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !Path.FERAL.id().equals(ClientStats.path) || !com.jams.relicforge.leaf.LeafPaths.bareHanded(p) || !p.horizontalCollision) return;
        if (p.getAbilities().flying || p.isFallFlying() || p.isInWater() || p.isInLava() || p.isPassenger() || p.onClimbable()
                || p.hasEffect(MobEffects.LEVITATION)) return;
        Vec3 v = p.getDeltaMovement();
        if (p.zza > 0 && !p.isCrouching()) {
            boolean regrip = p.tickCount % ShapeRules.REGRIP_EVERY == 0;
            p.setDeltaMovement(v.x, regrip ? -0.1 : ShapeRules.CLIMB_SPEED, v.z);
            p.resetFallDistance();
        } else if (p.isCrouching() && !p.onGround()) {
            p.setDeltaMovement(v.x, Math.max(v.y, ShapeRules.CLING_SLIDE), v.z);
            p.resetFallDistance();
        }
    }
}
