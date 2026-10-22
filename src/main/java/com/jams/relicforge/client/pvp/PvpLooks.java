package com.jams.relicforge.client.pvp;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Backrooms PvP's two tells, with no words (P11A; network.PvpLookPacket says who). A player in their arrival grace
 * flickers like a fluorescent tube that hasn't caught, mostly there with short drop-outs. A Noticed player sheds a faint
 * smear of red ink, a ledger stamp, that others see from {@link #INK_RANGE} blocks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PvpLooks {
    private PvpLooks() {}

    /** How far off a Noticed player's ink shows. */
    static final double INK_RANGE = 24;
    private static final DustParticleOptions INK = new DustParticleOptions(new Vector3f(0.42f, 0.03f, 0.05f), 1.1f);

    private static final Set<UUID> GRACED = new HashSet<>(), NOTICED = new HashSet<>();

    public static void set(List<UUID> graced, List<UUID> noticed) {
        GRACED.clear();
        GRACED.addAll(graced);
        NOTICED.clear();
        NOTICED.addAll(noticed);
    }

    /** Whether a graced player is in one of their drop-outs this tick: a few ticks in every twenty or so, uneven. */
    static boolean droppedOut(UUID id, long tick) {
        long t = tick + (id.getLeastSignificantBits() & 0xFF);
        long phase = Math.floorMod(t * 7 + (t / 23) * 5, 29);
        return phase < 3 || phase == 11;
    }

    @SubscribeEvent
    public static void onRender(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        if (GRACED.isEmpty() || !GRACED.contains(p.getUUID()) || p.level() == null) return;
        if (droppedOut(p.getUUID(), p.level().getGameTime())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || NOTICED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused() || mc.level.getGameTime() % 3 != 0) return;
        for (Player p : mc.level.players()) {
            if (p == mc.player || !NOTICED.contains(p.getUUID()) || p.isInvisible() || p.distanceToSqr(mc.player) > INK_RANGE * INK_RANGE) continue;
            var r = mc.level.random;
            double x = p.getX() + (r.nextDouble() - 0.5) * p.getBbWidth() * 1.2;
            double y = p.getY() + p.getBbHeight() * (0.35 + r.nextDouble() * 0.45);
            double z = p.getZ() + (r.nextDouble() - 0.5) * p.getBbWidth() * 1.2;
            mc.level.addParticle(INK, x, y, z, 0, -0.01, 0);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        GRACED.clear();
        NOTICED.clear();
    }
}
