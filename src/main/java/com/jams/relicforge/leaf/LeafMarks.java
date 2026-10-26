package com.jams.relicforge.leaf;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.LeafBook;
import com.jams.relicforge.core.leaf.Leaves;
import com.jams.relicforge.core.leaf.Path;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/**
 * New Leaf: how others can tell. A renewed player's name in the tab list carries their page numeral in their Path's ink,
 * and now and then a thread of that ink curls off their hand, one mote per page turned. Nothing is said.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LeafMarks {
    private LeafMarks() {}

    /** Ticks between ink threads. */
    static final int EVERY = 60;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTabName(PlayerEvent.TabListNameFormat event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        LeafBook b = NewLeaf.book(p);
        if (b == null || b.leaves() <= 0) return;
        Component base = event.getDisplayName() != null ? event.getDisplayName() : p.getName();
        int ink = b.path() == null ? 0xB9AE96 : b.path().ink & 0xFFFFFF;
        event.setDisplayName(base.copy().append(Component.literal(" " + Leaves.roman(b.leaves())).withStyle(s -> s.withColor(ink))));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % EVERY != 11) return;
        if (p.isInvisible() || p.isSpectator()) return;
        LeafBook b = NewLeaf.book(p);
        if (b == null || b.leaves() <= 0) return;
        Path path = b.path();
        int ink = path == null ? 0xB9AE96 : path.ink;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((ink >> 16) & 0xFF) / 255f, ((ink >> 8) & 0xFF) / 255f, (ink & 0xFF) / 255f), 0.6f);
        // Off the right hand: beside the body, a little forward, at waist height, rising one mote above the last.
        float yaw = (float) Math.toRadians(p.yBodyRot);
        Vec3 side = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)).scale(0.38);
        Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)).scale(0.12);
        Vec3 hand = p.position().add(side).add(fwd).add(0, 0.75, 0);
        for (int i = 0; i < b.leaves(); i++) {
            p.serverLevel().sendParticles(dust, hand.x, hand.y + i * 0.12, hand.z, 1, 0.02, 0.02, 0.02, 0);
        }
    }
}
