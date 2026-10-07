package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: a creature is performing a martial art (core.martial.ArtMotion). Watchers pose the body with the
 * art's keyframes and draw the weapon's trail along the swing, in the relic's colours.
 *
 * @param art    the art's ordinal ({@link com.jams.relicforge.core.martial.MartialArt})
 * @param phase  the motion's phase ordinal ({@link com.jams.relicforge.core.martial.ArtMotion.Phase})
 * @param hits   how many strikes a flurry throws
 * @param weapon the weapon class swung ({@link com.jams.relicforge.core.martial.WeaponClass} ordinal), for the trail's length
 */
public record ArtPacket(int entityId, int art, int phase, int hits, boolean twoHanded, int weapon,
                        long seed, int rarity, List<String> elements) {
    public static void encode(ArtPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.art);
        buf.writeByte(msg.phase);
        buf.writeByte(msg.hits);
        buf.writeBoolean(msg.twoHanded);
        buf.writeByte(msg.weapon);
        buf.writeLong(msg.seed);
        buf.writeByte(msg.rarity);
        buf.writeVarInt(msg.elements.size());
        for (String e : msg.elements) buf.writeUtf(e, 32);
    }

    public static ArtPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int art = buf.readByte(), phase = buf.readByte(), hits = buf.readByte();
        boolean two = buf.readBoolean();
        int weapon = buf.readByte();
        long seed = buf.readLong();
        int rarity = buf.readByte();
        int n = Math.min(8, buf.readVarInt());
        List<String> elements = new ArrayList<>(n);
        for (int i = 0; i < n; i++) elements.add(buf.readUtf(32));
        return new ArtPacket(id, art, phase, hits, two, weapon, seed, rarity, elements);
    }

    public static void handle(ArtPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.ArtPoses.receive(msg));
    }
}
