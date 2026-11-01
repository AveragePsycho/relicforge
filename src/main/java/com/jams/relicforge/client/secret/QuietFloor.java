package com.jams.relicforge.client.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.CompletableFuture;

/**
 * Strange side OP2f, the Quiet floor: on an Off-Plan floor with the QUIET mutation every sound but footsteps comes
 * through at a fifth of its volume, so your own steps are the loudest thing there. No word of it anywhere; the server
 * says which floor is quiet ({@code network.QuietFloorPacket}) as you move between them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class QuietFloor {
    private QuietFloor() {}

    static final float MUFFLE = 0.2f;
    private static boolean quiet;

    public static void set(boolean q) {
        quiet = q;
    }

    static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return quiet && mc.level != null && mc.level.dimension().equals(BackroomsLevels.OFF_PLAN.key());
    }

    /** Footsteps, menus and music pass; everything else is muffled. */
    static boolean muffles(SoundInstance s) {
        if (s.getSource() == SoundSource.MASTER || s.getSource() == SoundSource.MUSIC) return false;
        String path = s.getLocation().getPath();
        return !path.endsWith(".step") && !path.startsWith("ui.");
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void play(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || sound instanceof Muffled || !active() || !muffles(sound)) return;
        event.setSound(sound instanceof TickableSoundInstance t ? new MuffledTicking(t) : new Muffled(sound));
    }

    static class Muffled implements SoundInstance {
        final SoundInstance inner;

        Muffled(SoundInstance inner) {
            this.inner = inner;
        }

        @Override public float getVolume() { return inner.getVolume() * MUFFLE; }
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
        @Override public boolean canPlaySound() { return inner.canPlaySound(); }
        @Override public boolean canStartSilent() { return inner.canStartSilent(); }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
            return inner.getStream(library, sound, looping);
        }
    }

    static final class MuffledTicking extends Muffled implements TickableSoundInstance {
        MuffledTicking(TickableSoundInstance inner) {
            super(inner);
        }

        @Override public boolean isStopped() { return ((TickableSoundInstance) inner).isStopped(); }
        @Override public void tick() { ((TickableSoundInstance) inner).tick(); }
    }
}
