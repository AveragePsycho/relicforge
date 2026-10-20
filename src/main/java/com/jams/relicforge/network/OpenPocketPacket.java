package com.jams.relicforge.network;

import com.jams.relicforge.menu.PocketMenu;
import com.jams.relicforge.pocket.Pocket;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;

/** The Pocket key or tab: the server opens the Sub-space Pocket. */
public record OpenPocketPacket() {
    public static void encode(OpenPocketPacket msg, FriendlyByteBuf buf) {}

    public static OpenPocketPacket decode(FriendlyByteBuf buf) {
        return new OpenPocketPacket();
    }

    public static void handle(OpenPocketPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || player.isSpectator()) return;
        Pocket.get(player).ifPresent(pocket -> {
            pocket.markDirty();
            NetworkHooks.openScreen(player, new SimpleMenuProvider((id, inventory, p) -> new PocketMenu(id, inventory, pocket),
                    Component.translatable("screen.relicforge.pocket")));
            com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/pocket");
        });
    }
}
