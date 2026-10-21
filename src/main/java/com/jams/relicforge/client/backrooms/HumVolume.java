package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.CompletableFuture;

/**
 * Accessibility (rf381): scales the Backrooms' hum loops (the fluorescent lights' buzz and room tone, played as each
 * level's biome ambience) by {@link ClientConfig#backroomsHum()}. The biome's loop is wrapped rather than replaced, so its
 * fade in and out still run, and the volume is read every tick, so moving the setting changes a hum already playing.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class HumVolume {
    private HumVolume() {}

    /** {@code relicforge:backrooms.hum} and every level's {@code backrooms.<level>_hum}. */
    static boolean isHum(ResourceLocation id) {
        return RelicForge.MODID.equals(id.getNamespace()) && id.getPath().startsWith("backrooms.") && id.getPath().endsWith("hum");
    }

    @SubscribeEvent
    public static void play(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || sound instanceof Scaled || !isHum(sound.getLocation())) return;
        event.setSound(sound instanceof TickableSoundInstance tickable ? new ScaledTicking(tickable) : new Scaled(sound));
    }

    /** Passes everything through to the original sound except the volume, which the setting scales. */
    static class Scaled implements SoundInstance {
        final SoundInstance inner;

        Scaled(SoundInstance inner) {
            this.inner = inner;
        }

        /** rf473: Overtime makes it louder (never past the setting's share of that) and sags it flat. */
        @Override public float getVolume() { return inner.getVolume() * ClientConfig.backroomsHum() * OvertimeClient.humVolume(); }
        /** Starts even at 0, so turning the setting back up brings an already-running hum back. */
        @Override public boolean canStartSilent() { return true; }

        @Override public ResourceLocation getLocation() { return inner.getLocation(); }
        @Override public WeighedSoundEvents resolve(SoundManager manager) { return inner.resolve(manager); }
        @Override public Sound getSound() { return inner.getSound(); }
        @Override public SoundSource getSource() { return inner.getSource(); }
        @Override public boolean isLooping() { return inner.isLooping(); }
        @Override public boolean isRelative() { return inner.isRelative(); }
        @Override public int getDelay() { return inner.getDelay(); }
        @Override public float getPitch() { return inner.getPitch() * OvertimeClient.humPitch(); }
        @Override public double getX() { return inner.getX(); }
        @Override public double getY() { return inner.getY(); }
        @Override public double getZ() { return inner.getZ(); }
        @Override public Attenuation getAttenuation() { return inner.getAttenuation(); }
        @Override public boolean canPlaySound() { return inner.canPlaySound(); }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
            return inner.getStream(library, sound, looping);
        }
    }

    /** The biome loops tick (to fade); ticking and stopping stay with the original, which the biome handler still holds. */
    static final class ScaledTicking extends Scaled implements TickableSoundInstance {
        ScaledTicking(TickableSoundInstance inner) {
            super(inner);
        }

        @Override public boolean isStopped() { return ((TickableSoundInstance) inner).isStopped(); }
        @Override public void tick() { ((TickableSoundInstance) inner).tick(); }
    }
}
