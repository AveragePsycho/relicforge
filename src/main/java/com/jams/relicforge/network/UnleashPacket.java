package com.jams.relicforge.network;

import com.jams.relicforge.rank.CalamityService;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** The Unleash key was pressed for a slot (rf124): its Mythic calamity. */
public record UnleashPacket(int slot) {
    public static void encode(UnleashPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.slot);
    }

    public static UnleashPacket decode(FriendlyByteBuf buf) {
        return new UnleashPacket(buf.readByte());
    }

    public static void handle(UnleashPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || player.isSpectator() || msg.slot < 0 || msg.slot >= SpatialCore.SEATS) return;
        SpatialCore.get(player).ifPresent(core -> {
            // Transcendent (8A): sneak and Unleash on a Transcendent relic calls its Reflection instead.
            if (com.jams.relicforge.transcend.ReflectionCall.press(player, core, msg.slot)) return;
            CalamityService.unleash(player, core, msg.slot);
        });
    }
}
