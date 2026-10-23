package com.jams.relicforge.advancement;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dome.Dome;
import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The advancements no vanilla trigger can see (rf393; their criteria are minecraft:impossible, see
 * tools/gen_advancements.py): a Runeworks module carved, a Hive's Work broken, a Hold entered, and the dome wall
 * reached. Some of them write later Smith's Guide pages into the book.
 *
 * <p>The binder (2026-10-20) added six more dividers: ids outside {@code main/} are {@code <divider>/<name>}
 * (tools/gen_advancements.py). A bare name still means {@code main/<name>}. This class also grants the binder's
 * counted goals: Card Catalogue and Polymath (cornerstone rites used) and Stain Remover (every other one earned).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CodeAdvancements {
    /** How close to the wall's inner face counts as reaching it. */
    static final int WALL_NEAR = 24;

    private CodeAdvancements() {}

    /** Cornerstone rites used before Card Catalogue is granted. */
    static final int CATALOGUE = 6;

    /**
     * Grants every criterion of a code-granted advancement (most have one), if it's loaded and not already done. The id
     * is {@code <divider>/<name>}, or a bare name for {@code main/<name>}.
     */
    public static void award(ServerPlayer player, String id) {
        Advancement a = get(player, id);
        if (a == null || player.getAdvancements().getOrStartProgress(a).isDone()) return;
        for (String criterion : a.getCriteria().keySet()) player.getAdvancements().award(a, criterion);
    }

    /** Grants one named criterion of a code-granted advancement that has several (Arsenal's weapon forms, To Go's splash and oil). */
    public static void award(ServerPlayer player, String id, String criterion) {
        Advancement a = get(player, id);
        if (a != null && a.getCriteria().containsKey(criterion)) player.getAdvancements().award(a, criterion);
    }

    /** Whether the player has met one named criterion of it (a torn page read, mid-game E1). */
    public static boolean has(ServerPlayer player, String id, String criterion) {
        Advancement a = get(player, id);
        if (a == null) return false;
        net.minecraft.advancements.CriterionProgress c = player.getAdvancements().getOrStartProgress(a).getCriterion(criterion);
        return c != null && c.isDone();
    }

    /** Whether the player has earned it. */
    public static boolean has(ServerPlayer player, String id) {
        Advancement a = get(player, id);
        return a != null && player.getAdvancements().getOrStartProgress(a).isDone();
    }

    private static Advancement get(ServerPlayer player, String id) {
        return player.server.getAdvancements().getAdvancement(new ResourceLocation(RelicForge.MODID, id.indexOf('/') < 0 ? "main/" + id : id));
    }

    /** The binder's counted goals, checked whenever a Relic Forge advancement is earned. */
    @SubscribeEvent
    public static void onEarn(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ResourceLocation id = event.getAdvancement().getId();
        if (!id.getNamespace().equals(RelicForge.MODID) || id.getPath().startsWith("recipes/")) return;
        String path = id.getPath();
        if (path.startsWith("cornerstones/") && !path.endsWith("_mythic") && !path.equals("cornerstones/root")) {
            int used = 0, rites = 0;
            for (Advancement a : p.server.getAdvancements().getAllAdvancements()) {
                String q = a.getId().getPath();
                if (!a.getId().getNamespace().equals(RelicForge.MODID) || !q.startsWith("cornerstones/") || q.endsWith("_mythic")
                        || q.equals("cornerstones/root") || q.equals("cornerstones/card_catalogue") || q.equals("cornerstones/polymath")) continue;
                rites++;
                if (p.getAdvancements().getOrStartProgress(a).isDone()) used++;
            }
            if (used >= CATALOGUE) award(p, "cornerstones/card_catalogue");
            if (rites > 0 && used >= rites) award(p, "cornerstones/polymath");
        }
        if (!path.equals(INK_BLOT) && everyOtherEarned(p)) award(p, INK_BLOT);
    }

    static final String INK_BLOT = "workshop/ink_blot";

    private static boolean everyOtherEarned(ServerPlayer p) {
        for (Advancement a : p.server.getAdvancements().getAllAdvancements()) {
            ResourceLocation id = a.getId();
            if (!id.getNamespace().equals(RelicForge.MODID) || id.getPath().startsWith("recipes/") || id.getPath().equals(INK_BLOT)) continue;
            if (!p.getAdvancements().getOrStartProgress(a).isDone()) return false;
        }
        return true;
    }

    /** Every two seconds: an overworld player at the dome wall has found it. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 40 != 0) return;
        if (p.isSpectator() || !p.level().dimension().equals(Level.OVERWORLD) || !Dome.wall()) return;
        if (Dome.r(p.getX(), p.getZ()) >= Dome.radius() - WALL_NEAR) award(p, "the_wall");
    }
}
