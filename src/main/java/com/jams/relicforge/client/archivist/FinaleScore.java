package com.jams.relicforge.client.archivist;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Polish P6: the finale's own music over the overworld. While the sky is open for Act 1 (the Peel) the overworld plays
 * {@code music.archivist_peel}; in Act 3 (the Return) it plays {@code music.archivist_return}. Vanilla's C418 is held off
 * meanwhile. Act 2 (the dark between) and inside the Archivist (the witness) play theirs from their biomes. Tracks are
 * open-licence (tools/music_sources.json); each play is followed by a short rest, and a track fades out when its act ends.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class FinaleScore {
    private FinaleScore() {}

    static final SoundEvent PEEL = SoundEvent.createVariableRangeEvent(RelicForge.id("music.archivist_peel"));
    static final SoundEvent RETURN = SoundEvent.createVariableRangeEvent(RelicForge.id("music.archivist_return"));

    /** Ticks of quiet between plays, so the act's track doesn't wall-to-wall. */
    static final int REST = 20 * 40;

    private static Track playing;
    private static int rest;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            playing = null;
            rest = 0;
            return;
        }
        SoundEvent want = want(mc);
        if (want == null) {
            if (playing != null) playing.ending = true;
            return;
        }
        // The act owns the overworld's music while it runs.
        mc.getMusicManager().stopPlaying();
        if (playing != null && !playing.isStopped()) {
            if (playing.getLocation().equals(want.getLocation())) return;
            playing.ending = true; // an act changed under it: fade this one, the next starts after the rest
            return;
        }
        if (playing != null) {
            playing = null;
            rest = REST;
        }
        if (rest > 0) {
            rest--;
            return;
        }
        playing = new Track(want);
        mc.getSoundManager().play(playing);
    }

    static SoundEvent want(Minecraft mc) {
        if (mc.level.dimension() != Level.OVERWORLD) return null;
        Stage s = ArchivistClient.stage();
        if (s == Stage.OPENING) return PEEL;
        if (s == Stage.RETURN) return RETURN;
        return null;
    }

    static final class Track extends AbstractTickableSoundInstance {
        boolean ending;

        Track(SoundEvent e) {
            super(e, SoundSource.MUSIC, RandomSource.create());
            looping = false;
            delay = 0;
            volume = 1f;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public void tick() {
            if (!ending) return;
            volume -= 0.01f; // about five seconds out
            if (volume <= 0) stop();
        }
    }
}
