package com.jams.relicforge.client.glass;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The client's side of the Looking-Glass (glass.GlassService): who in this dimension is in the glass, and who's half
 * in it. From the world's side, whatever is in the glass isn't drawn (only its shadow gives it away); from inside,
 * everything is, through {@link GlassShader}. Something half in it sheds silver flakes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientGlass {
    private ClientGlass() {}

    private static Set<Integer> inside = Set.of(), half = Set.of();

    public static void set(List<Integer> in, List<Integer> halfIn) {
        inside = new HashSet<>(in);
        half = new HashSet<>(halfIn);
    }

    /** Whether the local player is behind the glass. */
    public static boolean me() {
        var p = Minecraft.getInstance().player;
        return p != null && inside.contains(p.getId());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void render(RenderLivingEvent.Pre<?, ?> event) {
        if (inside.contains(event.getEntity().getId()) && !me()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        GlassShader.tick(me());
        if (mc.level == null || mc.isPaused() || half.isEmpty() || mc.level.getGameTime() % 3 != 0) return;
        for (int id : half) {
            Entity e = mc.level.getEntity(id);
            if (e == null) continue;
            double x = e.getX() + (mc.level.random.nextDouble() - 0.5) * e.getBbWidth();
            double y = e.getY() + mc.level.random.nextDouble() * e.getBbHeight();
            double z = e.getZ() + (mc.level.random.nextDouble() - 0.5) * e.getBbWidth();
            mc.level.addParticle(ParticleTypes.WHITE_ASH, x, y, z, 0, 0.01, 0);
            if (mc.level.random.nextInt(4) == 0) mc.level.addParticle(ParticleTypes.END_ROD, x, y, z, 0, 0.005, 0);
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        inside = Set.of();
        half = Set.of();
    }
}
