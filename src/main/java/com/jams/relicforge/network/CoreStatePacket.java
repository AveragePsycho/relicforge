package com.jams.relicforge.network;

import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: resources, selection, cooldowns and active sustained effects. */
public record CoreStatePacket(float mana, float stamina, int selected, int[] cooldowns, int toggledMask, int channeling, int mutedMask) {
    public static void encode(CoreStatePacket msg, FriendlyByteBuf buf) {
        buf.writeFloat(msg.mana);
        buf.writeFloat(msg.stamina);
        buf.writeByte(msg.selected);
        for (int i = 0; i < SpatialCore.SLOTS; i++) buf.writeVarInt(msg.cooldowns[i]);
        buf.writeVarInt(msg.toggledMask);
        buf.writeByte(msg.channeling);
        buf.writeVarInt(msg.mutedMask);
    }

    public static CoreStatePacket decode(FriendlyByteBuf buf) {
        float mana = buf.readFloat();
        float stamina = buf.readFloat();
        int selected = buf.readByte();
        int[] cooldowns = new int[SpatialCore.SLOTS];
        for (int i = 0; i < SpatialCore.SLOTS; i++) cooldowns[i] = buf.readVarInt();
        int mask = buf.readVarInt();
        int channeling = buf.readByte();
        int muted = buf.readVarInt();
        return new CoreStatePacket(mana, stamina, selected, cooldowns, mask, channeling, muted);
    }

    public static void handle(CoreStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ClientCoreState.applyState(msg.mana, msg.stamina, msg.selected, msg.cooldowns, msg.toggledMask, msg.channeling, msg.mutedMask);
    }
}
