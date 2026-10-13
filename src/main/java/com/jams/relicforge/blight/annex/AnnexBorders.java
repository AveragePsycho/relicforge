package com.jams.relicforge.blight.annex;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Annex's borders: nobody leaves it but by its own ways (a way out, a Siphon Head's seal, a Crucible's seal, a
 * Recall Flare, death), all of which go through {@link DimensionTravel}. A nether portal won't light there, and any
 * other trip out (another mod's teleport, a relic's banishment or recall, a pocket fold) is turned back, so the haul
 * and the region's rules can't be skipped. The same holds down in a region's Underbelly or Crucible. Ops' own commands
 * ({@code /tp}, {@code /execute in}) and creative or spectator players still pass.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AnnexBorders {
    private AnnexBorders() {}

    /** Whose "no way out" was last shown, and when (server ticks), so a held key doesn't spam it. */
    private static final Map<UUID, Integer> TOLD = new ConcurrentHashMap<>();
    private static final String TRAVEL = DimensionTravel.class.getName();
    private static final String COMMANDS = "net.minecraft.server.commands.";
    private static final String MOD = "com.jams.relicforge.", BLIGHT = MOD + "blight.", OUR_COMMANDS = MOD + "command.";
    private static final String SELF = AnnexBorders.class.getName();

    /** No nether portal lights in the Annex. */
    @SubscribeEvent
    public static void onPortal(BlockEvent.PortalSpawnEvent event) {
        LevelAccessor level = event.getLevel();
        if (level instanceof net.minecraft.world.level.Level l && l.dimension().equals(Breaches.ANNEX)) event.setCanceled(true);
    }

    /** Out of the Annex (or a region's depths) by anything but its own ways: turned back. */
    @SubscribeEvent
    public static void onTravel(EntityTravelToDimensionEvent event) {
        Entity e = event.getEntity();
        if (e.level().isClientSide || !inside(e) || event.getDimension().equals(e.level().dimension())) return;
        if (e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) return;
        if (sanctioned()) return;
        event.setCanceled(true);
        if (e instanceof ServerPlayer p) {
            int now = p.server.getTickCount();
            Integer last = TOLD.get(p.getUUID());
            if (last == null || now - last > 40) {
                TOLD.put(p.getUUID(), now);
                p.displayClientMessage(Component.translatable("annex.relicforge.no_way_out"), true);
            }
        }
    }

    /** In the Annex, or (a player) down in one of its regions' Underbellies or Crucibles. */
    private static boolean inside(Entity e) {
        if (e.level().dimension().equals(Breaches.ANNEX)) return true;
        return e instanceof ServerPlayer p && p.level().dimension().equals(ModDimensions.POCKET) && Breaches.of(p.server).where(p) != null;
    }

    /**
     * Whether this trip is one of the Annex's own or an op's command: made by the Blight's code (Breaches, the
     * Underbelly, Holds, Crucibles, a Recall Flare), by a command, or by {@link DimensionTravel}'s own keeping (a login
     * or a fall put right) with no other part of the mod behind it (a fold, a banishment, a duel, a slipstream).
     */
    private static boolean sanctioned() {
        return StackWalker.getInstance().walk(s -> {
            boolean travel = false, other = false;
            for (StackWalker.StackFrame f : (Iterable<StackWalker.StackFrame>) s.limit(96)::iterator) {
                String c = f.getClassName();
                if (c.startsWith(SELF)) continue; // this check itself
                if (c.startsWith(BLIGHT) || c.startsWith(OUR_COMMANDS) || c.startsWith(COMMANDS)) return true;
                if (c.equals(TRAVEL)) travel = true;
                else if (c.startsWith(MOD)) other = true;
            }
            return travel && !other;
        });
    }

    /** The server stopped. */
    static void clearAll() {
        TOLD.clear();
    }
}
