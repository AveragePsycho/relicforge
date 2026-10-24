package com.jams.relicforge.transcend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.TranscendStarsPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The sky over the Premises keeps one fixed new star per Transcendent relic (design: no chat line ever announces one;
 * people notice the star). Sent to everyone when one is added, and to each player as they log in.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TranscendSky {
    private TranscendSky() {}

    private static TranscendStarsPacket packet(MinecraftServer server) {
        List<float[]> stars = new ArrayList<>();
        for (TranscendenceData.Transcended t : TranscendenceData.of(server).transcended()) stars.add(new float[] {t.starYaw(), t.starPitch()});
        return new TranscendStarsPacket(stars);
    }

    public static void sync(MinecraftServer server) {
        ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet(server));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        TranscendStarsPacket msg = packet(p.server);
        if (!msg.stars().isEmpty()) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
    }
}
