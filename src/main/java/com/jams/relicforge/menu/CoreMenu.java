package com.jams.relicforge.menu;

import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.Sacrifice;
import com.jams.relicforge.registry.ModMenus;
import com.jams.relicforge.spatial.CoreItemHandler;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * The Spatial Core screen: the ten core slots in a ring on the left, the sacrifice altar on the
 * right (one target relic above, up to eight offerings below), the player inventory underneath.
 * Altar and offerings are a scratch container that returns to the inventory on close.
 */
public class CoreMenu extends AbstractContainerMenu {
    public static final int WIDTH = 240, HEIGHT = 258;
    public static final int RING_X = 68, RING_Y = 72, RING_R = 42;
    public static final int ALTAR_X = 179, ALTAR_Y = 36;
    public static final int PYRE_X = 152, PYRE_Y = 92, PYRE_COLS = 4, PYRE = 8;
    public static final int INVENTORY_X = (WIDTH - 162) / 2 + 1, INVENTORY_Y = 176;
    /** The Kit's row (sundries, S4 A), under the character button. */
    public static final int KIT_X = RING_X - 26, KIT_Y = 150;

    public static final int CORE_FIRST = 0;
    public static final int ALTAR = SpatialCore.SLOTS;
    public static final int PYRE_FIRST = ALTAR + 1;
    public static final int INV_FIRST = PYRE_FIRST + PYRE;
    /** Trinket slots (two rings, amulet, charm) in the ring's corners; after the inventory so nothing else moves. */
    public static final int TRINKET_FIRST = INV_FIRST + 36;
    /** The Kit's three sundry slots, after the trinkets. */
    public static final int KIT_FIRST = TRINKET_FIRST + SpatialCore.TRINKETS;

    public static final int BUTTON_SACRIFICE = 0;

    private final SimpleContainer altar = new SimpleContainer(1 + PYRE);

    /** Client side, from the open-screen packet. */
    public CoreMenu(int containerId, Inventory inventory, FriendlyByteBuf buf) {
        this(containerId, inventory, clientCore(), clientTrinkets(), clientKit());
    }

    /** Server side. */
    public CoreMenu(int containerId, Inventory inventory, SpatialCore core) {
        this(containerId, inventory, new CoreItemHandler(core), new com.jams.relicforge.spatial.TrinketHandler(core),
                new com.jams.relicforge.spatial.KitHandler(core));
    }

