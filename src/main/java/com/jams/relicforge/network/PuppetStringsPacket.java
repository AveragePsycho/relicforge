package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (cornerstone puppetry): which puppets hang from a puppeteer's fingers, sent every few ticks while
 * any are out (puppet.PuppetService), so newcomers catch up and strings nobody hears of time out. An empty list cuts
 * them all at once (the troupe was folded away).
 *
 * @param owner   the puppeteer's entity id
 * @param rgb     the strings' colour (the relic's element)
 * @param puppets each puppet's entity id
 * @param fingers each puppet's finger (0-9: which hand, and how far out on it, the string leaves from)
 * @param taut    per puppet: 1 while it's striking (the string pulls straight), 0 hanging slack
 */
public record PuppetStringsPacket(int owner, int rgb, int[] puppets, byte[] fingers, byte[] taut) {

    public static void encode(PuppetStringsPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.owner);
        buf.writeInt(msg.rgb);
        buf.writeVarInt(msg.puppets.length);
        for (int i = 0; i < msg.puppets.length; i++) {
            buf.writeVarInt(msg.puppets[i]);
            buf.writeByte(msg.fingers[i]);
            buf.writeByte(msg.taut[i]);
        }
    }

    public static PuppetStringsPacket decode(FriendlyByteBuf buf) {
        int owner = buf.readVarInt(), rgb = buf.readInt();
        int n = Math.min(16, buf.readVarInt());
        int[] ps = new int[n];
        byte[] fs = new byte[n], ts = new byte[n];
        for (int i = 0; i < n; i++) {
            ps[i] = buf.readVarInt();
            fs[i] = buf.readByte();
            ts[i] = buf.readByte();
        }
        return new PuppetStringsPacket(owner, rgb, ps, fs, ts);
    }

    public static void handle(PuppetStringsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.PuppetStrings.receive(msg));
    }
}
