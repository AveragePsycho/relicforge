package com.jams.relicforge.network;

import com.jams.relicforge.menu.CoreMenu;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;

import java.util.function.Supplier;

/** The core screen key: the server opens the Spatial Core menu. */
public record OpenCorePacket() {
    public static void encode(OpenCorePacket msg, FriendlyByteBuf buf) {}

    public static OpenCorePacket decode(FriendlyByteBuf buf) {
        return new OpenCorePacket();
    }

    public static void handle(OpenCorePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || player.isSpectator()) return;
        SpatialCore.get(player).ifPresent(core -> NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, p) -> new CoreMenu(id, inventory, core),
                Component.translatable("screen.relicforge.core"))));
    }
}
