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
 * whether they've been given the Smith's Guide, how many forgings they've finished (their
 * mastery, which widens every stage's window a little), and the runes they've drawn at the
 * Inscription Table (rf187).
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

    private static final String RUNES_DRAWN = "relicforge_runes_drawn";

    /** The runes the player knows: drawn cleanly at the Inscription Table {@code RuneScript.KNOWN} times or more (rf187). */
    public static java.util.Set<String> knownRunes(Player p) {
        CompoundTag t = data(p).getCompound(RUNES_DRAWN);
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String id : t.getAllKeys()) if (t.getInt(id) >= com.jams.relicforge.core.workshop.RuneScript.KNOWN) out.add(id);
        return out;
    }

    /** Counts a rune drawn cleanly. */
    public static void drewRune(Player p, String id) {
        CompoundTag d = data(p);
        CompoundTag t = d.getCompound(RUNES_DRAWN);
        t.putInt(id, t.getInt(id) + 1);
        d.put(RUNES_DRAWN, t);
    }

    /** Mastery in percent: one per finished forging, at most {@link #MASTERY_CAP}. */
    public static int mastery(Player p) {
        return Math.min(MASTERY_CAP, forgings(p));
    }
}
