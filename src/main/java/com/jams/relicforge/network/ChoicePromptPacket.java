package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client: pick one of {@code options} (evolve.Choices). {@code token} comes back with the answer. */
public record ChoicePromptPacket(int token, Component title, List<Component> options) {
    public static void encode(ChoicePromptPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.token);
        buf.writeComponent(msg.title);
        buf.writeVarInt(msg.options.size());
        for (Component c : msg.options) buf.writeComponent(c);
    }

    public static ChoicePromptPacket decode(FriendlyByteBuf buf) {
        int token = buf.readVarInt();
        Component title = buf.readComponent();
        int n = Math.min(32, buf.readVarInt());
        List<Component> options = new ArrayList<>();
        for (int i = 0; i < n; i++) options.add(buf.readComponent());
        return new ChoicePromptPacket(token, title, options);
    }

    public static void handle(ChoicePromptPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.ChoiceScreen.open(msg.token, msg.title, msg.options));
    }
}
