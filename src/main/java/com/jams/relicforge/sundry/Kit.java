package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.core.sundry.SundryRules;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Spatial Core's Kit (S4 A): three sundries used from the Kit key's fan. Kit stacks aren't in the inventory, so nothing
 * ticks them on its own: once a second this wears them as a carried stack is worn (a dull Rare's dawn, a recharge), clears
 * any that crumbled, and sends the client the Kit again when anything on it changed.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Kit {
    private Kit() {}

    /** What each player's Kit looked like at the last look, so an unchanged Kit isn't sent again. */
    private static final Map<UUID, Integer> LAST = new ConcurrentHashMap<>();

    /** Uses Kit slot {@code i} (the fan's pick): the same checks and the same use as from the hand. */
    public static void use(ServerPlayer p, int i) {
        if (i < 0 || i >= SpatialCore.KIT) return;
        SpatialCore.get(p).ifPresent(core -> {
            ItemStack stack = core.getKit(i);
            if (!(stack.getItem() instanceof SundryItem item)) return;
            SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
            if (g == null || !SundryCaster.free(p)) return;
            if (PocketWorks.stuck(stack)) { // a sticker goes on a door, from the hand
                com.jams.relicforge.juice.Juice.refused(p, SundryCaster.NO_SEAT, com.jams.relicforge.core.juice.JuiceRules.Refusal.OTHER);
                return;
            }
            boolean disarming = item.chassis() == com.jams.relicforge.core.sundry.Chassis.FUSE && SundryNbt.armed(stack);
            if (!disarming && !SundryWear.ready(p, stack)) return;
            item.use(p, null, stack, g);
            settle(p);
        });
    }

    /** After a Kit stack changed in place: crumbled ones leave, and the client hears. */
    public static void settle(ServerPlayer p) {
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.KIT; i++) if (core.getKit(i).isEmpty()) core.setKit(i, ItemStack.EMPTY);
            core.kitChanged();
            LAST.put(p.getUUID(), signature(core));
        });
    }

    private static int signature(SpatialCore core) {
        int h = 1;
        for (int i = 0; i < SpatialCore.KIT; i++) {
            ItemStack s = core.getKit(i);
            h = 31 * h + (s.isEmpty() ? 0 : Objects.hashCode(s.getTag()));
        }
        return h;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if ((p.tickCount + 7) % 20 != 0) return;
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.KIT; i++) {
                ItemStack s = core.getKit(i);
                if (s.isEmpty()) continue;
                SundryNbt.fromStack(s).ifPresent(g -> {
                    if (SundryRules.reusable(g.rarity())) SundryWear.tick(s, p.level(), g);
                });
            }
            int sig = signature(core);
            Integer was = LAST.put(p.getUUID(), sig);
            if (was != null && was != sig) settle(p);
        });
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
    }
}
