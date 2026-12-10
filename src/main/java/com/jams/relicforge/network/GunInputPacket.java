package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (Assemblies step 4): the controls a held Lockwork or Bellows piece takes over (Q24 A). {@link #TRIGGER}
 * and {@link #AIM} carry whether the button is now down; {@link #RELOAD} (R), {@link #SELECT} (B) and {@link #RACK}
 * (Shift + right mouse) are presses; {@link #DRIVE} (step 6) is right mouse down or up with a Drive rig (chain, piston).
 * The server decides what happens.
 */
public record GunInputPacket(int op, boolean down) {
    public static final int TRIGGER = 0, AIM = 1, RELOAD = 2, SELECT = 3, RACK = 4, DRIVE = 5;

    public static void encode(GunInputPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.op);
        buf.writeBoolean(p.down);
    }

    public static GunInputPacket decode(FriendlyByteBuf buf) {
        return new GunInputPacket(buf.readByte(), buf.readBoolean());
    }

    public static void handle(GunInputPacket msg, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player == null) return;
        if (msg.op() == DRIVE) com.jams.relicforge.gun.RigService.input(player, msg.down());
        else com.jams.relicforge.gun.GunService.input(player, msg);
    }
}
