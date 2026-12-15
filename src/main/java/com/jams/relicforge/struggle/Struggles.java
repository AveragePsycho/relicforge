package com.jams.relicforge.struggle;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.struggle.Struggle;
import com.jams.relicforge.core.struggle.StruggleRules;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StrugglePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * The server side of the shared struggle (core.struggle): whatever grabs a player {@link #start starts} one with what
 * happens when they break free, {@link #end ends} it when it lets go some other way, and may {@link #add feed} it. The
 * held player's client shows the key and its ring and sends {@link #press presses}. One struggle per player: a new grab
 * replaces the old one. Nothing is said in chat; the prompt is the whole tell.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Struggles {
    private Struggles() {}

    private static final class Active {
        final String kind;
        final Struggle struggle;
        final Runnable onFree;
        int pressedAt = -1;
        int age;
        float sent = -1;

        Active(String kind, Struggle struggle, Runnable onFree) {
            this.kind = kind;
            this.struggle = struggle;
            this.onFree = onFree;
        }
    }

    private static final Map<UUID, Active> ACTIVE = new HashMap<>();

    /** {@code p} is held by {@code kind} ("grasp", "leviathan"...): mash {@code need} presses to run {@code onFree}. */
    public static void start(ServerPlayer p, String kind, double need, Runnable onFree) {
        if (p.isCreative() || p.isSpectator()) return;
        ACTIVE.put(p.getUUID(), new Active(kind, new Struggle(need), onFree));
        send(p, StrugglePacket.SHOW, 0);
    }

    /** The {@code kind} hold on {@code p} ended some other way (let go, hurled, the holder died). */
    public static void end(ServerPlayer p, String kind) {
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || !a.kind.equals(kind)) return;
        ACTIVE.remove(p.getUUID());
        send(p, StrugglePacket.HIDE, (float) a.struggle.share());
    }

    /** Whether {@code p} is struggling against {@code kind} now. */
    public static boolean active(ServerPlayer p, String kind) {
        Active a = ACTIVE.get(p.getUUID());
        return a != null && a.kind.equals(kind);
    }

    /** {@code presses} toward breaking {@code p} free of {@code kind} (their own hit on it, a sneak); ignored otherwise. */
    public static void add(ServerPlayer p, String kind, double presses) {
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || !a.kind.equals(kind)) return;
        if (a.struggle.add(presses)) free(p, a);
    }

    /** A press of the struggle key from {@code p}'s client (at most {@link StruggleRules#PRESSES_PER_TICK} a tick count). */
    public static void press(ServerPlayer p) {
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) {
            send(p, StrugglePacket.HIDE, 0); // a stale prompt: put it away
            return;
        }
        if (a.pressedAt == a.age) return;
        a.pressedAt = a.age;
        if (a.struggle.press()) free(p, a);
    }

    private static void free(ServerPlayer p, Active a) {
        ACTIVE.remove(p.getUUID());
        send(p, StrugglePacket.FREE, 1);
        a.onFree.run();
    }

    private static void send(ServerPlayer p, byte op, float share) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new StrugglePacket(op, share));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var server = event.getServer();
        for (Iterator<Map.Entry<UUID, Active>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Active> e = it.next();
            Active a = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !p.isAlive()) {
                it.remove();
                if (p != null) send(p, StrugglePacket.HIDE, 0);
                continue;
            }
            a.age++;
            a.struggle.tick();
            float share = (float) a.struggle.share();
            if (Math.abs(share - a.sent) > 0.01f && a.age % 2 == 0) {
                a.sent = share;
                send(p, StrugglePacket.SHOW, share);
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && ACTIVE.remove(p.getUUID()) != null) send(p, StrugglePacket.HIDE, 0);
    }
}
