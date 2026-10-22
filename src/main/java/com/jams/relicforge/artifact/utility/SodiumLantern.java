package com.jams.relicforge.artifact.utility;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.compose.IllusionRules;
import com.jams.relicforge.entity.MimicFacsimile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.RevealPacket;
import com.jams.relicforge.rune.InscriptionData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Sodium Lantern (rf322, a utility artifact): raised, its orange light shows what's hiding nearby for a while.
 * Disguised mimics glow for everyone (a lamp-post that is a Facsimile lights up like one); the holder sees monsters
 * through walls, as a reveal power gives; and wild rune traps (rf148) carved within reach spark where they're cut.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SodiumLantern {
    private SodiumLantern() {}

    /** Sodium orange. */
    public static final int COLOUR = 0xFF9A2E;
    private static final DustParticleOptions SPARK = new DustParticleOptions(new Vector3f(1f, 0.6f, 0.18f), 1.2f);

    /** A holder's lit traps: where each face is, and until when they spark. */
    private record Lit(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, List<double[]> spots, long until) {}

    private static final Map<UUID, Lit> LIT = new HashMap<>();

    /** Raises the lantern: what it shows, for {@code seconds}, within {@code range}. How many hidden things it found. */
    public static int use(ServerPlayer player, ServerLevel level, double range, double seconds) {
        int ticks = (int) Math.round(seconds * 20);
        double r = Math.min(range, IllusionRules.MAX_SIGHT);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new RevealPacket("monsters", (float) r, ticks, List.of(), COLOUR));
        // rf495: the disguised are sensed by the holder alone (client.SenseRenderer), not lit for everyone.
        List<MimicFacsimile> hidden = level.getEntitiesOfClass(MimicFacsimile.class, player.getBoundingBox().inflate(r), MimicFacsimile::shownDisguise);
        com.jams.relicforge.effect.Illusions.mark(player, hidden, ticks, COLOUR);
        int found = hidden.size();
        List<double[]> spots = traps(level, player.blockPosition(), r);
        found += spots.size();
        if (!spots.isEmpty()) LIT.put(player.getUUID(), new Lit(level.dimension(), spots, level.getGameTime() + ticks));
        level.playSound(null, player.blockPosition(), SoundEvents.LANTERN_PLACE, SoundSource.PLAYERS, 1f, 0.8f);
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.5f, 1.8f);
        player.displayClientMessage(found > 0 ? Component.translatable("message.relicforge.lantern.found", found)
                : Component.translatable("message.relicforge.lantern.nothing"), true);
        return found;
    }

    /** Every wild trap face within reach: the point just off the carved face. */
    private static List<double[]> traps(ServerLevel level, BlockPos at, double r) {
        List<double[]> out = new ArrayList<>();
        InscriptionData data = InscriptionData.get(level);
        if (data.isEmpty()) return out;
        int cr = (int) Math.ceil(r / 16);
        ChunkPos c = new ChunkPos(at);
        for (int dx = -cr; dx <= cr; dx++) {
            for (int dz = -cr; dz <= cr; dz++) {
                for (InscriptionData.Face f : data.inChunk(ChunkPos.asLong(c.x + dx, c.z + dz))) {
                    if (!f.inscription().wild() || f.pos().distSqr(at) > r * r) continue;
                    Direction d = f.face();
                    out.add(new double[]{f.pos().getX() + 0.5 + d.getStepX() * 0.55, f.pos().getY() + 0.5 + d.getStepY() * 0.55,
                            f.pos().getZ() + 0.5 + d.getStepZ() * 0.55});
                }
            }
        }
        return out;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || LIT.isEmpty() || event.getServer().getTickCount() % 8 != 0) return;
        LIT.entrySet().removeIf(e -> {
            ServerPlayer p = event.getServer().getPlayerList().getPlayer(e.getKey());
            Lit lit = e.getValue();
            if (p == null || !p.level().dimension().equals(lit.dim()) || p.level().getGameTime() > lit.until()) return true;
            // Only the holder sees the sparks, but they see them however low their particle setting is (forced).
            for (double[] s : lit.spots()) p.serverLevel().sendParticles(p, SPARK, true, s[0], s[1], s[2], 3, 0.15, 0.15, 0.15, 0);
            return false;
        });
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LIT.remove(event.getEntity().getUUID());
    }
}
