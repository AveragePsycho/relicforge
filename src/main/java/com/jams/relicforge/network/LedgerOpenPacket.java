package com.jams.relicforge.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf228): the Ledger's book ({@code blight.LedgerData}); open it, or refresh it if it's open. */
public record LedgerOpenPacket(CompoundTag book, boolean open) {
    public static void encode(LedgerOpenPacket m, FriendlyByteBuf buf) {
        buf.writeNbt(m.book);
        buf.writeBoolean(m.open);
    }

    public static LedgerOpenPacket decode(FriendlyByteBuf buf) {
        CompoundTag t = buf.readNbt();
        return new LedgerOpenPacket(t == null ? new CompoundTag() : t, buf.readBoolean());
    }

    public static void handle(LedgerOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.ClientLedger.book(msg));
    }
}
