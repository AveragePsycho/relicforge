package com.jams.relicforge.client.archivist.prelude;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The prelude's one sound (rf418, design 3.3): once in a long while, in the overworld, far overhead, a page turning,
 * a little more often as the journal surfaces. (The knocking on the dome is the sky's.)
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PreludeAmbience {
    private PreludeAmbience() {}

    /** Chance per second at the first entry (about once an hour) and at the last (about every ten minutes). */
    static final double FIRST = 1 / 3600.0, LAST = 1 / 600.0;

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused() || mc.level.getGameTime() % 20 != 0) return;
        if (ArchivistClient.stage() != Stage.PRELUDE || mc.level.dimension() != Level.OVERWORLD) return;
        double t = ArchivistClient.corruption01();
        if (mc.level.random.nextDouble() >= FIRST + (LAST - FIRST) * t) return;
        double x = mc.player.getX() + (mc.level.random.nextDouble() - 0.5) * 64, z = mc.player.getZ() + (mc.level.random.nextDouble() - 0.5) * 64;
        mc.getSoundManager().play(new SimpleSoundInstance(ArchivistSounds.PAGES, SoundSource.AMBIENT, 4f, 0.35f + 0.1f * (float) t,
                mc.level.random, x, mc.player.getY() + 48, z));
    }
}
