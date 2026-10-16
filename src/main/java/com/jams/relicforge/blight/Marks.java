package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.rank.Grafts;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Marks (the Annex, step 7c; project file blight/blight-annex-design.md section 8.1): what carrying the Blight costs.
 * Each touched relic in your core is a Mark, and so is each Blighted sigil you wear (rf270). Marked, the Hives in your
 * own world notice you from {@link Grafts#MARK_NOTICE} blocks, their creatures sense you farther and come first, and a
 * blighted creature's hits on you count {@link Grafts#MARK_STRAIN} strain higher; with two or more, Annex Attention
 * rises faster ({@link Grafts#attentionRate}). Counted once a second.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Marks {
    private Marks() {}

    private static final Map<UUID, Integer> MARKS = new ConcurrentHashMap<>();

    /** A player's Marks (0 for none, and on the client). */
    public static int of(Entity e) {
        return e == null ? 0 : MARKS.getOrDefault(e.getUUID(), 0);
    }

    public static boolean marked(Entity e) {
        return of(e) > 0;
    }

    /** Touched relics in a player's core. */
    public static int touched(SpatialCore core) {
        int n = 0;
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g != null && g.rank().hasGraft()) n++;
        }
        return n;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        int n = SpatialCore.get(p).map(Marks::touched).orElse(0) + com.jams.relicforge.sigil.SigilService.marks(p);
        if (n > 0) MARKS.put(p.getUUID(), n);
        else MARKS.remove(p.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        MARKS.remove(event.getEntity().getUUID());
    }

    /** A blighted creature's hit on a marked player counts as if it were {@link Grafts#MARK_STRAIN} strain higher. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !marked(p) || !(event.getSource().getEntity() instanceof Mob by)) return;
        Blight.State s = Blight.get(by);
        if (s == null || s.stage() < Strain.BLIGHTED) return;
        event.setAmount((float) (event.getAmount() * Grafts.markedHit(s.strain())));
    }
}
