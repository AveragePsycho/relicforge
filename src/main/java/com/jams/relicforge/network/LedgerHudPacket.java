package com.jams.relicforge.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client (rf228): the tracked Ledger contract for the HUD line (empty: none). */
public record LedgerHudPacket(CompoundTag contract) {
    public static void encode(LedgerHudPacket m, FriendlyByteBuf buf) {
        buf.writeNbt(m.contract);
    }

    public static LedgerHudPacket decode(FriendlyByteBuf buf) {
        CompoundTag t = buf.readNbt();
        return new LedgerHudPacket(t == null ? new CompoundTag() : t);
    }

    public static void handle(LedgerHudPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.ClientLedger.hud(msg));
    }
}
