package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/**
 * Server to client, on arriving in the End: the web's seed (derived from the world seed, never the seed itself), so
 * the client can draw the far web, ripples and the sway from the same layout the server laid. {@code on} false: the
 * End has no Strands on this server. {@code front}: how far the Blight's plating has crept (step 6), for the far web.
 */
public record IntersticePacket(long webSeed, boolean on, double front) {
    public static void encode(IntersticePacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.webSeed);
        buf.writeBoolean(msg.on);
        buf.writeDouble(msg.front);
    }

    public static IntersticePacket decode(FriendlyByteBuf buf) {
        return new IntersticePacket(buf.readLong(), buf.readBoolean(), buf.readDouble());
    }

    public static void handle(IntersticePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.interstice.IntersticeClient.receive(msg.webSeed, msg.on, msg.front));
    }

    static void sendTo(ServerPlayer p) {
        if (!p.level().dimension().equals(Level.END)) return;
        long seed = IntersticeWorld.web(p.serverLevel().getSeed()).webSeed();
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new IntersticePacket(seed, ServerConfig.intersticeStrands(), IntersticeData.of(p.server).front()));
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID)
    public static final class Events {
        private Events() {}

        @SubscribeEvent
        public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer p) sendTo(p);
        }

        @SubscribeEvent
        public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer p) sendTo(p);
        }

        @SubscribeEvent
        public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer p) sendTo(p);
        }
    }
}
