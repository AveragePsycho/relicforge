package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unbound (rf125, core.rank.UnboundCalamity): while it lasts, every tick tops its caster's pools back up and
 * clears every slot's cooldown, so all of their relics cost nothing and are always ready. Then the usual
 * burnout, which this kind rolls long. In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Unbound {
    private Unbound() {}

    record Run(ServerPlayer player, RelicGenome genome, long until) {}

    private static final Map<UUID, Run> RUNS = new ConcurrentHashMap<>();

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        int ticks = c.integer("seconds", 8) * 20;
        RUNS.put(p.getUUID(), new Run(p, ctx.genome(), p.level().getGameTime() + ticks));
        Visuals.send(p.serverLevel(), VfxPacket.Kind.UNBOUND, ctx.genome(), p.position(), new Vec3(p.getId(), 0, 0), 1, ticks);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.4f, 0.6f);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.7f, 1.4f);
        return true;
    };

    /** Whether {@code p} is unbound right now. */
    public static boolean active(ServerPlayer p) {
        Run r = RUNS.get(p.getUUID());
        return r != null && r.until() > p.level().getGameTime();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || RUNS.isEmpty()) return;
        for (Run r : RUNS.values()) {
            ServerPlayer p = r.player();
            long now = p.level().getGameTime();
            if (p.isRemoved() || !p.isAlive() || now >= r.until()) {
                RUNS.remove(p.getUUID());
                if (!p.isRemoved()) {
                    Visuals.send(p.serverLevel(), VfxPacket.Kind.UNBOUND, r.genome(), p.position(), new Vec3(p.getId(), 0, 0), 1, 0);
                    CalamityService.ended(p, r.genome());
                }
                continue;
            }
            SpatialCore.get(p).ifPresent(core -> {
                for (int i = 0; i < SpatialCore.SEATS; i++) if (core.cooldown(i) > 0) core.setCooldown(i, 0);
                for (ResourceKind k : ResourceKind.values()) {
                    double max = SpatialCore.max(p, k);
                    if (core.pool(k).current() < max) core.pool(k).set(max, max);
                }
                if (now % 4 == 0) core.markStateDirty();
            });
            if ((r.until() - now) % 5 == 0) {
                Visuals.send(p.serverLevel(), VfxPacket.Kind.UNBOUND, r.genome(), p.position(), new Vec3(p.getId(), 0, 0), 1,
                        (int) (r.until() - now));
            }
        }
    }
}
