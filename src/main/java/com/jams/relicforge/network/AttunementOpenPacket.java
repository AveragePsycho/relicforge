package com.jams.relicforge.network;

import com.jams.relicforge.core.emblem.AttunementGame;
import com.jams.relicforge.core.emblem.Seats;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (Emblems step 3): a Concord's Attunement starts. The rings are the relics on its pillars, in order;
 * the client plays the same seeded game the server will replay from its strikes.
 *
 * @param widen    the Concord's tier widening of every window (the client adds its accessibility setting)
 * @param practice sneaking with an empty hand: nothing is spent or made, nothing sent back
 */
public record AttunementOpenPacket(BlockPos pos, boolean practice, long seed, double widen, String purpose, String metal,
                                   List<AttunementGame.Ring> rings, List<ItemStack> relics) {
    public static void encode(AttunementOpenPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.practice);
        buf.writeLong(p.seed);
        buf.writeDouble(p.widen);
        buf.writeUtf(p.purpose);
        buf.writeUtf(p.metal);
        buf.writeCollection(p.rings, (b, r) -> {
            b.writeVarInt(r.rank());
            b.writeUtf(r.element() == null ? "" : r.element());
        });
        buf.writeCollection(p.relics, FriendlyByteBuf::writeItem);
    }

    public static AttunementOpenPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean practice = buf.readBoolean();
        long seed = buf.readLong();
        double widen = buf.readDouble();
        String purpose = buf.readUtf(64), metal = buf.readUtf(128);
        List<AttunementGame.Ring> rings = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, Seats.MEMBERS), b -> {
            int rank = b.readVarInt();
            String el = b.readUtf(64);
            return new AttunementGame.Ring(rank, el.isEmpty() ? null : el);
        });
        List<ItemStack> relics = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, Seats.MEMBERS), FriendlyByteBuf::readItem);
        return new AttunementOpenPacket(pos, practice, seed, widen, purpose, metal, rings, relics);
    }

    public static void handle(AttunementOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.workshop.AttunementScreen.open(msg));
    }
}
