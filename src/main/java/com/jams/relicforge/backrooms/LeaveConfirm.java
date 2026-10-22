package com.jams.relicforge.backrooms;

import com.jams.relicforge.network.LeavePromptPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import com.jams.relicforge.RelicForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A door out of the Backrooms asks first: the client gets a Leave / Stay prompt, and the way out only runs once it
 * answers Leave, still at the door, in the same level, soon enough. Every exit (natural EXIT doors, Staff Key doors)
 * goes through {@link #ask}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LeaveConfirm {
    private LeaveConfirm() {}

    /** How long a prompt stays good, and how far from the door the answer may come. */
    static final int TIMEOUT_TICKS = 20 * 30;
    static final double REACH = 6.0;

    private record Pending(int token, ResourceKey<Level> dim, BlockPos door, long since, Runnable go) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static int next;

    /** Asks {@code player} whether to go through {@code door}; {@code go} runs on the server only if they say Leave. */
    public static void ask(ServerPlayer player, BlockPos door, Runnable go) {
        int token = ++next;
        PENDING.put(player.getUUID(), new Pending(token, player.level().dimension(), door.immutable(), player.server.getTickCount(), go));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LeavePromptPacket(token));
    }

    /** The client's answer. Anything stale (another prompt since, moved off, too late, wrong level) is dropped. */
    public static void answer(ServerPlayer player, int token, boolean leave) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || p.token() != token) return;
        PENDING.remove(player.getUUID());
        if (!leave || !player.isAlive() || player.isSpectator()) return;
        if (player.level().dimension() != p.dim()) return;
        if (player.server.getTickCount() - p.since() > TIMEOUT_TICKS) return;
        if (player.position().distanceToSqr(p.door().getCenter()) > REACH * REACH) return;
        p.go().run();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }
}
