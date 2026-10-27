package com.jams.relicforge.evolve;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.ChoicePromptPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * A choice screen (a boss evolution's pick, step 8): the client lists the options, and {@code then} runs on the server
 * with the one picked. Escape, a newer prompt, logging out or taking too long picks nothing; whoever asked checks again
 * that what was picked for is still there when the answer comes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Choices {
    private Choices() {}

    static final int TIMEOUT_TICKS = 20 * 120;

    private record Pending(int token, int options, long since, IntConsumer then) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static int next;

    public static void ask(ServerPlayer player, Component title, List<Component> options, IntConsumer then) {
        int token = ++next;
        PENDING.put(player.getUUID(), new Pending(token, options.size(), player.server.getTickCount(), then));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ChoicePromptPacket(token, title, options));
    }

    public static void answer(ServerPlayer player, int token, int picked) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || p.token() != token) return;
        PENDING.remove(player.getUUID());
        if (picked < 0 || picked >= p.options() || !player.isAlive()) return;
        if (player.server.getTickCount() - p.since() > TIMEOUT_TICKS) return;
        p.then().accept(picked);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }
}
