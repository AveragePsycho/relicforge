package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to one player (rf481): a Research Satchel of {@code grade} (a core.research.Grade ordinal) they opened, and what was
 * in it, for client.juice.SatchelReveal to deal out as cards. The items are already in their inventory; this is only the show.
 */
public record SatchelRevealPacket(int grade, List<ItemStack> items) {
    /** More than this many cards is a wall, not a reveal; the rest are already in the inventory anyway. */
    public static final int MAX = 16;

    public SatchelRevealPacket {
        items = List.copyOf(items.size() > MAX ? items.subList(0, MAX) : items);
    }

    public static void encode(SatchelRevealPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.grade);
        buf.writeVarInt(msg.items.size());
        for (ItemStack s : msg.items) buf.writeItem(s);
    }

    public static SatchelRevealPacket decode(FriendlyByteBuf buf) {
        int grade = buf.readVarInt();
        int n = Math.min(MAX, buf.readVarInt());
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < n; i++) items.add(buf.readItem());
        return new SatchelRevealPacket(grade, items);
    }

    public static void handle(SatchelRevealPacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.juice.SatchelReveal.accept(msg));
    }
}
