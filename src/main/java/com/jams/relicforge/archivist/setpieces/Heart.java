package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.research.ResearchData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The Heart (Act 3, the finale): at its centre, where the sun was, the Blight's root, the sample grown into a Heart the
 * size of a keep, hanging over a floor of light at the top ring's middle. Every anchor still uncut beyond the wall
 * feeds it. Break it down to a quarter and the Recall (W6) goes off by itself: every Finding the server's players were
 * ever paid, given back to it, reminding it what it is. Strong enough (10) and that ends it; weaker, it strips most of
 * the Blight and a last stand follows. Broken, and the Blight comes off it all at once ({@link SetPieces#finish}).
 */
final class Heart {
    private Heart() {}

    /** The floor of light under it, how far over the floor it hangs, and how often it lashes out (ticks). */
    static final int FLOOR_R = 12, OVER = 3, LASH_EVERY = 60;
    static final double LASH_RANGE = 48;

    static void start(ServerLevel level, ReturnData d) {
        d.recalled = false;
        d.recallStrength = 0;
        d.setDirty();
    }

    static int floorY(ReturnData d) {
        return d.ringY + (ReturnRules.RINGS - 1) * ReturnRules.RING_GAP;
    }

    static void tick(ServerLevel level, ReturnData d) {
        if (d.ringY == 0) d.ringY = Wheels.baseY(level); // jumped straight here by a test command
        ArchivistState s = ArchivistState.of(level.getServer());
        int cx = s.tearX(), cz = s.tearZ(), y = floorY(d);
        if (!Ground.loaded(level, cx, cz)) return;
        ArchivistPart heart = SetPieces.part(level, ArchivistPart.HEART, 0);
        if (heart == null) {
            if (d.clock % 20 != 0) return;
            floor(level, cx, y, cz);
            int left = ArchivistState.ANCHORS - s.anchorsCutCount();
            heart = SetPieces.spawn(level, ArchivistPart.HEART, 0, ReturnRules.heartHealth(SetPieces.online(level), left), cx + 0.5, y + OVER, cz + 0.5);
            heart.setVulnerable(true);
            level.playSound(null, cx, y, cz, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 10f, 0.4f);
        }
        if (d.clock % 20 == 0 && heart.distanceToSqr(cx + 0.5, y + OVER, cz + 0.5) > 4) heart.teleportTo(cx + 0.5, y + OVER, cz + 0.5);
        Wheels.column(level, d.clock, cx, y, cz, FLOOR_R - 1.5, Component.translatable("archivist.relicforge.return.heart_on"));
        if (d.clock % ReturnRules.BEAT == 0) level.playSound(null, heart.getX(), heart.getY(), heart.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 8f, 0.5f);
        if (d.clock % LASH_EVERY == 0) lash(level, heart);
        if (!d.recalled && heart.getHealth() <= heart.getMaxHealth() * ReturnRules.RECALL_AT) recall(level, d, heart);
    }

    /** The disc of light it hangs over, so you can stand under it and strike. */
    static void floor(ServerLevel level, int cx, int y, int cz) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -FLOOR_R; dx <= FLOOR_R; dx++) {
            for (int dz = -FLOOR_R; dz <= FLOOR_R; dz++) {
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r > FLOOR_R) continue;
                p.set(cx + dx, y, cz + dz);
                if (!level.getBlockState(p).isAir()) continue;
                FightBlocks.set(level, p, r > FLOOR_R - 1 ? Blocks.GOLD_BLOCK.defaultBlockState()
                        : (dx + dz) % 4 == 0 ? Blocks.SEA_LANTERN.defaultBlockState() : Blocks.CALCITE.defaultBlockState());
            }
        }
    }

    /** It lashes out at everyone near: lattice spat along a line of light. */
    static void lash(ServerLevel level, ArchivistPart heart) {
        Vec3 c = heart.position().add(0, heart.getBbHeight() / 2, 0);
        for (ServerPlayer p : SetPieces.here(level)) {
            if (p.isCreative() || p.distanceToSqr(c) > LASH_RANGE * LASH_RANGE) continue;
            Vec3 to = p.getEyePosition().subtract(c);
            for (int i = 1; i < 12; i++) {
                Vec3 at = c.add(to.scale(i / 12.0));
                level.sendParticles(ParticleTypes.SCULK_SOUL, at.x, at.y, at.z, 1, 0.1, 0.1, 0.1, 0);
            }
            p.hurt(level.damageSources().indirectMagic(heart, heart), Ascension.ascended(p) ? 10 : 5);
        }
        level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 6f, 0.6f);
    }

    /** Every Finding any player of this server has been paid: each player's recorded deeds, kept in their dossier. */
    static long findings(ServerLevel level) {
        ResearchData data = ResearchData.of(level.getServer());
        long total = 0;
        for (UUID id : data.players()) {
            Dossier dossier = data.peek(id);
            if (dossier == null) continue;
            int most = dossier.findings.size();
            for (int n : dossier.history.values()) most = Math.max(most, n);
            total += most;
        }
        return total;
    }

    /** The Recall: what the server learned of itself, given back. */
    static void recall(ServerLevel level, ReturnData d, ArchivistPart heart) {
        long found = findings(level);
        int strength = ReturnRules.recallStrength(found);
        d.recalled = true;
        d.recallStrength = strength;
        d.setDirty();
        level.sendParticles(ParticleTypes.END_ROD, heart.getX(), heart.getY() + 8, heart.getZ(), 400, 10, 10, 10, 0.4);
        level.sendParticles(ParticleTypes.FLASH, heart.getX(), heart.getY() + 8, heart.getZ(), 3, 2, 2, 2, 0);
        for (ServerPlayer p : level.players()) level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.MASTER, 1f, 0.5f);
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.recall", found, strength), false);
        float left = heart.getMaxHealth() * ReturnRules.afterRecall(strength);
        if (left <= 0) {
            heart.hurt(level.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            return;
        }
        heart.setHealth(Math.min(heart.getHealth(), left));
        SetPieces.say(level.getServer(), Component.translatable("archivist.relicforge.return.last_stand"), false);
    }

    static void broken(ServerLevel level, ReturnData d, ArchivistPart heart) {
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, heart.getX(), heart.getY() + 8, heart.getZ(), 8, 6, 6, 6, 0);
        ArchivistState s = ArchivistState.of(level.getServer());
        SetPieces.won(level, d, s.tearX(), s.tearZ());
    }

    static float progress(ServerLevel level, ReturnData d) {
        ArchivistPart heart = SetPieces.part(level, ArchivistPart.HEART, 0);
        return heart == null ? 1 : heart.getHealth() / heart.getMaxHealth();
    }
}
