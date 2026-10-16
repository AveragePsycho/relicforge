package com.jams.relicforge.advancement;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dome.Dome;
import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The advancements no vanilla trigger can see (rf392; their criteria are minecraft:impossible, see
 * tools/gen_advancements.py): a Runeworks module carved, a Hive's Work broken, a Hold entered, and the dome wall
 * reached. Some of them write later Smith's Guide pages into the book.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CodeAdvancements {
    /** How close to the wall's inner face counts as reaching it. */
    static final int WALL_NEAR = 24;

    private CodeAdvancements() {}

    /** Grants the advancement's only criterion (each code-granted one has one), if it's loaded and not already done. */
    public static void award(ServerPlayer player, String id) {
        Advancement a = player.server.getAdvancements().getAdvancement(new ResourceLocation(RelicForge.MODID, "main/" + id));
        if (a == null || player.getAdvancements().getOrStartProgress(a).isDone()) return;
        for (String criterion : a.getCriteria().keySet()) player.getAdvancements().award(a, criterion);
    }

    /** Every two seconds: an overworld player at the dome wall has found it. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 40 != 0) return;
        if (p.isSpectator() || !p.level().dimension().equals(Level.OVERWORLD) || !Dome.wall()) return;
        if (Dome.r(p.getX(), p.getZ()) >= Dome.radius() - WALL_NEAR) award(p, "the_wall");
    }
}
