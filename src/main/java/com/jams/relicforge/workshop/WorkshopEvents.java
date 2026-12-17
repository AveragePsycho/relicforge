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
 * Inscription Table (rf191).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorkshopEvents {
    private WorkshopEvents() {}

    /** rf750 step 2 (Q1 A): how often a smith's hall is checked (workshop rooms, K9 A: the hall is the closed room). */
    public static final int HALL_EVERY = 20;

    /**
     * rf750 step 2 (Q1 A): a hall with a Casting Forge in it halves cooling. Every second, a smith in a closed room
     * with a Casting Forge in its walls (workshop rooms, K9 A) has each hot work they carry cool half as fast: its
     * heating time is pushed on by half the second.
     */
    /** Workshop guidance T8: the stations on a carried piece's Traveller write their guide pages in (every 2 seconds). */
    @SubscribeEvent
    public static void traveller(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % 40 == 7) Watchers.carried(p);
    }

    @SubscribeEvent
    public static void hall(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % HALL_EVERY != 0) return;
        net.minecraft.world.level.Level level = p.level();
        long now = level.getGameTime();
        java.util.List<ItemStack> hot = new java.util.ArrayList<>();
        for (ItemStack s : p.getInventory().items) if (WorkpieceNbt.is(s) && WorkpieceNbt.heat(s, now) > 0) hot.add(s);
        ItemStack off = p.getOffhandItem();
        if (WorkpieceNbt.is(off) && WorkpieceNbt.heat(off, now) > 0) hot.add(off);
        if (hot.isEmpty() || level.canSeeSky(p.blockPosition().above())) return;
        // Workshop rooms (K9 A): the hall is a closed room with a Casting Forge in it.
        if (!Rooms.forgeHall(level, p.blockPosition())) return;
        for (ItemStack s : hot) {
            CompoundTag t = s.getTagElement(WorkpieceNbt.ROOT);
            if (t == null || !t.contains("HeatedAt")) continue;
            t.putLong("HeatedAt", Math.min(now, t.getLong("HeatedAt") + HALL_EVERY / 2));
        }
    }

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

    /** The runes the player knows: drawn cleanly at the Inscription Table {@code RuneScript.KNOWN} times or more (rf191). */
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
