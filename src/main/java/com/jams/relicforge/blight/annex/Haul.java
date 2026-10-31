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
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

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

    private static boolean nested(@javax.annotation.Nullable Tag t) {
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
            n += unmarkBag(s, DEPTH);
            if (!is(s) && !holdsHaul(s)) continue;
            n += s.getCount();
            unmark(s);
        }
        // A backpack worn in a Curios slot came out with you too.
        IItemHandler worn = com.jams.relicforge.compat.CuriosCompat.worn(p);
        if (worn != null) n += unmark(worn, DEPTH);
        return n;
    }

    // --- another mod's storage carried in an item (a backpack) ----------------------------------------------------------
    // Its items aren't in the stack's tag (a backpack keeps them in the world's saved data, by the bag's id), so the
    // tag walks above never see them: they are reached through the stack's item handler instead. A bag holding haul
    // isn't made haul itself (that would lose the whole backpack); the haul inside it is what's lost or kept.

    /** How deep bags in bags are looked into. */
    private static final int DEPTH = 4;

    /** The slots of whatever storage a stack carries (a backpack's), or null. */
    @javax.annotation.Nullable
    private static IItemHandler bag(ItemStack s) {
        if (s.isEmpty()) return null;
        try {
            return s.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int unmarkBag(ItemStack s, int depth) {
        IItemHandler h = depth <= 0 ? null : bag(s);
        return h == null ? 0 : unmark(h, depth);
    }

    /** Takes the mark off everything in {@code h} (and in bags inside it). Returns how many items were haul. */
    private static int unmark(IItemHandler h, int depth) {
        int n = 0;
        try {
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack x = h.getStackInSlot(i);
                if (x.isEmpty()) continue;
                n += unmarkBag(x, depth - 1);
                if (!is(x) && !holdsHaul(x)) continue;
                n += x.getCount();
                if (h instanceof IItemHandlerModifiable m) {
                    ItemStack y = x.copy();
                    unmark(y);
                    m.setStackInSlot(i, y);
                } else {
                    unmark(x);
                }
            }
        } catch (RuntimeException e) {
            RelicForge.LOGGER.warn("[Relicforge] Annex haul: couldn't go through a bag's slots", e);
        }
        return n;
    }

    /** Haul crumbles out of {@code h} (and out of bags and boxes inside it). Returns how many items. */
    private static int crumble(IItemHandler h, int depth) {
        int n = 0;
        try {
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack x = h.getStackInSlot(i);
                if (x.isEmpty()) continue;
                if (is(x)) {
                    int c = x.getCount();
                    if (h instanceof IItemHandlerModifiable m) m.setStackInSlot(i, ItemStack.EMPTY);
                    else c = h.extractItem(i, c, false).getCount();
                    n += c;
                    continue;
                }
                n += crumbleBag(x, depth - 1);
                if (h instanceof IItemHandlerModifiable m && nested(x.getTag())) {
                    ItemStack y = x.copy();
                    int c = crumbleTag(y.getTag());
                    if (c > 0) {
                        n += c;
                        m.setStackInSlot(i, y);
                    }
                }
            }
        } catch (RuntimeException e) {
            RelicForge.LOGGER.warn("[Relicforge] Annex haul: couldn't go through a bag's slots", e);
        }
        return n;
    }

    private static int crumbleBag(ItemStack s, int depth) {
        IItemHandler h = depth <= 0 ? null : bag(s);
        return h == null ? 0 : crumble(h, depth);
    }

    /**
     * Haul packed in a stack's tag (a shulker box's or a bundle's items) taken out of it, in place. Only saved item
     * stacks are taken (a compound with an id whose own tag carries the mark). Returns how many items.
     */
    private static int crumbleTag(@javax.annotation.Nullable Tag t) {
        int n = 0;
        if (t instanceof CompoundTag c) {
            for (String k : java.util.List.copyOf(c.getAllKeys())) {
                Tag v = c.get(k);
                if (v instanceof CompoundTag e && savedHaul(e)) {
                    n += Math.max(1, e.getInt("Count"));
                    c.remove(k);
                } else {
                    n += crumbleTag(v);
                }
            }
        } else if (t instanceof ListTag l) {
            for (int i = l.size() - 1; i >= 0; i--) {
                if (l.get(i) instanceof CompoundTag e && savedHaul(e)) {
                    n += Math.max(1, e.getInt("Count"));
                    l.remove(i);
                } else {
                    n += crumbleTag(l.get(i));
                }
            }
        }
        return n;
    }

    private static boolean savedHaul(CompoundTag e) {
        return e.contains("id", Tag.TAG_STRING) && e.getCompound("tag").contains(TAG);
    }

    /**
     * The haul inside a stack that isn't itself haul (in a backpack, a bag in it, a box): crumbled where it sits.
     * Returns how many items.
     */
    private static int crumbleInside(ItemStack s) {
        if (s.isEmpty()) return 0;
        int n = crumbleBag(s, DEPTH);
        CompoundTag t = s.getTag();
        if (t != null && nested(t)) n += crumbleTag(t);
        return n;
    }

    /** Haul packed inside the stacks a creature dropped (its backpack's): the Annex keeps it. Returns how much. */
    static int keepInside(java.util.Collection<net.minecraft.world.entity.item.ItemEntity> drops) {
        int n = 0;
        for (net.minecraft.world.entity.item.ItemEntity e : drops) {
            ItemStack s = e.getItem();
            if (is(s)) continue;
            int c = crumbleInside(s);
            if (c > 0) {
                n += c;
                e.setItem(s);
            }
        }
        return n;
    }

    /** Haul anywhere but where it may be: crumbles. Returns how much. */
    private static int crumble(Container c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty()) continue;
            if (!is(s)) {
                // Not haul itself, but carrying some (a backpack, a box): that crumbles out of it.
                int k = crumbleInside(s);
                if (k > 0) {
                    n += k;
                    c.setItem(i, s);
                }
                continue;
            }
            n += s.getCount();
            c.setItem(i, ItemStack.EMPTY);
        }
        return n;
    }

    /**
     * Haul outside the Annex anywhere a player can reach it: on the cursor, and in whatever they have open (a chest, a
     * backpack's own screen, a placed bag), so haul moved straight from a bag into a chest crumbles there too.
     */
    private static int crumbleOpen(ServerPlayer p) {
        int n = 0;
        net.minecraft.world.inventory.AbstractContainerMenu menu = p.containerMenu;
        ItemStack carried = menu.getCarried();
        if (is(carried)) {
            n += carried.getCount();
            menu.setCarried(ItemStack.EMPTY);
        } else {
            n += crumbleInside(carried);
        }
        for (Slot slot : menu.slots) {
            if (slot.container == p.getInventory() || slot.container == p.getEnderChestInventory()) continue;
            ItemStack s = slot.getItem();
            if (s.isEmpty()) continue;
            try {
                if (is(s)) {
                    n += s.getCount();
                    slot.set(ItemStack.EMPTY);
                } else {
                    int k = crumbleInside(s);
                    if (k > 0) {
                        n += k;
                        slot.set(s);
                    }
                }
            } catch (RuntimeException e) {
                RelicForge.LOGGER.warn("[Relicforge] Annex haul: couldn't clear a slot of {}", menu.getClass().getName(), e);
            }
        }
        if (n > 0) menu.broadcastChanges();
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
        int n = crumble(p.getInventory()) + crumble(ender) + crumbleOpen(p);
        IItemHandler worn = com.jams.relicforge.compat.CuriosCompat.worn(p);
        if (worn != null) n += crumble(worn, DEPTH);
        if (n > 0) p.displayClientMessage(Component.translatable("annex.relicforge.haul_crumbled", n), false);
    }
}
