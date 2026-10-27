package com.jams.relicforge.network;

import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server to client: resources, selection, cooldowns and active sustained effects, all per seat (Emblems). */
public record CoreStatePacket(float mana, float stamina, int selected, int[] cooldowns, long toggledMask, int channeling, long mutedMask,
                              long silentMask, int charred) {
    public static void encode(CoreStatePacket msg, FriendlyByteBuf buf) {
        buf.writeFloat(msg.mana);
        buf.writeFloat(msg.stamina);
        buf.writeByte(msg.selected);
        for (int i = 0; i < SpatialCore.SEATS; i++) buf.writeVarInt(msg.cooldowns[i]);
        buf.writeVarLong(msg.toggledMask);
        buf.writeByte(msg.channeling);
        buf.writeVarLong(msg.mutedMask);
        buf.writeVarLong(msg.silentMask);
        buf.writeByte(msg.charred);
    }

    public static CoreStatePacket decode(FriendlyByteBuf buf) {
        float mana = buf.readFloat();
        float stamina = buf.readFloat();
        int selected = buf.readByte();
        int[] cooldowns = new int[SpatialCore.SEATS];
        for (int i = 0; i < SpatialCore.SEATS; i++) cooldowns[i] = buf.readVarInt();
        long mask = buf.readVarLong();
        int channeling = buf.readByte();
        long muted = buf.readVarLong();
        long silent = buf.readVarLong();
        int charred = buf.readByte();
        return new CoreStatePacket(mana, stamina, selected, cooldowns, mask, channeling, muted, silent, charred);
    }

    public static void handle(CoreStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ClientCoreState.applyState(msg.mana, msg.stamina, msg.selected, msg.cooldowns, msg.toggledMask, msg.channeling, msg.mutedMask);
        com.jams.relicforge.client.ClientCoreState.silentMask = msg.silentMask;
        com.jams.relicforge.client.ClientCoreState.charred = msg.charred;
    }
}
