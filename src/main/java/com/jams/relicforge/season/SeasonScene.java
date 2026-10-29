package com.jams.relicforge.season;

import com.jams.relicforge.juice.Juice;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * What a player sees when a season turns over them (design: "What a wiped player sees"): the Core gives its relics up
 * as ash round them, a page turns, and the season's name is the banner. Nothing is said in chat (Jams's rule).
 */
final class SeasonScene {
    private SeasonScene() {}

    static void play(ServerPlayer p, SeasonData d) {
        var level = p.serverLevel();
        level.sendParticles(ParticleTypes.WHITE_ASH, p.getX(), p.getY() + 1.1, p.getZ(), 120, 0.6, 0.9, 0.6, 0.02);
        level.sendParticles(ParticleTypes.ASH, p.getX(), p.getY() + 1.1, p.getZ(), 60, 0.5, 0.8, 0.5, 0.01);
        level.sendParticles(ParticleTypes.SOUL, p.getX(), p.getY() + 0.4, p.getZ(), 12, 0.4, 0.2, 0.4, 0.03);
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.6f);
        p.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8f, 0.5f);
        p.playNotifySound(SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.9f, 0.7f);
        Juice.banner(p, Component.literal(d.name()), Component.translatable("season.relicforge.turn.line"), 0xB9AE96, null);
    }
}
