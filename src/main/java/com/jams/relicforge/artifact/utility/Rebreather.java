package com.jams.relicforge.artifact.utility;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.RebreatherRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Rebreather (Abyss step 3, a utility artifact grown from a Sunken Facsimile's gills): a brass-and-leather mouthpiece
 * on a pale gill sac. Used under water, it gives back a breath (its {@code air}, about half of vanilla's 300) with a gasp
 * and a burst of bubbles. Held in either hand under water, the gills work on their own: every other tick a point of air
 * comes back, so you drown half as fast. Out of water, or with your lungs already full, a use does nothing and costs
 * nothing (as the compass finding nothing costs nothing). The arithmetic is core.artifact.RebreatherRules.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Rebreather {
    private Rebreather() {}

    /** Takes a breath: true (spend a charge) if it gave back any air. */
    public static boolean use(ServerPlayer player, ServerLevel level, double air) {
        if (!player.isUnderWater()) {
            player.displayClientMessage(Component.translatable("message.relicforge.rebreather.dry"), true);
            return false;
        }
        int max = player.getMaxAirSupply();
        int now = player.getAirSupply();
        if (now >= max) {
            player.displayClientMessage(Component.translatable("message.relicforge.rebreather.full"), true);
            return false;
        }
        int after = RebreatherRules.breathe(now, max, (int) Math.round(air));
        player.setAirSupply(after);
        double x = player.getX(), y = player.getEyeY(), z = player.getZ();
        level.sendParticles(ParticleTypes.BUBBLE, x, y, z, 24, 0.3, 0.2, 0.3, 0.05);
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, y - 0.2, z, 12, 0.2, 0.1, 0.2, 0.02);
        level.playSound(null, player.blockPosition(), SoundEvents.HORSE_BREATHE, SoundSource.PLAYERS, 0.8f, 1.6f);
        level.playSound(null, player.blockPosition(), SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.PLAYERS, 1f, 0.8f);
        player.displayClientMessage(Component.translatable("message.relicforge.rebreather.breath"), true);
        return true;
    }

    private static boolean holding(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = player.getItemInHand(hand);
            if (s.getItem() instanceof ArtifactItem a && a.kind() == ArtifactKind.REBREATHER) return true;
        }
        return false;
    }

    /** Held under water, the gills slow drowning: vanilla takes a point a tick, this gives one back every other tick. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side.isClient() || !(event.player instanceof ServerPlayer p)) return;
        if (!RebreatherRules.seeps(p.isUnderWater(), p.getAirSupply(), p.getMaxAirSupply(), p.tickCount) || !holding(p)) return;
        p.setAirSupply(p.getAirSupply() + 1);
    }
}
