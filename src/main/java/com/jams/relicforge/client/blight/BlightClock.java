package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Rot;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Blight's one beat on this client (rf212): every lit thing of it, its blocks' animated glows (pipes, grilles,
 * veins) and its creatures (their light, their steps, Tenders, Hegemons), swells on the same count.
 *
 * <p>Animated block textures can't be told the level's time: they count client ticks from when the textures were
 * loaded, whenever a level is open. So this counts the same way (reset when resources reload) and the creatures beat
 * on it too, rather than on the level's time; 40 ticks a beat ({@link Rot#BEAT}), 20 frames of 2 ticks in the
 * textures (tools/gen_blight_blocks.py).
 */
public final class BlightClock {
    private BlightClock() {}

    private static long ticks;

    /** Client ticks counted the way the block atlas counts its animation. */
    public static long ticks() {
        return ticks;
    }

    /** The beat now, 0 to 1 (Rot.beat's swell). */
    public static double beat(float partial) {
        return Rot.beat(ticks, partial, 0, Rot.BEAT);
    }

    /** Where in the beat it is now, 0 to 1 (0 at the start of the swell). */
    public static double phase(float partial) {
        return ((ticks + partial) % Rot.BEAT) / Rot.BEAT;
    }

    /** This clock less the level's time: add it to a level tick to put that tick on the beat. */
    public static long offset() {
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : ticks - level.getGameTime();
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class Ticks {
        private Ticks() {}

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            // Minecraft.tick: the atlas animations advance whenever a level is open, paused or not.
            if (event.phase == TickEvent.Phase.START && Minecraft.getInstance().level != null) ticks++;
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Reload {
        private Reload() {}

        @SubscribeEvent
        public static void onRegister(RegisterClientReloadListenersEvent event) {
            // The atlas restarts its animations on a reload.
            event.registerReloadListener((ResourceManagerReloadListener) rm -> ticks = 0);
        }
    }
}
