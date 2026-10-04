package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What the workshop keeps about a player, in the persisted part of their data (it survives death):
 * whether they've been given the Smith's Guide, and how many forgings they've finished (their
 * mastery, which widens every stage's window a little).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorkshopEvents {
    private WorkshopEvents() {}

    private static final String GUIDE_GIVEN = "relicforge_guide_given";
    private static final String FORGINGS = "relicforge_forgings";
    /** One percent wider per finished forging, up to a quarter. */
    public static final int MASTERY_CAP = 25;

    private static CompoundTag data(Player p) {
        CompoundTag root = p.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag d = data(p);
        if (d.getBoolean(GUIDE_GIVEN)) return;
        d.putBoolean(GUIDE_GIVEN, true);
        giveGuide(p);
    }

    public static void giveGuide(ServerPlayer p) {
        ItemStack book = new ItemStack(ModItems.SMITHS_GUIDE.get());
        if (!p.getInventory().add(book)) p.drop(book, false);
    }

    /** Finished forgings, for mastery. */
    public static int forgings(Player p) {
        return data(p).getInt(FORGINGS);
    }

    public static void forged(Player p) {
        CompoundTag d = data(p);
        d.putInt(FORGINGS, d.getInt(FORGINGS) + 1);
    }

    /** Mastery in percent: one per finished forging, at most {@link #MASTERY_CAP}. */
    public static int mastery(Player p) {
        return Math.min(MASTERY_CAP, forgings(p));
    }
}
