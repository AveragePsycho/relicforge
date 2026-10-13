package com.jams.relicforge.entity;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What other mobs may set on a Facsimile:
 * <ul>
 *   <li>A mimic sitting in its disguise is a block to them: an iron golem or a wolf doesn't walk up to the
 *       "barrel" and give it away. Once it's out (or unfolding), it's fair game.</li>
 *   <li>A player's thrall is not a monster to the village's golems, unless it hit them first.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FacsimileTargets {
    private FacsimileTargets() {}

    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        LivingEntity next = event.getNewTarget();
        if (next == null || !(event.getEntity() instanceof Mob mob)) return;
        if (next instanceof MimicFacsimile m && m.disguised() && mob.getLastHurtByMob() != m) {
            event.setCanceled(true);
            return;
        }
        if (mob instanceof AbstractGolem && next instanceof Facsimile f && f.isThrall() && mob.getLastHurtByMob() != f) {
            event.setCanceled(true);
        }
    }
}
