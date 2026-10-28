package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Behaviour;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps the Blight from juggling you: one thread reels you at a time with a rest after, and once a Blight
 * blow or reel has moved you, the next half second of Blight knockback barely does. Damage still lands.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightShoves {
    private BlightShoves() {}

    /** In persistent data: the game time a Blight blow or reel last moved this creature. */
    private static final String SHOVED = "relicforge_blight_shoved";
    /** In persistent data: until when no thread may catch this creature. */
    private static final String REEL_FREE = "relicforge_blight_reel_free";

    /** Set while a blow lands that must not knock back at all (the REACH limb's strike). */
    private static boolean still;

    /** Whether a thread may catch {@code t} now (not already reeled, nor just let go). */
    public static boolean mayReel(LivingEntity t, long now) {
        return now >= t.getPersistentData().getLong(REEL_FREE);
    }

    /** A thread has {@code t} until {@code ends}: none other may catch it until the grace after. */
    public static void reeling(LivingEntity t, long ends) {
        t.getPersistentData().putLong(REEL_FREE, ends + Behaviour.REEL_GRACE);
    }

    /** {@code t} has just been moved by the Blight. */
    public static void shoved(LivingEntity t, long now) {
        t.getPersistentData().putLong(SHOVED, now);
    }

    /** Runs {@code blow} with no knockback from it. */
    public static void without(Runnable blow) {
        boolean was = still;
        still = true;
        try {
            blow.run();
        } finally {
            still = was;
        }
    }

    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        LivingEntity v = event.getEntity();
        if (v.level().isClientSide) return;
        if (still) {
            event.setCanceled(true);
            return;
        }
        LivingEntity by = v.getLastHurtByMob();
        if (by == null || v.getLastHurtByMobTimestamp() != v.tickCount || !HiveMind.kin(by)) return;
        long now = v.level().getGameTime();
        long last = v.getPersistentData().getLong(SHOVED);
        if (last > 0 && now - last < Behaviour.SHOVE_GRACE) event.setStrength((float) (event.getStrength() * Behaviour.SHOVE_DAMP));
        else shoved(v, now);
    }
}
