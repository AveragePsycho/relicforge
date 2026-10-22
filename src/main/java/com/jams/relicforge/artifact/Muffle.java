package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A silent piece's property going off (rf494, PropertyMode.SILENT): while {@link #run} runs it, the server's sounds are
 * dropped (all but creatures' own hurt and death cries) and the power cues it sends are marked muted for the client
 * (VfxPacket.muted, client.vfx.ClientMuffle), so the visuals still show. Server thread only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Muffle {
    private static int depth;

    private Muffle() {}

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

    public static boolean active() {
        return depth > 0;
    }

    @SubscribeEvent
    public static void onSound(PlayLevelSoundEvent event) {
        if (depth <= 0 || event.getLevel().isClientSide) return;
        SoundSource s = event.getSource();
        if (s == SoundSource.HOSTILE || s == SoundSource.NEUTRAL) return;
        event.setCanceled(true);
    }
}
