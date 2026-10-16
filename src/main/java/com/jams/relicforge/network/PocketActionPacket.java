package com.jams.relicforge.network;

import com.jams.relicforge.menu.PocketMenu;
import com.jams.relicforge.pocket.PocketSpend;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

/**
 * Client to server: a click on the Pocket's side of its screen (see {@link PocketMenu#act}), or a request to open the
 * pile picker for a context ({@code PICK}: a fusion of one rarity, or the Hearth's inputs).
 */
public record PocketActionPacket(int action, ItemStack key, int n, boolean flag, String text) {
    public static final int PICK = -1;

    public static PocketActionPacket of(PocketMenu.Action a, ItemStack key, int n, boolean flag, String text) {
        return new PocketActionPacket(a.ordinal(), key, n, flag, text);
    }

    public static PocketActionPacket pick(String context) {
        return new PocketActionPacket(PICK, ItemStack.EMPTY, 0, false, context);
    }

    public static void encode(PocketActionPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.action + 1);
        buf.writeItem(msg.key.copyWithCount(Math.min(1, msg.key.getCount())));
        buf.writeVarInt(msg.n + 1);
        buf.writeBoolean(msg.flag);
        buf.writeUtf(msg.text, 64);
    }

    public static PocketActionPacket decode(FriendlyByteBuf buf) {
        return new PocketActionPacket(buf.readVarInt() - 1, buf.readItem(), buf.readVarInt() - 1, buf.readBoolean(), buf.readUtf(64));
    }

    public static void handle(PocketActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || player.isSpectator()) return;
        if (msg.action == PICK) {
            if (msg.text.startsWith(PocketSpend.FUSE + ":")) {
                PocketSpend.ask(player, msg.text, com.jams.relicforge.core.generation.RelicGenerator.SHARDS_PER_RELIC);
            } else if (msg.text.equals(PocketSpend.HEARTH)) {
                PocketSpend.ask(player, msg.text, 0);
            }
            return;
        }
        if (msg.action < 0 || msg.action >= PocketMenu.Action.values().length) return;
        if (player.containerMenu instanceof PocketMenu menu) {
            menu.act(player, PocketMenu.Action.values()[msg.action], msg.key, msg.n, msg.flag, msg.text);
        }
    }
}
