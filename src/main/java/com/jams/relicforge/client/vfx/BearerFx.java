package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.BearerPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The tell on a relic-bearing mob: now and then a mote in one of its relics' colours drifts off
 * its body. Faint enough to miss at a glance, plain once you look; elites shed more.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BearerFx {
    private BearerFx() {}

    private record State(List<Fx> relics, boolean elite) {}

    private static final Map<Integer, State> BEARERS = new HashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final double RANGE = 40;

    public static void apply(BearerPacket msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (msg.relics().isEmpty()) {
            BEARERS.remove(msg.entityId());
            return;
        }
        List<Fx> fx = new ArrayList<>();
        for (BearerPacket.Relic r : msg.relics()) fx.add(new Fx(level, r.seed(), r.elements(), r.delivery(), r.rarity()));
        BEARERS.put(msg.entityId(), new State(fx, msg.elite()));
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) BEARERS.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BEARERS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || mc.player == null) return;
        Vec3 eye = mc.player.getEyePosition();
        Iterator<Map.Entry<Integer, State>> it = BEARERS.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Entity e = mc.level.getEntity(entry.getKey());
            if (e == null) {
                // Out of range: forget it. Watching it again resends its state (StartTracking).
                it.remove();
                continue;
            }
            if (!(e instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
                continue;
            }
            if (e.distanceToSqr(eye) > RANGE * RANGE || e.isInvisible() || com.jams.relicforge.entity.MimicFacsimile.hiding(e)) continue;
            State s = entry.getValue();
            if (RANDOM.nextFloat() > (s.elite() ? 0.3f : 0.14f)) continue;
            Fx f = s.relics().get(RANDOM.nextInt(s.relics().size()));
            AABB box = e.getBoundingBox();
            Vec3 at = new Vec3(box.minX + RANDOM.nextDouble() * box.getXsize(),
                    box.minY + RANDOM.nextDouble() * box.getYsize(),
                    box.minZ + RANDOM.nextDouble() * box.getZsize());
            ElementLook l = f.anyLook();
            f.body(l, s.elite() ? 0.45f : 0.3f, 14 + RANDOM.nextInt(10))
                    .setMotion(e.getDeltaMovement().scale(0.5).add(Fx.jitter(0.01), 0.015 + l.bodyRise() * 0.5, Fx.jitter(0.01)))
                    .spawn(f.level, at.x, at.y, at.z);
        }
    }
}
