package com.jams.relicforge.network;

import com.jams.relicforge.core.alchemy.AlchemyStage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf113): open an alchemy stage's minigame for the brew in {@code offhand ? off : main} hand, at
 * the lab station at {@code pos}.
 *
 * @param values   per reagent, in order: the mortar's fineness targets, or the crucible's bloom hues
 * @param reagents the reagents' ids, for labels
 * @param clashes  opposed aspect pairs (the crucible foams faster)
 * @param colour   the brew's colour so far
 * @param practice a practice run (rf191): nothing is held and no result goes back
 */
public record LabOpenPacket(BlockPos pos, AlchemyStage stage, boolean offhand, double window, long seed, double volatility, int clashes,
                            List<Double> values, List<String> reagents, int colour, int rarity, List<Component> aids, boolean practice) {
    public static void encode(LabOpenPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.stage);
        buf.writeBoolean(p.offhand);
        buf.writeDouble(p.window);
        buf.writeLong(p.seed);
        buf.writeDouble(p.volatility);
        buf.writeVarInt(p.clashes);
        buf.writeCollection(p.values, FriendlyByteBuf::writeDouble);
        buf.writeCollection(p.reagents, FriendlyByteBuf::writeUtf);
        buf.writeInt(p.colour);
        buf.writeVarInt(p.rarity);
        buf.writeCollection(p.aids, FriendlyByteBuf::writeComponent);
        buf.writeBoolean(p.practice);
    }

    public static LabOpenPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        AlchemyStage stage = buf.readEnum(AlchemyStage.class);
        boolean offhand = buf.readBoolean();
        double window = buf.readDouble();
        long seed = buf.readLong();
        double vol = buf.readDouble();
        int clashes = buf.readVarInt();
        List<Double> values = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 64), FriendlyByteBuf::readDouble);
        List<String> reagents = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 64), b -> b.readUtf(128));
        int colour = buf.readInt();
        int rarity = buf.readVarInt();
        List<Component> aids = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 8), FriendlyByteBuf::readComponent);
        return new LabOpenPacket(pos, stage, offhand, window, seed, vol, clashes, values, reagents, colour, rarity, aids, buf.readBoolean());
    }

    public static void handle(LabOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.alchemy.ClientLab.open(msg);
    }
}
