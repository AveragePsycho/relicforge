package com.jams.relicforge.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Incinerator chars relics, briefly (Nether/End step 8, design 4b.3, NE22, Jams rev 5: always temporary). A Wither
 * skull that hits a player chars one of their relics (the one in hand, else the first they carry): its cooldown runs
 * {@link #CHAR} ticks longer and its cell on the HUD goes black. Nothing is written to the item, only one relic is
 * charred at a time, and the char is gone when that cooldown ends, when the Wither dies or is left behind, or when the
 * player dies or leaves (the extra time comes off again if it hasn't run yet).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Charring {
    private Charring() {}

    /** The extra cooldown a char adds (3 s); how far from its Wither a charred player can go before it lifts. */
    public static final int CHAR = 60;
    static final double LEFT_BEHIND = 96;

    private record Char(int seat, UUID wither, long until) {}

    private static final Map<UUID, Char> CHARS = new HashMap<>();

    /** The seat {@code p} has charred, or -1. */
    public static int seat(ServerPlayer p) {
        Char c = CHARS.get(p.getUUID());
        return c == null ? -1 : c.seat();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getSource().getDirectEntity() instanceof WitherSkull skull)
                || !(skull.getOwner() instanceof WitherBoss w) || event.getAmount() <= 0 || CHARS.containsKey(p.getUUID())) return;
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core == null) return;
        int seat = core.genome(core.selected()) != null ? core.selected() : -1;
        for (int i = 0; seat < 0 && i < SpatialCore.SEATS; i++) if (core.genome(i) != null) seat = i;
        if (seat < 0) return;
        core.setCooldown(seat, core.cooldown(seat) + CHAR);
        core.markStateDirty();
        CHARS.put(p.getUUID(), new Char(seat, w.getUUID(), p.level().getGameTime() + core.cooldown(seat)));
        p.level().playSound(null, p.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    /** Lifts {@code p}'s char now, taking back what's left of its extra time. */
    static void lift(ServerPlayer p) {
        Char c = CHARS.remove(p.getUUID());
        if (c == null) return;
        SpatialCore.get(p).ifPresent(core -> {
            int left = (int) Math.max(0, c.until() - p.level().getGameTime());
            if (left > 0) core.setCooldown(c.seat(), core.cooldown(c.seat()) - Math.min(CHAR, left));
            core.markStateDirty();
        });
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CHARS.isEmpty()) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (UUID id : CHARS.keySet().toArray(new UUID[0])) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            Char c = CHARS.get(id);
            if (p == null) {
                CHARS.remove(id);
                continue;
            }
            long now = p.level().getGameTime();
            if (now >= c.until()) {
                // Its cooldown ran out: the char is spent.
                CHARS.remove(id);
                SpatialCore.get(p).ifPresent(SpatialCore::markStateDirty);
                continue;
            }
            if (now % 20 != 0) continue;
            Entity w = p.level() instanceof ServerLevel sl ? sl.getEntity(c.wither()) : null;
            if (!(w instanceof WitherBoss) || !w.isAlive() || w.distanceTo(p) > LEFT_BEHIND) lift(p);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) lift(p);
        if (!(event.getEntity() instanceof WitherBoss w) || w.getServer() == null) return;
        for (UUID id : CHARS.keySet().toArray(new UUID[0])) {
            Char c = CHARS.get(id);
            ServerPlayer p = w.getServer().getPlayerList().getPlayer(id);
            if (c != null && p != null && c.wither().equals(w.getUUID())) lift(p);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) lift(p);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) lift(p);
    }
}
