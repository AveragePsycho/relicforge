package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.sound.StereoSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.CompletableFuture;

/**
 * rf477: stereo samples played out in the world (a wind power's elytra rush, a portal hum, a bubble column) fade
 * with distance like any other sound. OpenAL never fades a stereo source, so these were heard at full volume
 * by everyone in range, as if global ({@link StereoSounds}). Only placed sounds are touched: ones on the listener
 * (relative, or without attenuation, as UI and the elytra on yourself play) are left alone.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class StereoFalloff {
    private StereoFalloff() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void play(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || sound instanceof Faded || sound.isRelative() || sound.getAttenuation() != SoundInstance.Attenuation.LINEAR) return;
        WeighedSoundEvents events = sound.resolve(Minecraft.getInstance().getSoundManager());
        Sound sample = sound.getSound();
        if (events == null || sample == null || !StereoSounds.isStereo(sample.getLocation().toString())) return;
        event.setSound(sound instanceof TickableSoundInstance tickable ? new FadedTicking(tickable) : new Faded(sound));
    }

    /** Passes everything through to the original sound except the volume, faded by the listener's distance. */
    static class Faded implements SoundInstance {
        final SoundInstance inner;

        Faded(SoundInstance inner) {
            this.inner = inner;
        }

        @Override public float getVolume() {
            float volume = inner.getVolume();
            Sound sample = inner.getSound();
            Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double distance = ear.distanceTo(new Vec3(inner.getX(), inner.getY(), inner.getZ()));
            return volume * StereoSounds.gain(distance, volume, sample == null ? 16 : sample.getAttenuationDistance());
        }

        @Override public ResourceLocation getLocation() { return inner.getLocation(); }
        @Override public WeighedSoundEvents resolve(SoundManager manager) { return inner.resolve(manager); }
        @Override public Sound getSound() { return inner.getSound(); }
        @Override public SoundSource getSource() { return inner.getSource(); }
        @Override public boolean isLooping() { return inner.isLooping(); }
        @Override public boolean isRelative() { return inner.isRelative(); }
        @Override public int getDelay() { return inner.getDelay(); }
        @Override public float getPitch() { return inner.getPitch(); }
        @Override public double getX() { return inner.getX(); }
        @Override public double getY() { return inner.getY(); }
        @Override public double getZ() { return inner.getZ(); }
        @Override public Attenuation getAttenuation() { return inner.getAttenuation(); }
        @Override public boolean canStartSilent() { return inner.canStartSilent(); }
        @Override public boolean canPlaySound() { return inner.canPlaySound(); }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
            return inner.getStream(library, sound, looping);
        }
    }

    /** A moving or looping sound: the volume is read again every tick, so it swells and fades as it passes. */
    static final class FadedTicking extends Faded implements TickableSoundInstance {
        FadedTicking(TickableSoundInstance inner) {
            super(inner);
        }

        @Override public boolean isStopped() { return ((TickableSoundInstance) inner).isStopped(); }
        @Override public void tick() { ((TickableSoundInstance) inner).tick(); }
    }
}
