package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** While a muted power cue (rf494, a silent piece's property) plays, the sounds it starts are dropped. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientMuffle {
    private static int depth;

    private ClientMuffle() {}

    public static void run(boolean muffled, Runnable r) {
        if (!muffled) {
            r.run();
            return;
        }
        depth++;
        try {
            r.run();
        } finally {
            depth--;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void play(PlaySoundEvent event) {
        if (depth > 0) event.setSound(null);
    }
}