    private CoreMenu(int containerId, Inventory inventory, IItemHandler coreSlots, IItemHandler trinketSlots, IItemHandler kitSlots) {
        super(ModMenus.CORE.get(), containerId);
        for (int i = 0; i < SpatialCore.SLOTS; i++) {
            int[] p = ringPos(i);
            addSlot(new SlotItemHandler(coreSlots, i, p[0], p[1]));
        }
        addSlot(new RelicSlot(altar, 0, ALTAR_X, ALTAR_Y));
        for (int i = 0; i < PYRE; i++) {
            int[] p = pyrePos(i);
            addSlot(new PyreSlot(altar, 1 + i, p[0], p[1]));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INVENTORY_X + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, INVENTORY_X + col * 18, INVENTORY_Y + 58));
        for (int i = 0; i < SpatialCore.TRINKETS; i++) {
            int[] p = trinketPos(i);
            addSlot(new TrinketSlot(trinketSlots, i, p[0], p[1]));
        }
        for (int i = 0; i < SpatialCore.KIT; i++) addSlot(new SlotItemHandler(kitSlots, i, KIT_X + i * 18, KIT_Y));
    }

    private static IItemHandler clientKit() {
        return new ItemStackHandler(SpatialCore.KIT) {
            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return SpatialCore.fitsKit(stack);
            }
        };
    }

    /** Top-left of trinket slot {@code i}: rings in the ring's lower corners, the amulet top left, the charm top right. */
    public static int[] trinketPos(int i) {
        int dx = i == 0 || i == 2 ? -56 : 40, dy = i < 2 ? 34 : -50;
        return new int[]{RING_X + dx, RING_Y + dy};
    }

    private static IItemHandler clientTrinkets() {
        return new ItemStackHandler(SpatialCore.TRINKETS) {
            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return SpatialCore.fitsTrinket(slot, stack);
            }
        };
    }

    /** A trinket slot shows the outline of what it takes while empty. */
    private static class TrinketSlot extends SlotItemHandler {
        TrinketSlot(IItemHandler handler, int index, int x, int y) {
            super(handler, index, x, y);
        }

        @Override
        public com.mojang.datafixers.util.Pair<net.minecraft.resources.ResourceLocation, net.minecraft.resources.ResourceLocation> getNoItemIcon() {
            return com.mojang.datafixers.util.Pair.of(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS,
                    new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID,
                            "item/empty_" + SpatialCore.trinketKind(getSlotIndex()).id()));
        }
    }

    /** Top-left of core slot {@code i}: a ring starting at the top, clockwise. */
    public static int[] ringPos(int i) {
        double a = -Math.PI / 2 + i * (Math.PI * 2 / SpatialCore.SLOTS);
        return new int[]{(int) Math.round(RING_X + Math.cos(a) * RING_R) - 8, (int) Math.round(RING_Y + Math.sin(a) * RING_R) - 8};
    }

    public static int[] pyrePos(int i) {
        return new int[]{PYRE_X + (i % PYRE_COLS) * 18, PYRE_Y + (i / PYRE_COLS) * 18};
    }

    private static IItemHandler clientCore() {
        return new ItemStackHandler(SpatialCore.SLOTS) {
            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return SpatialCore.fitsSlot(stack);
            }
        };
    }

    static boolean isRelic(ItemStack stack) {
        return stack.getItem() instanceof RelicItem && RelicNbt.fromStack(stack).isPresent();
    }

    // --- sacrifice ---------------------------------------------------------------------------

    public ItemStack altarStack() {
        return altar.getItem(0);
    }

    public List<ItemStack> offerings() {
        List<ItemStack> out = new ArrayList<>(PYRE);
        for (int i = 0; i < PYRE; i++) out.add(altar.getItem(1 + i));
        return out;
    }

    @Override
    public boolean clickMenuButton(Player who, int id) {
        if (id == BUTTON_SACRIFICE && who instanceof ServerPlayer sp) {
            Sacrifice.perform(sp, altar.getItem(0), offerings(), i -> altar.setItem(1 + i, ItemStack.EMPTY));
            altar.setChanged();
            broadcastChanges();
            return true;
        }
        return false;
    }

    // --- plumbing ----------------------------------------------------------------------------

    /**
     * Shift-click: relics from the inventory go onto the pyre, emblems into the core, trinkets into their slots; anything
     * else in the menu goes back to the inventory.
     */
    @Override
    public ItemStack quickMoveStack(Player who, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < INV_FIRST || index >= TRINKET_FIRST) {
            if (!moveItemStackTo(stack, INV_FIRST, TRINKET_FIRST, true)) return ItemStack.EMPTY;
        } else if (isRelic(stack) || Sacrifice.touches(stack)) {
            if (!moveItemStackTo(stack, PYRE_FIRST, INV_FIRST, false)) return ItemStack.EMPTY;
        } else if (SpatialCore.fitsSlot(stack)) {   // an emblem goes into the core (never onto the altar: it's time-locked)
            if (!moveItemStackTo(stack, 0, SpatialCore.SLOTS, false)) return ItemStack.EMPTY;
        } else if (SpatialCore.fitsKit(stack)) {   // a sundry goes into the Kit
            if (!moveItemStackTo(stack, KIT_FIRST, KIT_FIRST + SpatialCore.KIT, false)) return ItemStack.EMPTY;
        } else if (stack.getItem() instanceof com.jams.relicforge.artifact.ArtifactTrinketItem
                || stack.getItem() instanceof com.jams.relicforge.item.BossKeepsakeItem) {   // rf292: a name badge pins on in the charm slot
            if (!moveItemStackTo(stack, TRINKET_FIRST, KIT_FIRST, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    @Override
    public boolean stillValid(Player who) {
        return who.isAlive();
    }

    @Override
    public void removed(Player who) {
        super.removed(who);
        if (!who.level().isClientSide()) clearContainer(who, altar); // offerings go back to the inventory
    }

    /** Pyre slots: relics, or (the Annex, step 7c) a Lattice Ingot to touch the altar's relic with; one each. */
    private static class PyreSlot extends RelicSlot {
        PyreSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isRelic(stack) || Sacrifice.touches(stack);
        }
    }

    /** Altar and pyre slots: relics only, one each. */
    private static class RelicSlot extends Slot {
        RelicSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isRelic(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
