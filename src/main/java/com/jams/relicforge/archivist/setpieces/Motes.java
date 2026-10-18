package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Font's motes carried by hand (the Return reworked, Jams R6A): a giant can't stay big on its own share for long,
 * so players at their own size pick up the motes the fight drops ({@link FontMote}) and bring them to a giant: walk up
 * to its feet, or ride its shoulder. Each one is {@link ReturnRules#MOTE} of a share. Carried motes fall where their
 * carrier dies.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Motes {
    private Motes() {}

    static final String TAG = "relicforge_font_motes";

    /** {@code n} motes into the air round {@code at}. */
    static void drop(ServerLevel level, Vec3 at, int n) {
        for (int i = 0; i < n; i++) {
            FontMote m = new FontMote(SetPieceContent.MOTE.get(), level);
            double a = level.getRandom().nextDouble() * Math.PI * 2, r = n > 1 ? 1.5 + level.getRandom().nextDouble() * 2 : 0;
            m.moveTo(at.x + Math.cos(a) * r, at.y + level.getRandom().nextDouble(), at.z + Math.sin(a) * r, 0, 0);
            FightBlocks.mark(m);
            level.addFreshEntity(m);
        }
        level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 3f, 1.4f);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 20, 1, 1, 1, 0.08);
    }

    public static int carried(Player p) {
        return p.getPersistentData().getInt(TAG);
    }

    static void carry(ServerPlayer p, int n) {
        int now = carried(p) + n;
        p.getPersistentData().putInt(TAG, now);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 1f, 1.6f);
        p.displayClientMessage(Component.translatable("archivist.relicforge.return.mote_carried", now), true);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 5 != 0) return;
        int n = carried(p);
        if (n <= 0) return;
        if (ArchivistState.of(p.server).stage() != Stage.RETURN) {
            p.getPersistentData().remove(TAG);
            return;
        }
        if (Ascension.ascended(p)) return; // a giant can't feed itself
        ServerPlayer giant = p.getVehicle() instanceof ShoulderSeat seat ? seat.giant() : null;
        if (giant == null) {
            for (ServerPlayer g : SetPieces.here(p.serverLevel())) {
                if (!Ascension.ascended(g)) continue;
                double dy = p.getY() - g.getY();
                if (Math.hypot(p.getX() - g.getX(), p.getZ() - g.getZ()) <= 5 && dy >= -3 && dy <= ReturnRules.FIGURE + 2) {
                    giant = g;
                    break;
                }
            }
        }
        if (giant == null || !Ascension.ascended(giant)) return;
        p.getPersistentData().remove(TAG);
        float left = ArchivistState.addShare(p.server, giant.getUUID(), (float) (ReturnRules.MOTE * n));
        Beyond.sync(giant);
        SetPieces.tookPart(p);
        ServerLevel level = p.serverLevel();
        level.playSound(null, giant.getX(), giant.getY() + ReturnRules.EYE, giant.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 2f, 1.5f);
        level.sendParticles(ParticleTypes.END_ROD, giant.getX(), giant.getY() + ReturnRules.FIGURE * 0.5, giant.getZ(), 30 * n, 2, 8, 2, 0.1);
        int pct = Math.round(left * 100);
        p.displayClientMessage(Component.translatable("archivist.relicforge.return.mote_given", n, giant.getDisplayName()), true);
        giant.displayClientMessage(Component.translatable("archivist.relicforge.return.mote_got", n, p.getDisplayName(), pct), true);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        int n = carried(p);
        if (n <= 0) return;
        p.getPersistentData().remove(TAG);
        if (ArchivistState.of(p.server).stage() == Stage.RETURN && p.level() == p.server.overworld()) drop(p.serverLevel(), p.position().add(0, 1, 0), n);
    }
}
