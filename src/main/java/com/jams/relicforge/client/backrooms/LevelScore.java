package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.LevelMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Polish P6: a Backrooms level's music isn't in your ears, it's somewhere in the level. When the music manager starts a
 * level's track (its biome's {@code effects.music}, on the biome's own delays), the play is swapped for one placed at a
 * spot 18-36 blocks off on your floor: walk towards it and it swells, walk away and it's lost behind you, and solid
 * blocks between you and it take it down further. The files are mono and already carry the level's own treatment (the
 * PA horn, the gramophone down the hall, the pipes: tools/gen_open_music.py ROOMS), so the game can place them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class LevelScore {
    private LevelScore() {}

    static final double NEAR = 18, FAR = 36;
    /** Past this the spot is out of earshot (sounds.json attenuation_distance 64): the track stops. */
    static final double GONE = 72;
    /** What a wall between you and the spot leaves of it. */
    static final float THROUGH_WALL = 0.5f;

    static boolean placed(ResourceLocation id) {
        return id.getNamespace().equals(RelicForge.MODID) && LevelMusic.PLACED.contains(id.getPath());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void play(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || sound instanceof Placed || sound.getSource() != SoundSource.MUSIC || !placed(sound.getLocation())) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        RandomSource r = mc.level.random;
        double yaw = r.nextDouble() * Math.PI * 2, d = Mth.lerp(r.nextDouble(), NEAR, FAR);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 spot = new Vec3(eye.x + Math.cos(yaw) * d, eye.y + r.nextDouble() * 2 - 0.5, eye.z + Math.sin(yaw) * d);
        event.setSound(new Placed(SoundEvent.createVariableRangeEvent(sound.getLocation()), spot, mc.level.dimension()));
    }

    static final class Placed extends AbstractTickableSoundInstance {
        final ResourceKey<Level> level;
        float wall = 1f;
        int age;

        Placed(SoundEvent e, Vec3 at, ResourceKey<Level> level) {
            super(e, SoundSource.MUSIC, RandomSource.create());
            this.level = level;
            x = at.x;
            y = at.y;
            z = at.z;
            looping = false;
            delay = 0;
            volume = 1f;
            relative = false;
            attenuation = SoundInstance.Attenuation.LINEAR;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || !mc.level.dimension().equals(level)) {
                stop();
                return;
            }
            Vec3 eye = mc.player.getEyePosition(), at = new Vec3(x, y, z);
            if (eye.distanceToSqr(at) > GONE * GONE) {
                stop();
                return;
            }
            if (age++ % 10 == 0) {
                HitResult hit = mc.level.clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
                wall = hit.getType() == HitResult.Type.MISS ? 1f : THROUGH_WALL;
            }
            volume += (wall - volume) * 0.08f; // ease, so a doorway opens the sound up rather than switching it
        }
    }
}
