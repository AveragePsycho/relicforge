package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A silent piece's property going off (rf494, PropertyMode.SILENT): while {@link #run} runs it, the server's sounds are
 * dropped (all but creatures' own hurt and death cries) and the power cues it sends are marked muted for the client
 * (VfxPacket.muted, client.vfx.ClientMuffle), so the visuals still show. Server thread only. A relic set silent in the
 * radial menu (SpatialCore.cycleQuiet) runs the same way: its reactive firing, its boon's rules, and every cue sent in
 * its colours.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Muffle {
    private static int depth;
    /** Every Spatial Core, for {@link #silentSeed}. */
    private static final java.util.Set<com.jams.relicforge.spatial.SpatialCore> CORES =
            java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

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

    public static void watch(com.jams.relicforge.spatial.SpatialCore core) {
        CORES.add(core);
    }

    /**
     * Whether the relic with this seed sits in a silent seat (rf494): its power cues go out muted (VfxPacket), even ones
     * sent ticks after it went off, and its gear-rule style effects run muffled.
     */
    public static boolean silentSeed(long seed) {
        synchronized (CORES) {
            for (com.jams.relicforge.spatial.SpatialCore c : CORES) if (c.silentSeed(seed)) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onSound(PlayLevelSoundEvent event) {
        if (depth <= 0 || event.getLevel().isClientSide) return;
        SoundSource s = event.getSource();
        if (s == SoundSource.HOSTILE || s == SoundSource.NEUTRAL) return;
        event.setCanceled(true);
    }
}
