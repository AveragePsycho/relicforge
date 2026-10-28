package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A Muffle rune carved beside a module's own on its keystone (Jams 2026-10-28): nothing the module plays is heard, from
 * the server or drawn here, anywhere in the box it fills ({@link ClientInscriptions#muffled}). Creatures and players
 * standing in it are still heard.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class MuffledWorks {
    private MuffledWorks() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void play(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || sound.isRelative()) return;
        SoundSource source = sound.getSource();
        if (source != SoundSource.BLOCKS && source != SoundSource.AMBIENT && source != SoundSource.MASTER && source != SoundSource.RECORDS) return;
        if (ClientInscriptions.muffled(sound.getX(), sound.getY(), sound.getZ())) event.setSound(null);
    }
}
