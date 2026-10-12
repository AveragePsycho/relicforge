package com.jams.relicforge.blight.annex;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Haul (part 5, section 4; step 2): everything you pick up in the Annex is marked, and only yours once you get out by
 * a way out. Die and the Annex keeps it; leave any other way and it crumbles. Your own gear, brought in or thrown down
 * and picked up again, is never haul; what you craft from haul is.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Haul {
    private Haul() {}

    /** On a haul item's tag: the cell of the region it was taken from. */
    public static final String TAG = "RelicforgeHaul";

    public static boolean is(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.contains(TAG);
    }

    public static void mark(ItemStack stack, int cell) {
        if (!stack.isEmpty() && !is(stack)) stack.getOrCreateTag().putInt(TAG, cell);
    }

    /** Takes the mark off, and off everything packed inside it (a shulker box's or a bundle's), so it stacks again. */
    static void unmark(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null) return;
        strip(t);
        if (t.isEmpty()) stack.setTag(null);
    }

    private static void strip(Tag t) {
        if (t instanceof CompoundTag c) {
            c.remove(TAG);
            for (String k : c.getAllKeys()) strip(c.get(k));
        } else if (t instanceof ListTag l) {
            for (Tag x : l) strip(x);
        }
    }

    /** Whether something packed inside a stack (a shulker box's or a bundle's items) is haul. */
    static boolean holdsHaul(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null) return false;
        for (String k : t.getAllKeys()) if (!k.equals(TAG) && nested(t.get(k))) return true;
        return false;
    }

    private static boolean nested(Tag t) {
        if (t instanceof CompoundTag c) {
            if (c.contains(TAG)) return true;
            for (String k : c.getAllKeys()) if (nested(c.get(k))) return true;
        } else if (t instanceof ListTag l) {
            for (Tag x : l) if (nested(x)) return true;
        }
        return false;
    }

    /** How many haul items a player carries. */
    public static int count(Inventory inv) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (is(s)) n += s.getCount();
        }
        return n;
    }

    /** Getting out by a way out: the haul is yours. Returns how much there was. */
    static int extract(Player p) {
        int n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!is(s) && !holdsHaul(s)) continue;
            n += s.getCount();
            unmark(s);
        }
        return n;
    }

    /** Haul anywhere but where it may be: crumbles. Returns how much. */
    private static int crumble(Container c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!is(s)) continue;
            n += s.getCount();
            c.setItem(i, ItemStack.EMPTY);
        }
        return n;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPickup(EntityItemPickupEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        // Down in a region's Underbelly (step 6), or in one of its Crucibles (a Hegemon's prize, step 7), it's haul too.
        int below = p.level().dimension().equals(Breaches.ANNEX) ? -1 : cell(p);
        if (!p.level().dimension().equals(Breaches.ANNEX) && below < 0) return;
        // Thrown by a player: their own (or still marked haul, if it was).
        if (event.getItem().getOwner() instanceof Player) return;
        int cell = below >= 0 ? below : com.jams.relicforge.core.blight.annex.AnnexRegions.cell(p.getBlockX(), p.getBlockZ());
        mark(event.getItem().getItem(), cell);
    }

    /** The region a player is in, in the Annex or below it (step 6); -1 if neither. */
    private static int cell(ServerPlayer p) {
        Breaches.Region r = Breaches.of(p.server).where(p);
        return r == null ? -1 : r.cell;
    }

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || cell(p) < 0) return;
        Container in = event.getInventory();
        boolean haul = false;
        for (int i = 0; i < in.getContainerSize() && !haul; i++) haul = is(in.getItem(i)) || holdsHaul(in.getItem(i));
        if (!haul) return;
        ItemStack made = event.getCrafting();
        net.minecraft.world.item.Item type = made.isEmpty() ? null : made.getItem();
        if (type == null && in instanceof net.minecraft.world.inventory.CraftingContainer grid) {
            // Shift-click: the result has already gone into the inventory; find what the recipe makes.
            type = p.level().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, p.level())
                    .map(r -> r.getResultItem(p.level().registryAccess()).getItem()).orElse(null);
        }
        made(p, made, type);
    }

    /** An anvil working haul (a haul book onto your sword): what comes out is haul. */
    @SubscribeEvent
    public static void onAnvil(net.minecraftforge.event.entity.player.AnvilRepairEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || cell(p) < 0) return;
        if (!is(event.getLeft()) && !is(event.getRight())) return;
        made(p, event.getOutput(), event.getOutput().isEmpty() ? event.getLeft().getItem() : event.getOutput().getItem());
    }

    /** Smelted in the Annex: haul (a furnace there is the Annex's within minutes anyway). */
    @SubscribeEvent
    public static void onSmelted(PlayerEvent.ItemSmeltedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || cell(p) < 0) return;
        made(p, event.getSmelting(), event.getSmelting().isEmpty() ? null : event.getSmelting().getItem());
    }

    /**
     * Something made from haul is haul. If it already went into the inventory (a shift-click), every unmarked stack of
     * that item is marked: it may catch a stack of your own it merged into, which is the price of making things from haul.
     */
    private static void made(ServerPlayer p, ItemStack made, @javax.annotation.Nullable net.minecraft.world.item.Item type) {
        int cell = cell(p);
        if (cell < 0) return;
        if (!made.isEmpty()) {
            mark(made, cell);
            return;
        }
        if (type == null) return;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(type) && !is(s)) mark(s, cell);
        }
    }

    /**
     * Every second, for each player: in the Annex (or below it), haul put in an ender chest comes back out (it isn't
     * yours yet); anywhere else, haul nobody got out crumbles.
     */
    static void sweep(ServerPlayer p) {
        if (p.isSpectator()) return;
        PlayerEnderChestContainer ender = p.getEnderChestInventory();
        // In the Annex, or down under one of its regions (its Spire's Crucible, its Underbelly: step 6).
        Breaches.Region below = p.level().dimension().equals(Breaches.ANNEX) ? null : Breaches.of(p.server).where(p);
        if (p.level().dimension().equals(Breaches.ANNEX) || below != null) {
            // Haul packed into your own box or bundle makes the whole thing haul.
            Inventory inv = p.getInventory();
            int cell = below != null ? below.cell : com.jams.relicforge.core.blight.annex.AnnexRegions.cell(p.getBlockX(), p.getBlockZ());
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (!s.isEmpty() && !is(s) && holdsHaul(s)) mark(s, cell);
            }
            for (int i = 0; i < ender.getContainerSize(); i++) {
                ItemStack s = ender.getItem(i);
                if (!is(s)) continue;
                ender.setItem(i, ItemStack.EMPTY);
                p.getInventory().placeItemBackInInventory(s);
                p.displayClientMessage(Component.translatable("annex.relicforge.haul_ender"), true);
            }
            return;
        }
        int n = crumble(p.getInventory()) + crumble(ender);
        if (n > 0) p.displayClientMessage(Component.translatable("annex.relicforge.haul_crumbled", n), false);
    }
}
